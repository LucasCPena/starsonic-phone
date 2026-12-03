package br.com.starsonic.phone.chat

import br.com.starsonic.phone.core.Clock
import br.com.starsonic.phone.core.Scheduled
import br.com.starsonic.phone.data.AccountStore
import java.util.concurrent.Executor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * O chat da pessoa da conta, enquanto o serviço do ramal está de pé (spec 4.2 e 6.2): a sessão entra no chat como a
 * conta, abre o canal dos eventos, relê a lista de conversas a cada abertura, aplica os eventos e decide os avisos.
 * Tudo fica só na memória.
 *
 * - **A conexão:** a ligação e a conta gravadas, a entrada no chat como a conta ([ChatLinker.entrarSePreciso]), o id da
 *   pessoa ([ChatLink.pessoa]), o bilhete e o canal. O 409 "pessoa" no bilhete entra de novo
 *   ([ChatLinker.entrarDeNovo]) e pede outro bilhete na hora.
 * - **O celular fora do chat** (a entrada tirada, o 401 "chave", o evento `fora` e o fechamento 4001, que vem depois
 *   dele: uma parada só): a ligação gravada é esquecida, a memória some, e nada mais sai até ligar de novo ([agora]).
 * - **As quedas:** a tentativa que falha (sem rede, um 5xx, um 429…) e o canal que cai tentam de novo depois do
 *   [esperaDaVez]: a primeira logo, e nunca mais de 60 s depois; o 429 espera também o que o servidor pede, até 60 s.
 *   A conta das tentativas volta ao começo quando o canal abre. Sem rede ([redeMudou]), o canal fecha, a faixa
 *   aparece, e nenhuma tentativa sai até a rede voltar; então a primeira sai na hora. O [agora] também tenta na hora.
 * - **A releitura** é a do `reler` do PC: a cada abertura do canal, e quando um evento não basta. Os eventos que chegam
 *   durante ela valem de novo por cima da resposta, na ordem; um que pede outra releitura, ou uma mensagem que entrou
 *   assim, pede outra. A que falha põe a faixa e pede de novo depois do [esperaDaVez].
 * - **Os avisos** ([AvisosDoChat]): a mensagem de outra pessoa que entra na lista avisa; no começo (a primeira lista
 *   depois do [start], ou de outra pessoa), as conversas com não lidas avisam em silêncio; na volta de uma queda, cada
 *   conversa com uma última mais nova que a de antes dela, e com não lidas, avisa com som, sem limite de idade (spec
 *   4.2). Nada avisa no "Não perturbe" do app, e nada tem som durante uma ligação. A conversa que fica sem não lidas,
 *   ou sai da lista, perde o aviso.
 * - **A pessoa** é o ramal da conta gravada (o servidor guarda a pessoa pelo ramal). Outro ramal, no [agora] ou numa
 *   conexão, fecha o canal e limpa na hora a memória, os avisos e os arquivos ([limparArquivos]), antes de entrar como
 *   a pessoa nova. Só o nome mudou: nada limpa, e a entrada leva o nome novo ao servidor.
 * - **O diagnóstico** ([note]) recebe só os estados: "chat: conectado", "chat: caiu (código N)", "chat: nova tentativa
 *   em N s", "chat: fora do chat" e "chat: outra pessoa".
 *
 * Threads: o estado vive na thread do [relogio] (um relógio só do chat), e os métodos públicos pulam para ela e voltam
 * na hora. A rede, que bloqueia, vai para o executor [rede]; cada resposta volta à thread do estado e só vale se a vez
 * ainda é a mesma (ela sobe a cada troca de pessoa, [stop], e conexão nova ou que acaba). Os avisos do canal também
 * pulam para ela, e só valem os da conexão da vez.
 */
class ChatSessao(
    private val api: ConversasApi,
    private val canal: CanalDeEventos,
    private val linker: ChatLinker,
    private val store: ChatStore,
    private val contas: AccountStore,
    private val avisos: AvisosDoChat,
    private val relogio: Clock,
    private val rede: Executor,
    private val aleatorio: () -> Double,
    private val emLigacao: () -> Boolean,
    private val naoPerturbe: () -> Boolean,
    private val limparArquivos: () -> Unit,
    private val note: (String) -> Unit,
) {
    private val mutableUi = MutableStateFlow(ChatUi())

    /** O estado de agora, para as telas. Qualquer thread lê. */
    val ui: StateFlow<ChatUi> = mutableUi

    // Daqui para baixo, só na thread do relógio.
    private var rodando = false
    private var online = true
    private var etapa = Etapa.PARADA

    // Sobe a cada troca de pessoa, stop, e conexão nova ou que acaba: uma resposta, um aviso do canal ou uma espera de
    // outra vez não vale mais.
    private var vez = 0

    // A pessoa cuja memória está aqui: o ramal da conta (null: nenhuma).
    private var ramalDaVez: String? = null

    // A conexão da vez: a chave com que ela entrou e o canal (null fora do ABRINDO e do ABERTO).
    private var chave: String? = null
    private var conexao: ConexaoDoCanal? = null

    // As tentativas desde a última abertura do canal, a próxima marcada, e até quando o teste do emulador a segura.
    private var tentativa = 0
    private var espera: Scheduled? = null
    private var seguraAte = 0L

    // A faixa: o canal caiu (ou a tentativa falhou, ou a rede saiu) e ainda não abriu de novo.
    private var semCanal = false

    // A releitura da conexão da vez: os eventos que chegam durante ela (null: nenhuma), se ela pede outra, a falha que
    // põe a faixa, os pedidos feitos e o próximo marcado.
    private var relendo: MutableList<DaLista>? = null
    private var relerDeNovo = false
    private var falhaDaLista = false
    private var pedidosDaLista = 0
    private var esperaDaLista: Scheduled? = null

    // Os avisos: a primeira lista da pessoa ainda não veio (o começo); a última mensagem de cada conversa quando a
    // queda começou; e, depois dela, até a releitura da volta acabar, a última de cada conversa já vista (os eventos da
    // volta a atualizam).
    private var primeiraLista = true
    private var queda: Map<Long, Long>? = null
    private var avisoDaVolta: MutableMap<Long, Long>? = null

    /** Começa: entra no chat e abre o canal. O serviço do ramal chama ao começar. */
    fun start() {
        naThread {
            if (rodando) return@naThread
            rodando = true
            conectar()
        }
    }

    /**
     * Para tudo: o canal fecha, as tentativas param, e a memória, os avisos e os arquivos da pessoa somem. O serviço do
     * ramal chama ao acabar (o Sair).
     */
    fun stop() {
        naThread {
            if (!rodando) return@naThread
            rodando = false
            acabarAConexao()
            etapa = Etapa.PARADA
            ramalDaVez = null
            tentativa = 0
            seguraAte = 0
            esquecer(SituacaoDoChat.SEM_LIGACAO, limpar = true)
        }
    }

    /**
     * Confere agora a conta e a ligação gravadas (ao abrir o app, depois do Editar, de ligar ao chat e do Entrar):
     * outra pessoa troca na hora; a ligação feita agora conecta; a espera da próxima tentativa acaba (com rede); e, com
     * o canal aberto, a entrada leva ao servidor o nome mudado. Só entre o [start] e o [stop].
     */
    fun agora() {
        naThread {
            if (!rodando) return@naThread
            val conta = contas.load()
            when {
                conta == null || store.load() == null -> if (etapa != Etapa.SEM_LIGACAO) semLigacao()
                conta.ramal != ramalDaVez -> conectar()
                etapa == Etapa.ESPERANDO -> if (online) conectar()
                etapa == Etapa.ABERTO -> atualizarONome()
            }
        }
    }

    /**
     * A rede do celular saiu ou voltou (o monitor da rede do serviço do ramal). Sem ela, o canal fecha, a faixa aparece
     * e nenhuma tentativa sai; na volta, a primeira sai na hora.
     */
    fun redeMudou(online: Boolean) {
        naThread {
            if (online == this.online) return@naThread
            this.online = online
            if (!rodando) return@naThread
            when {
                !online && ativa() -> {
                    interromper()
                    esperarARede()
                }
                !online && etapa == Etapa.ESPERANDO -> esperarARede()
                online && etapa == Etapa.ESPERANDO -> {
                    tentativa = 0
                    conectar()
                }
            }
        }
    }

    /** O × da faixa do computador novo. */
    fun fecharAvisoDoComputador() {
        naThread { mostrar { it.copy(computadorNovo = null) } }
    }

    /**
     * O teste do emulador: o canal cai como numa queda (a faixa, e o aviso da volta), e a próxima tentativa só sai
     * depois de [segurarMs].
     */
    fun derrubarParaTeste(segurarMs: Long) {
        naThread {
            if (!rodando) return@naThread
            seguraAte = relogio.nowMillis() + segurarMs
            if (!ativa()) return@naThread
            interromper()
            marcarTentativa()
        }
    }

    // Uma tentativa agora, com a ligação e a conta gravadas; outro ramal troca de pessoa antes. Sem rede, ou com a
    // tentativa segurada pelo teste do emulador, espera.
    private fun conectar() {
        espera?.cancel()
        espera = null
        val conta = contas.load()
        if (conta == null || store.load() == null) return semLigacao()
        if (ramalDaVez != null && conta.ramal != ramalDaVez) trocarDePessoa()
        ramalDaVez = conta.ramal
        if (ui.value.situacao == SituacaoDoChat.SEM_LIGACAO) mostrar { it.copy(situacao = SituacaoDoChat.ENTRANDO) }
        if (!online) return esperarARede()
        val segura = seguraAte - relogio.nowMillis()
        if (segura > 0) return esperar(segura)
        vez++
        tentativa++
        etapa = Etapa.TENTANDO
        naRede(Tentativa.Falhou(null), ::tentar, ::tentou)
    }

    // Na rede: entra no chat como a conta de agora e pede o bilhete. O 409 "pessoa" entra de novo e pede outro (uma
    // vez).
    private fun tentar(): Tentativa {
        var entrada = linker.entrarSePreciso()
        var entrouDeNovo = false
        while (true) {
            when (entrada) {
                Entrada.JaEstava, Entrada.Entrou -> {}
                Entrada.SemLigacao -> return Tentativa.SemLigacao
                Entrada.Tirado -> return Tentativa.Fora(null)
                Entrada.SemRede -> return Tentativa.Falhou(null)
            }
            val ligacao = store.load() ?: return Tentativa.SemLigacao
            val pessoa = ligacao.pessoa
            val ramal = ligacao.entrouComo?.substringBefore('\n')
            if (pessoa == null || ramal == null) return Tentativa.Falhou(null)
            when (val r = api.bilhete(ligacao.chave)) {
                is Resposta.Ok -> return Tentativa.Pronta(r.valor, ligacao.chave, ramal, pessoa)
                is Resposta.Recusa -> when {
                    r.status == 401 && r.erro == "chave" -> return Tentativa.Fora(ligacao.chave)
                    r.status == 409 && r.erro == "pessoa" && !entrouDeNovo -> {
                        entrouDeNovo = true
                        entrada = linker.entrarDeNovo()
                    }
                    else -> return Tentativa.Falhou(if (r.status == 429) r.esperarSegundos else null)
                }
                Resposta.SemRede -> return Tentativa.Falhou(null)
            }
        }
    }

    // A tentativa da vez voltou.
    private fun tentou(r: Tentativa) {
        when (r) {
            Tentativa.SemLigacao -> semLigacao()
            is Tentativa.Fora -> fora(r.chave)
            is Tentativa.Falhou -> {
                semCanal = true
                mostrar()
                marcarTentativa(r.esperarSegundos)
            }
            is Tentativa.Pronta -> {
                // A conta mudou de ramal no meio da tentativa: a próxima confere e troca de pessoa.
                if (r.ramal != ramalDaVez) return conectar()
                chave = r.chave
                mostrar { it.copy(eu = r.pessoa) }
                etapa = Etapa.ABRINDO
                conexao = canal.abrir(r.bilhete, Ouvinte(vez))
            }
        }
    }

    // A próxima tentativa, depois do esperaDaVez (com o 429, o que o servidor pede, se for mais; depois do teste do
    // emulador, não antes do fim da espera dele). Sem rede, nenhuma: a volta dela tenta.
    private fun marcarTentativa(esperarSegundos: Int? = null) {
        if (!online) return esperarARede()
        val ms = maxOf(esperaDaTentativa(tentativa, esperarSegundos), seguraAte - relogio.nowMillis())
        note("chat: nova tentativa em ${segundos(ms)} s")
        esperar(ms)
    }

    // Espera [ms] e tenta de novo, se nada mudou nesse meio-tempo.
    private fun esperar(ms: Long) {
        etapa = Etapa.ESPERANDO
        espera?.cancel()
        val dela = vez
        espera = relogio.schedule(ms) {
            if (vez == dela && etapa == Etapa.ESPERANDO) {
                espera = null
                conectar()
            }
        }
    }

    // Sem rede: nenhuma tentativa até ela voltar, e a faixa.
    private fun esperarARede() {
        etapa = Etapa.ESPERANDO
        espera?.cancel()
        espera = null
        semCanal = true
        mostrar()
    }

    // Os avisos de uma conexão do canal. Eles chegam nas threads da OkHttp (e o abrir com um endereço que não vale
    // avisa o fechou antes de voltar): todos pulam para a thread do estado, e só valem enquanto a conexão é a da vez.
    private inner class Ouvinte(private val dela: Int) : OuvinteDoCanal {
        override fun abriu() = naThread { if (vez == dela) canalAbriu() }

        override fun chegou(texto: String) {
            // Lido aqui: um evento que não é do chat (as reuniões, o mapa) nem pula.
            val evento = eventoDe(texto) ?: return
            naThread { if (vez == dela) eventoChegou(evento) }
        }

        override fun fechou(codigo: Int?) = naThread { if (vez == dela) canalFechou(codigo) }
    }

    // O canal abriu: a faixa sai, a conta das tentativas volta ao começo e a lista é relida. Depois de uma queda, a
    // releitura da volta avisa o que chegou durante ela.
    private fun canalAbriu() {
        etapa = Etapa.ABERTO
        tentativa = 0
        semCanal = false
        note("chat: conectado")
        queda?.let { avisoDaVolta = it.toMutableMap() }
        queda = null
        mostrar()
        reler()
    }

    // O canal fechou sozinho. O 4001 é o celular fora do chat; o resto (outra conexão deste aparelho, o servidor que
    // vai desligar, a queda sem código, o canal que não abriu) tenta de novo.
    private fun canalFechou(codigo: Int?) {
        conexao = null
        if (codigo == FECHOU_FORA) return fora(chave)
        if (etapa == Etapa.ABERTO) note("chat: caiu (código ${codigo ?: SEM_CODIGO})")
        interromper()
        marcarTentativa()
    }

    private fun eventoChegou(e: Evento) {
        when (e) {
            Evento.Fora -> fora(chave)
            is Evento.ComputadorNovo -> {
                mostrar { it.copy(computadorNovo = e.computador) }
                if (!naoPerturbe()) avisos.computadorNovo(e.computador, comSom = !emLigacao())
            }
            is Evento.NovaMensagem -> {
                val m = e.mensagem
                val entrou = aplicarNaLista(DaLista.DoEvento(e))
                avisoDaVolta?.let { it[m.conversa] = maxOf(it[m.conversa] ?: 0L, m.id) }
                // Só a que entrou agora: a que a releitura já trouxe não avisa de novo.
                if (entrou) avisarDaMensagem(m)
            }
            is Evento.Lida, is Evento.ConversaMudou, is Evento.ConversaSaiu -> aplicarNaLista(DaLista.DoEvento(e))
        }
    }

    // Um evento na lista, também por cima da releitura em curso. True: a mensagem entrou agora, como a última.
    private fun aplicarNaLista(d: DaLista): Boolean {
        relendo?.add(d)
        val a = aplicar(ui.value.conversas, d, ::contaComoNaoLida)
        mudarALista(a.conversas)
        if (a.reler) reler()
        return a.entrou
    }

    // Relê a lista (a cada abertura do canal, e quando um evento não basta). Os eventos que chegam durante a releitura
    // valem de novo por cima da resposta, na ordem em que chegaram: ela pode ser de antes deles. Sem o canal aberto,
    // nada: a próxima abertura relê.
    private fun reler() {
        if (etapa != Etapa.ABERTO) return
        if (relendo != null) {
            relerDeNovo = true
            return
        }
        relendo = mutableListOf()
        pedirAsConversas()
    }

    private fun pedirAsConversas() {
        val chave = chave ?: return
        pedidosDaLista++
        naRede(Resposta.SemRede, { api.conversas(chave) }, ::relida)
    }

    private fun relida(r: Resposta<List<Conversa>>) {
        val eventos = relendo ?: return
        when (r) {
            is Resposta.Ok -> {
                var conversas = ordenar(r.valor)
                var deNovo = relerDeNovo
                for (e in eventos) {
                    val a = aplicar(conversas, e, ::contaComoNaoLida)
                    conversas = a.conversas
                    // Uma mensagem que a lista lida não tem como a última pode estar ou não nas não lidas dela (o
                    // servidor lê a última e conta em consultas separadas): contada de novo, passaria a 1 a mais. Uma
                    // leitura nova confere.
                    deNovo = deNovo || a.reler || a.entrou
                }
                relendo = null
                relerDeNovo = false
                falhaDaLista = false
                pedidosDaLista = 0
                mudarALista(conversas, SituacaoDoChat.PRONTO)
                if (deNovo) {
                    reler()
                } else {
                    avisarDoComeco()
                    avisarDaVolta()
                }
            }
            is Resposta.Recusa ->
                if (r.status == 401 && r.erro == "chave") {
                    fora(chave)
                } else {
                    falhouALista(if (r.status == 429) r.esperarSegundos else null)
                }
            Resposta.SemRede -> falhouALista(null)
        }
    }

    // A releitura falhou: a faixa, e outro pedido depois do esperaDaVez (os eventos seguem guardados para ele).
    private fun falhouALista(esperarSegundos: Int?) {
        falhaDaLista = true
        mostrar()
        val ms = esperaDaTentativa(pedidosDaLista, esperarSegundos)
        note("chat: nova tentativa em ${segundos(ms)} s")
        val dela = vez
        esperaDaLista = relogio.schedule(ms) {
            if (vez == dela) {
                esperaDaLista = null
                pedirAsConversas()
            }
        }
    }

    // A lista nova (de um evento ou de uma releitura). A conversa que tinha não lidas e ficou sem nenhuma (lida em
    // outro aparelho), ou que saiu da lista, perde o aviso.
    private fun mudarALista(conversas: List<Conversa>, situacao: SituacaoDoChat? = null) {
        val novas = conversas.associateBy { it.id }
        for (c in ui.value.conversas) {
            if (c.naoLidas > 0 && (novas[c.id]?.naoLidas ?: 0) == 0) avisos.lida(c.id)
        }
        mostrar { it.copy(conversas = conversas, situacao = situacao ?: it.situacao) }
    }

    // A mensagem conta nas não lidas: nem as minhas, nem os avisos de grupo (como no servidor), nem a da conversa lida
    // na hora.
    private fun contaComoNaoLida(m: Mensagem): Boolean =
        m.tipo != TipoDaMensagem.AVISO && m.autor?.id != ui.value.eu && !lidaNaHora(m.conversa)

    // A conversa aberta com o app na frente, em que o que chega já é visto. A sessão ainda não abre conversas: nenhuma.
    private fun lidaNaHora(conversa: Long): Boolean = false

    // O aviso de uma mensagem que entrou na lista: nunca das minhas (também as do meu outro aparelho), dos avisos de
    // grupo e da conversa lida na hora, e nunca no "Não perturbe".
    private fun avisarDaMensagem(m: Mensagem) {
        if (!contaComoNaoLida(m) || naoPerturbe()) return
        val c = ui.value.conversas.find { it.id == m.conversa } ?: return
        avisos.mensagem(c, m, comSom = !emLigacao())
    }

    // A primeira lista da pessoa: as conversas com não lidas, em silêncio (o app que começou de novo).
    private fun avisarDoComeco() {
        if (!primeiraLista) return
        primeiraLista = false
        if (naoPerturbe()) return
        for (c in ui.value.conversas) if (c.naoLidas > 0) avisos.resumo(c, comSom = false)
    }

    // A releitura da volta de uma queda: um aviso por conversa com uma última mais nova que a vista (a que chegou pelos
    // eventos já avisou) e com não lidas, sem limite de idade (spec 4.2).
    private fun avisarDaVolta() {
        val vistas = avisoDaVolta ?: return
        avisoDaVolta = null
        if (naoPerturbe()) return
        val comSom = !emLigacao()
        for (c in ui.value.conversas) {
            val ultima = c.ultima ?: continue
            if (c.naoLidas > 0 && ultima.id > (vistas[c.id] ?: 0L)) avisos.resumo(c, comSom)
        }
    }

    // A queda começou: a última mensagem de cada conversa. Uma queda antes de a releitura da volta anterior acabar
    // continua do que ela tinha (o que chegou na queda de antes ainda não avisou). Antes da primeira lista, nada: o
    // começo avisa tudo, em silêncio.
    private fun comecarAQueda() {
        if (primeiraLista) return
        queda = avisoDaVolta ?: ui.value.conversas.associate { it.id to (it.ultima?.id ?: 0L) }
        avisoDaVolta = null
    }

    // A conexão da vez acaba sem o celular sair do chat (o canal caiu, a rede saiu, o teste o derrubou): o canal fecha,
    // a queda começa, se ele estava aberto, e a faixa aparece.
    private fun interromper() {
        val aberto = etapa == Etapa.ABERTO
        acabarAConexao()
        if (aberto) comecarAQueda()
        semCanal = true
        mostrar()
    }

    // A conexão da vez acaba: o canal fecha (sem esperar o fechou), a tentativa e a releitura dela param, e o que ainda
    // vier delas não vale mais.
    private fun acabarAConexao() {
        vez++
        conexao?.fechar()
        conexao = null
        chave = null
        espera?.cancel()
        espera = null
        relendo = null
        relerDeNovo = false
        falhaDaLista = false
        pedidosDaLista = 0
        esperaDaLista?.cancel()
        esperaDaLista = null
    }

    // Outro ramal na conta: a conexão acaba, e a memória, os avisos e os arquivos da pessoa de antes somem na hora.
    private fun trocarDePessoa() {
        note("chat: outra pessoa")
        acabarAConexao()
        tentativa = 0
        esquecer(SituacaoDoChat.ENTRANDO, limpar = true)
    }

    // O celular saiu do chat: a ligação gravada é esquecida se ainda é a da [chave] (uma ligação nova, feita nesse
    // meio-tempo, fica; sem a chave, a entrada já a esqueceu), e tudo para até ligar de novo.
    private fun fora(chave: String?) {
        note("chat: fora do chat")
        if (chave != null && store.load()?.chave == chave) store.clear()
        semLigacao()
    }

    // Sem a ligação ao chat ou sem a conta: a conexão acaba, a memória da pessoa some (com os avisos e os arquivos) e a
    // sessão espera o agora.
    private fun semLigacao() {
        acabarAConexao()
        etapa = Etapa.SEM_LIGACAO
        val tinhaPessoa = ramalDaVez != null
        ramalDaVez = null
        tentativa = 0
        esquecer(SituacaoDoChat.SEM_LIGACAO, limpar = tinhaPessoa)
    }

    // A memória da pessoa some: a lista, a faixa e o que os avisos guardam. Com [limpar], também as notificações e os
    // arquivos dela.
    private fun esquecer(situacao: SituacaoDoChat, limpar: Boolean) {
        semCanal = false
        primeiraLista = true
        queda = null
        avisoDaVolta = null
        mostrar { ChatUi(situacao = situacao) }
        if (limpar) {
            avisos.limpar()
            limparArquivos()
        }
    }

    // Com o canal aberto como a pessoa de agora, a entrada só leva ao servidor o nome mudado (ele guarda a pessoa pelo
    // ramal): nada limpa.
    private fun atualizarONome() {
        naRede(Entrada.SemRede, linker::entrarSePreciso) { entrada ->
            when (entrada) {
                Entrada.Tirado -> fora(null)
                Entrada.SemLigacao -> semLigacao()
                Entrada.JaEstava, Entrada.Entrou, Entrada.SemRede -> {}
            }
        }
    }

    // A tentativa, ou o canal, está em curso.
    private fun ativa(): Boolean = etapa == Etapa.TENTANDO || etapa == Etapa.ABRINDO || etapa == Etapa.ABERTO

    // A espera antes da tentativa [n] (0 é a primeira, logo): a da vez ou, com um 429, o que o servidor pede, se for
    // mais; até 60 s.
    private fun esperaDaTentativa(n: Int, esperarSegundos: Int?): Long {
        val daVez = esperaDaVez(n, aleatorio())
        return if (esperarSegundos == null) daVez else minOf(maxOf(daVez, esperarSegundos * 1000L), ESPERA_MAXIMA_MS)
    }

    private fun segundos(ms: Long): Long = (ms + 500) / 1000

    // A ui nova: a faixa vem da queda e da falha da lista, e o número é a soma das não lidas.
    private fun mostrar(muda: (ChatUi) -> ChatUi = { it }) {
        val nova = muda(mutableUi.value)
        mutableUi.value = nova.copy(
            conectado = !(semCanal || falhaDaLista),
            naoLidas = nova.conversas.sumOf { it.naoLidas },
        )
    }

    private fun naThread(acao: () -> Unit) {
        relogio.schedule(0, acao)
    }

    // O [trabalho] na rede; o [depois] volta à thread do estado, só se a vez ainda é a mesma. Uma exceção no trabalho
    // vale como a [falha], sem o texto dela (ele pode ter o endereço), e nunca derruba o app.
    private fun <T> naRede(falha: T, trabalho: () -> T, depois: (T) -> Unit) {
        val dela = vez
        rede.execute {
            val r = try {
                trabalho()
            } catch (_: Exception) {
                falha
            }
            naThread { if (vez == dela) depois(r) }
        }
    }

    // Em que pé a conexão está.
    private enum class Etapa {
        PARADA,       // antes do start, ou depois do stop
        SEM_LIGACAO,  // sem a ligação ou sem a conta: espera o agora
        ESPERANDO,    // a próxima tentativa marcada, ou a volta da rede
        TENTANDO,     // a entrada e o bilhete, na rede
        ABRINDO,      // o canal pedido, sem o abriu
        ABERTO,       // o canal aberto
    }

    // O que uma tentativa deu, na rede. A chave e o bilhete não vão para nenhum texto.
    private sealed interface Tentativa {
        data object SemLigacao : Tentativa

        class Fora(val chave: String?) : Tentativa

        class Falhou(val esperarSegundos: Int?) : Tentativa

        class Pronta(val bilhete: String, val chave: String, val ramal: String, val pessoa: Long) : Tentativa
    }

    private companion object {
        /** O código, no diagnóstico, de uma conexão que caiu sem o fechamento do servidor (o 1006 do WebSocket). */
        const val SEM_CODIGO = 1006

        /** A espera mais longa entre duas tentativas (spec 10). */
        const val ESPERA_MAXIMA_MS = 60_000L
    }
}
