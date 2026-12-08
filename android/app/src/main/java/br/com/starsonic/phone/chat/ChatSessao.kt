package br.com.starsonic.phone.chat

import br.com.starsonic.phone.core.Clock
import br.com.starsonic.phone.core.Scheduled
import br.com.starsonic.phone.data.AccountStore
import java.io.File
import java.util.UUID
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine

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
 * - **A lista da empresa** ([listaDaEmpresa]): o aviso `listaDeContatos` entrega a versão dele, e cada abertura do
 *   canal (a primeira e cada volta) entrega null, para quem a recebe conferir a lista. Ela roda na thread do chat.
 * - **O diagnóstico** ([note]) recebe só os estados: "chat: conectado", "chat: caiu (código N)", "chat: nova tentativa
 *   em N s", "chat: fora do chat" e "chat: outra pessoa".
 * - **A conversa aberta** ([abrir], a [Abertura] do ConversaAberta.kt) é a da tela: as páginas dela, a volta do canal e
 *   a leitura. Com o app na frente ([naFrente]), ela é lida na hora: as não lidas dela ficam 0, o aviso dela sai, e a
 *   leitura vai até a mais nova, uma vez por id ([lidas]). Uma conversa que sai da lista fecha a aberta.
 * - **Os envios** ([enviar]): cada anexo e o texto de um Enviar são um [Pendente] da conversa, com um idLocal novo,
 *   que fica também com a conversa fechada e sai quando chega a mensagem com o mesmo idLocal (pela resposta, pelo
 *   evento ou numa página). Uma conversa que sai da lista leva os pendentes dela.
 * - **O lote** (o R38 do envios.ts do PC): um Enviar manda os anexos na ordem e o texto por último, um de cada vez (o
 *   servidor dá os ids na ordem em que as mensagens chegam a ele): o pedido de um só sai quando o do anterior acabou.
 *   Uma falha que o [tentarDeNovo] resolve (sem rede, um 5xx, um 429, uma recusa) deixa "Não enviada" o da vez e os
 *   que esperavam depois dele; o anexo que não prepara (não lê, ou passa de 25 MB) fica "Não enviada" sozinho, e o
 *   lote segue. O [tentarDeNovo] põe o item de volta a esperar, com os que não foram depois dele, e manda o mesmo
 *   idLocal (o servidor grava uma mensagem só). Enviares diferentes não esperam um pelo outro.
 * - **Os anexos** sobem um de cada vez, também os de Enviares diferentes (um upload ocupa uma thread da rede só), na
 *   ordem em que a vez deles chega: o preparo ([Anexos.preparar]: a foto sem o GPS, a miniatura), o upload, a
 *   miniatura (a que falha não segura a mensagem) e a mensagem com o arquivo. O [tentarDeNovo] manda só o que falta:
 *   depois do upload, só a mensagem; depois do 400 do campo "arquivo", o upload de novo. O arquivo preparado sai
 *   quando a mensagem chega, quando a conversa sai da lista e na troca de pessoa.
 * - **Os downloads** ([arquivo], [miniatura]) vão para a pasta da pessoa da vez ([PastaDoChat]), pela rede só deles
 *   ([redeDosDownloads]): um arquivo grande numa rede lenta não segura a volta do canal, a lista nem os envios. O que
 *   já está na pasta não baixa de novo, e o mesmo arquivo pedido de novo espera o download que já vai. O 410 é
 *   "Arquivo expirado", e a mensagem dele na conversa aberta passa a expirada.
 * - **As ações das telas** ([colegas], [criarDupla]…) vão uma vez cada e devolvem o [Resultado], com o texto da falha
 *   ([textoDaFalha]). A conversa que uma tela cria entra na lista na hora, e o grupo de que a pessoa sai sai dela.
 *
 * Threads: o estado vive na thread do [relogio] (um relógio só do chat), e os métodos públicos pulam para ela e voltam
 * na hora. A rede, que bloqueia, vai para o executor [rede] (os downloads, para o [redeDosDownloads]); cada resposta
 * volta à thread do estado e só vale se a vez ainda é a mesma (ela sobe a cada troca de pessoa, [stop], e conexão nova
 * ou que acaba). Os avisos do canal também pulam para ela, e só valem os da conexão da vez. Os pedidos da pessoa (os
 * envios, os anexos, os downloads, as páginas, a leitura e as ações) não dependem da conexão: a resposta deles vale
 * enquanto a pessoa for a mesma ([vezDaPessoa]), também depois de uma volta do canal. O 409 "pessoa" neles entra de
 * novo e pede mais uma vez. O que um preparo ou um download de outra pessoa deixa na pasta sai quando a resposta volta.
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
    private val anexos: Anexos,
    private val pasta: PastaDoChat,
    private val redeDosDownloads: Executor,
    private val limparArquivos: () -> Unit,
    private val note: (String) -> Unit,
    private val listaDaEmpresa: (versao: String?) -> Unit = {},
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

    // Sobe cada vez que a memória da pessoa some (a troca de pessoa, o stop, o celular fora do chat, a conta ou a
    // ligação que saem): a resposta de um envio, de uma página, da leitura ou de uma ação de antes não vale mais. A
    // rede também a lê: um pedido que ainda não saiu quando ela sobe não sai (ele iria como a pessoa nova).
    @Volatile private var vezDaPessoa = 0

    // A chave com que a pessoa da vez entrou (null: nenhuma pessoa no chat ainda). Ela fica entre as conexões: os
    // pedidos da pessoa a usam também com o canal caído.
    private var chaveDaPessoa: String? = null

    // O app está na frente (a tela principal, entre o onResume e o onPause).
    private var naFrente = false

    // A conversa aberta (null: nenhuma), e até onde cada conversa já foi lida (mandada daqui, ou lida em outro aparelho
    // meu): o mesmo id nunca vai de novo.
    private var abertura: Abertura? = null
    private val lidas = mutableMapOf<Long, Long>()

    // As minhas mensagens que ainda não foram, de todas as conversas, na ordem em que foram escritas, e a tentativa de
    // agora de cada envio, pelo idLocal.
    private val pendentes = mutableListOf<Pendente>()
    private val tentativasDosEnvios = mutableMapOf<String, Int>()

    // O lote (o Enviar) de cada envio, pelo idLocal, até a mensagem dele chegar ou ele sair.
    private val lotes = mutableMapOf<String, Lote>()

    // Os anexos: os que esperam a vez de subir, na ordem (um sobe de cada vez, também os de Enviares diferentes); o da
    // vez; e o que cada um já preparou (o arquivo sem o GPS e a miniatura, até a mensagem dele chegar ou ele sair).
    private val filaDosAnexos = mutableListOf<String>()
    private var anexoDaVez: String? = null
    private val preparados = mutableMapOf<String, Preparado>()

    // Os downloads em curso (cada arquivo, ou miniatura, de cada pessoa): quem pede o mesmo espera o que já vai.
    private val downloads = mutableMapOf<Download, MutableList<(Resultado<File>) -> Unit>>()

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
     * Abre a [conversa] na tela (a que estava aberta fecha): as 50 mais novas e, com o app na frente, a leitura. Sem a
     * pessoa no chat ainda, as mensagens vêm quando ela entrar; uma conversa que não está na lista dela fecha.
     */
    fun abrir(conversa: Long) {
        naThread {
            fecharAAbertura()
            val a = Abertura(conversa, DaAbertura())
            abertura = a
            // Com o app na frente, as não lidas dela saem, com o aviso; fora da lista da pessoa, ela fecha.
            mudarALista(ui.value.conversas)
            if (abertura === a && chaveDaPessoa != null) a.carregar()
        }
    }

    /** Fecha a conversa aberta: o que ainda chegar das páginas dela não vale (os envios dela continuam). */
    fun fechar() {
        naThread {
            fecharAAbertura()
            mostrar()
        }
    }

    /**
     * O app foi para a frente ou saiu dela (o onResume e o onPause da tela principal). Na frente, a conversa aberta é
     * lida na hora: as não lidas dela saem, com o aviso, e a leitura vai até a mais nova. Fora dela (outra tela, ou a
     * tela apagada), o que chega na aberta conta e avisa.
     */
    fun naFrente(sim: Boolean) {
        naThread {
            if (sim == naFrente) return@naThread
            naFrente = sim
            if (!sim) return@naThread
            mudarALista(ui.value.conversas)
            lerAAberta()
        }
    }

    /** As 50 anteriores à primeira da conversa aberta (o alto da lista apareceu), uma página de cada vez. */
    fun maisAntigas() {
        naThread { abertura?.maisAntigas() }
    }

    /**
     * O Enviar da conversa aberta (a tela chama uma vez por Enviar): os [anexos], até os 10 primeiros, cada um numa
     * mensagem, e o [texto] por último, se ele vai ([textoQueVai]: não vai o vazio, o só de espaços, nem o de mais de
     * 4.000 pontos de código). Cada um é um pendente "Enviando…", com um idLocal novo (um UUID), e o lote os manda um
     * de cada vez, na ordem. Nada vai na conversa a dois com quem saiu do chat.
     */
    fun enviar(texto: String, anexos: List<AnexoEscolhido>) {
        naThread {
            val a = abertura ?: return@naThread
            if (!podeEscrever(a.id)) return@naThread
            val novos = anexos.take(MAX_ANEXOS).mapTo(mutableListOf()) {
                Pendente(UUID.randomUUID().toString(), a.id, null, it, EstadoDoEnvio.ENVIANDO)
            }
            if (textoQueVai(texto)) {
                novos += Pendente(UUID.randomUUID().toString(), a.id, texto, null, EstadoDoEnvio.ENVIANDO)
            }
            if (novos.isEmpty()) return@naThread
            val lote = Lote(novos.mapTo(mutableListOf()) { it.idLocal })
            for (id in lote.itens) lotes[id] = lote
            pendentes += novos
            mostrar()
            andarOLote(lote)
        }
    }

    /** Um Enviar só com o [texto] (um lote só dele): ele não espera os anexos de outro Enviar. */
    fun enviarTexto(texto: String) = enviar(texto, emptyList())

    /** Um Enviar só com os [anexos], até os 10 primeiros, cada um numa mensagem, na ordem. */
    fun enviarAnexos(anexos: List<AnexoEscolhido>) = enviar("", anexos)

    /**
     * O "Tentar de novo" de uma mensagem "Não enviada": ela volta a esperar a vez no lote dela, com as do lote depois
     * dela que também não foram, e o lote anda, na ordem. Cada uma vai com o mesmo idLocal (o servidor grava uma
     * mensagem só), e um anexo manda só o que falta.
     */
    fun tentarDeNovo(idLocal: String) {
        naThread {
            val lote = lotes[idLocal] ?: return@naThread
            if (!naoFoi(idLocal)) return@naThread
            for (id in lote.itens.drop(lote.itens.indexOf(idLocal))) {
                if (id == lote.daVez || id in lote.esperando || !naoFoi(id)) continue
                lote.esperando += id
                trocarOPendente(id) { it.copy(estado = EstadoDoEnvio.ENVIANDO) }
            }
            andarOLote(lote)
        }
    }

    /**
     * O arquivo [a] na pasta da pessoa da vez: o que já está lá, ou baixado agora (só um download de cada vez para o
     * mesmo arquivo: quem pede de novo espera o que está indo). O 410 é "Arquivo expirado", sem arquivo pela metade, e
     * a mensagem dele na conversa aberta passa a expirada; as outras falhas dizem o toast ([textoDaFalha]).
     */
    suspend fun arquivo(a: Arquivo): Resultado<File> = baixar(a, miniatura = false)

    /** A miniatura da foto [a], como o [arquivo]: null sem ela (nada é pedido), ou se ela não veio. */
    suspend fun miniatura(a: Arquivo): File? =
        if (!a.miniatura) null else (baixar(a, miniatura = true) as? Resultado.Ok)?.valor

    /** Os colegas da empresa que já usam o chat (sem a pessoa da vez), em ordem de nome. */
    suspend fun colegas(): Resultado<List<Pessoa>> = acao(pedido = { chave, _ -> api.pessoas(chave) }) { it }

    /** A conversa a dois com a pessoa [com] (a que já existe, ou uma nova), já na lista. */
    suspend fun criarDupla(com: Long): Resultado<Conversa> =
        acao(pedido = { chave, _ -> api.criarDupla(chave, com) }, deu = ::naLista)

    /** O grupo novo, com quem cria cuidando dele, já na lista. */
    suspend fun criarGrupo(nome: String, pessoas: List<Long>): Resultado<Conversa> =
        acao(pedido = { chave, _ -> api.criarGrupo(chave, nome, pessoas) }, deu = ::naLista)

    /** Os membros do grupo: quem cuida primeiro, e o resto em ordem de nome. */
    suspend fun membros(conversa: Long): Resultado<List<Membro>> =
        acao(conversa, { chave, _ -> api.membros(chave, conversa) }) { it }

    /** Põe as [pessoas] no grupo (só quem cuida); a lista muda pelo evento `conversa`. */
    suspend fun porPessoas(conversa: Long, pessoas: List<Long>): Resultado<Unit> =
        acao(conversa, { chave, _ -> api.porPessoas(chave, conversa, pessoas) }) {}

    /** Tira a [pessoa] do grupo (só quem cuida); a lista muda pelo evento `conversa`. */
    suspend fun tirar(conversa: Long, pessoa: Long): Resultado<Unit> =
        acao(conversa, { chave, _ -> api.tirar(chave, conversa, pessoa) }) {}

    /**
     * Sai do grupo (tira a pessoa da vez): ele sai da lista na hora, com a conversa aberta e os pendentes dele, sem
     * esperar o `conversaSaiu`.
     */
    suspend fun sair(conversa: Long): Resultado<Unit> =
        acao(conversa, { chave, eu -> api.tirar(chave, conversa, eu) }) {
            aplicarNaLista(DaLista.DoEvento(Evento.ConversaSaiu(conversa)))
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
                chaveDaPessoa = r.chave
                mostrar { it.copy(eu = r.pessoa) }
                etapa = Etapa.ABRINDO
                conexao = canal.abrir(r.bilhete, Ouvinte(vez))
                // A conversa aberta antes de a pessoa entrar carrega agora.
                abertura?.carregar()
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

    // O canal abriu: a faixa sai, a conta das tentativas volta ao começo, e a lista e a conversa aberta buscam o que
    // pode ter ficado de fora. Depois de uma queda, a releitura da volta avisa o que chegou durante ela.
    private fun canalAbriu() {
        etapa = Etapa.ABERTO
        tentativa = 0
        semCanal = false
        note("chat: conectado")
        queda?.let { avisoDaVolta = it.toMutableMap() }
        queda = null
        mostrar()
        reler()
        abertura?.conectou()
        // A lista da empresa pode ter mudado com o canal fechado: confere (o aviso dessa mudança se perdeu).
        listaDaEmpresa(null)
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
                abertura?.takeIf { it.id == m.conversa }?.chegou(m, pelosEventos = true)
                chegaram(listOf(m))
                mostrar()
                // Só a que entrou agora: a que a releitura já trouxe não avisa de novo.
                if (entrou) avisarDaMensagem(m)
            }
            is Evento.Lida -> {
                // Lida em outro aparelho meu: a leitura daqui não vai até lá de novo.
                lidas[e.conversa] = maxOf(lidas[e.conversa] ?: 0L, e.ate)
                aplicarNaLista(DaLista.DoEvento(e))
            }
            is Evento.ConversaMudou, is Evento.ConversaSaiu -> aplicarNaLista(DaLista.DoEvento(e))
            is Evento.ListaDeContatos -> listaDaEmpresa(e.versao)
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

    // A lista nova (de um evento, de uma releitura, de uma ação, ou a de agora quando a conversa aberta vai para a
    // frente). A conversa lida na hora fica sem não lidas, como no `mudar` do PC. A que tinha não lidas e ficou sem
    // nenhuma (lida aqui ou em outro aparelho), ou que saiu da lista, perde o aviso; a que saiu leva os pendentes dela
    // (o que ainda chegar dos envios dela não vale). Com a lista da pessoa, a conversa aberta que não está nela fecha.
    private fun mudarALista(conversas: List<Conversa>, situacao: SituacaoDoChat? = null) {
        val lista = conversas.map { if (it.naoLidas > 0 && lidaNaHora(it.id)) it.copy(naoLidas = 0) else it }
        val novas = lista.associateBy { it.id }
        for (c in ui.value.conversas) {
            if (c.naoLidas > 0 && (novas[c.id]?.naoLidas ?: 0) == 0) avisos.lida(c.id)
            if (c.id !in novas) soltarOsPendentes(c.id)
        }
        val agora = situacao ?: ui.value.situacao
        val aberta = abertura
        if (agora == SituacaoDoChat.PRONTO && aberta != null && aberta.id !in novas) fecharAAbertura()
        mostrar { it.copy(conversas = lista, situacao = agora) }
    }

    // A mensagem conta nas não lidas: nem as minhas, nem os avisos de grupo (como no servidor), nem a da conversa lida
    // na hora.
    private fun contaComoNaoLida(m: Mensagem): Boolean =
        m.tipo != TipoDaMensagem.AVISO && m.autor?.id != ui.value.eu && !lidaNaHora(m.conversa)

    // A conversa aberta com o app na frente: o que chega nela já é visto.
    private fun lidaNaHora(conversa: Long): Boolean = naFrente && abertura?.id == conversa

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
    // vier delas não vale mais. Sem os eventos, a conversa aberta pode perder uma mensagem até a volta.
    private fun acabarAConexao() {
        vez++
        abertura?.caiu()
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

    // A memória da pessoa some: a lista, a conversa aberta, os pendentes (com os arquivos preparados e a fila dos
    // anexos), as leituras, a faixa e o que os avisos guardam, e nada do que ainda chegar dos pedidos dela vale. Com
    // [limpar], também as notificações e os arquivos dela.
    private fun esquecer(situacao: SituacaoDoChat, limpar: Boolean) {
        vezDaPessoa++
        chaveDaPessoa = null
        fecharAAbertura()
        pendentes.clear()
        tentativasDosEnvios.clear()
        for (p in preparados.values) p.descartar()
        preparados.clear()
        filaDosAnexos.clear()
        anexoDaVez = null
        lotes.clear()
        lidas.clear()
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

    // A ui nova: a faixa vem da queda, da falha da lista e da falha de uma página da conversa aberta; o número é a soma
    // das não lidas; e a conversa aberta é a de agora, com os pendentes dela depois das mensagens.
    private fun mostrar(muda: (ChatUi) -> ChatUi = { it }) {
        val nova = muda(mutableUi.value)
        val a = abertura
        mutableUi.value = nova.copy(
            conectado = !(semCanal || falhaDaLista || a?.falhou == true),
            naoLidas = nova.conversas.sumOf { it.naoLidas },
            aberta = a?.let {
                ConversaAberta(it.id, it.mensagens, it.temMaisAntigas, it.carregando, pendentesDe(it.id))
            },
        )
    }

    private fun pendentesDe(conversa: Long): List<Pendente> = pendentes.filter { it.conversa == conversa }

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

    // A conversa aberta sai da tela: as esperas dela acabam, e o que ainda chegar dela não vale.
    private fun fecharAAbertura() {
        abertura?.soltar()
        abertura = null
    }

    // A leitura da conversa aberta, com o app na frente: até a mais nova, cada id uma vez só. A que não chega ao
    // servidor fica para a próxima vez (a mensagem nova, a volta do app para a frente).
    private fun lerAAberta() {
        val a = abertura ?: return
        val ate = a.mensagens.lastOrNull()?.id ?: return
        if (!naFrente || chaveDaPessoa == null) return
        val conversa = a.id
        val antes = lidas[conversa] ?: 0L
        if (ate <= antes) return
        lidas[conversa] = ate
        comoAPessoa({ chave, _ -> api.lida(chave, conversa, ate) }) { r, chave ->
            when {
                ehChave(r) -> fora(chave)
                r !is Resposta.Ok && lidas[conversa] == ate -> lidas[conversa] = antes
            }
        }
    }

    // O que a conversa aberta usa da sessão.
    private inner class DaAbertura : ContextoDaAbertura {
        override val eventosNoAr: Boolean
            get() = etapa == Etapa.ABERTO

        override val conexao: Int
            get() = vez

        // Sem a pessoa no chat, ou com a resposta de outra, vale como uma falha: a abertura de outra pessoa já foi
        // solta, e a desta tenta de novo.
        override fun pedirPagina(conversa: Long, antes: Long?, depois: Long?, resposta: (Resposta<Pagina>) -> Unit) {
            comoAPessoa(
                { chave, _ -> api.mensagens(chave, conversa, antes, depois) },
                outra = { resposta(Resposta.SemRede) },
            ) { r, _ -> resposta(r) }
        }

        override fun depoisDaEspera(tentativa: Int, esperarSegundos: Int?, acao: () -> Unit): Scheduled =
            relogio.schedule(esperaDaTentativa(tentativa, esperarSegundos)) { if (online) acao() }

        override fun mudou() = mostrar()

        override fun chegaram(mensagens: List<Mensagem>) = this@ChatSessao.chegaram(mensagens)

        override fun ler() = lerAAberta()

        override fun naoEMais() = reler()

        override fun fora() = this@ChatSessao.fora(chaveDaPessoa)
    }

    // A conversa está na lista, e não é a conversa a dois com quem saiu do chat.
    private fun podeEscrever(conversa: Long): Boolean {
        val c = ui.value.conversas.find { it.id == conversa } ?: return false
        return !(c.tipo == TipoDaConversa.DUPLA && c.com?.saiu == true)
    }

    // Sem um item do lote indo, sai o primeiro que espera, na ordem do Enviar: o texto vai na hora, e o anexo entra na
    // fila dos anexos (ele sobe quando os de outros Enviares que já esperavam acabarem).
    private fun andarOLote(lote: Lote) {
        if (lote.daVez != null) return
        val p = lote.itens.firstNotNullOfOrNull { id ->
            if (lote.esperando.remove(id)) pendentes.find { it.idLocal == id } else null
        } ?: return
        lote.daVez = p.idLocal
        if (p.anexo == null) return mandar(p)
        filaDosAnexos += p.idLocal
        andarAFila()
    }

    // Uma tentativa do envio do [p], como a pessoa da vez: o texto, ou o anexo ([mandarOAnexo]). A mensagem que volta
    // vale mesmo de uma tentativa anterior (o mesmo idLocal é a mesma mensagem); a falha só vale da tentativa de agora,
    // e deixa "Não enviada" ([falhouOEnvio]).
    private fun mandar(p: Pendente) {
        val tentativa = (tentativasDosEnvios[p.idLocal] ?: 0) + 1
        tentativasDosEnvios[p.idLocal] = tentativa
        if (p.anexo != null) return mandarOAnexo(p, tentativa)
        comoAPessoa(
            { chave, _ -> api.enviarTexto(chave, p.conversa, p.idLocal, p.texto.orEmpty()) },
            outra = { falhouOEnvio(p.idLocal, tentativa) },
        ) { r, chave ->
            when {
                r is Resposta.Ok -> enviou(p.idLocal, r.valor)
                ehChave(r) -> fora(chave)
                else -> falhouOEnvio(p.idLocal, tentativa)
            }
        }
    }

    // Sem um anexo indo, sobe o primeiro da fila.
    private fun andarAFila() {
        if (anexoDaVez != null) return
        val id = filaDosAnexos.removeFirstOrNull() ?: return
        val p = pendentes.find { it.idLocal == id } ?: return andarAFila()
        anexoDaVez = id
        mandar(p)
    }

    // Uma tentativa do anexo da vez, do que falta: o preparo (na rede, porque ele lê o arquivo), o upload, a miniatura
    // e a mensagem com o arquivo; com o id do upload no pendente, só a mensagem. Cada passo só começa se a tentativa
    // ainda é a de agora.
    private fun mandarOAnexo(p: Pendente, tentativa: Int) {
        val arquivo = p.arquivo
        val preparado = preparados[p.idLocal]
        when {
            arquivo != null -> mandarAMensagem(p, arquivo, tentativa)
            preparado != null -> subir(p, preparado, tentativa)
            else -> preparar(p, tentativa)
        }
    }

    // O preparo do anexo, na rede: o arquivo sem o GPS e a miniatura, na pasta da pessoa (null: ele não lê, ou passa de
    // 25 MB, e fica "Não enviada" sozinho, porque o "Tentar de novo" não resolve: o lote segue). O que volta para outra
    // pessoa, ou para uma tentativa que não é mais a de agora, é descartado: o temporário sai.
    private fun preparar(p: Pendente, tentativa: Int) {
        val anexo = p.anexo ?: return
        val eu = ui.value.eu ?: return falhouOEnvio(p.idLocal, tentativa)
        val dela = vezDaPessoa
        rede.execute {
            val preparado = try {
                if (vezDaPessoa == dela) anexos.preparar(anexo, eu) else null
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
            naThread {
                when {
                    vezDaPessoa != dela || tentativasDosEnvios[p.idLocal] != tentativa -> preparado?.descartar()
                    preparado == null -> falhouOEnvio(p.idLocal, tentativa, paraOLote = false)
                    else -> {
                        preparados[p.idLocal] = preparado
                        subir(p, preparado, tentativa)
                    }
                }
            }
        }
    }

    // O upload do arquivo preparado, com o tamanho dele. O id que volta fica no pendente (o "Tentar de novo" depois
    // dele só manda a mensagem); uma foto, para o servidor, com miniatura manda a miniatura antes da mensagem.
    private fun subir(p: Pendente, preparado: Preparado, tentativa: Int) {
        comoAPessoa(
            { chave, _ -> api.subirArquivo(chave, preparado.nome, preparado.tipo, preparado.tamanho, preparado.abrir) },
            outra = { falhouOEnvio(p.idLocal, tentativa) },
        ) { r, chave ->
            when {
                ehChave(r) -> fora(chave)
                tentativasDosEnvios[p.idLocal] != tentativa -> {}
                r is Resposta.Ok -> {
                    val arquivo = r.valor
                    trocarOPendente(p.idLocal) { it.copy(arquivo = arquivo.id) }
                    val jpeg = preparado.miniatura
                    if (jpeg != null && arquivo.foto) {
                        mandarAMiniatura(p, arquivo.id, jpeg, tentativa)
                    } else {
                        mandarAMensagem(p, arquivo.id, tentativa)
                    }
                }
                else -> falhouOEnvio(p.idLocal, tentativa)
            }
        }
    }

    // A miniatura da foto: a que falha não segura a mensagem (só o 401 "chave" para tudo).
    private fun mandarAMiniatura(p: Pendente, arquivo: String, jpeg: ByteArray, tentativa: Int) {
        comoAPessoa(
            { chave, _ -> api.subirMiniatura(chave, arquivo, jpeg) },
            outra = { falhouOEnvio(p.idLocal, tentativa) },
        ) { r, chave ->
            when {
                ehChave(r) -> fora(chave)
                tentativasDosEnvios[p.idLocal] == tentativa -> mandarAMensagem(p, arquivo, tentativa)
            }
        }
    }

    // A mensagem com o [arquivo], com o idLocal do pendente; a que volta vale mesmo de uma tentativa anterior, como a
    // do texto. O 400 "invalido" do campo "arquivo" (o upload expirou, ou saiu do servidor 24 horas depois sem
    // mensagem) tira o id do pendente: a próxima tentativa sobe o arquivo de novo (o envios.ts do PC). Ele para o lote
    // como as outras falhas que o "Tentar de novo" resolve.
    private fun mandarAMensagem(p: Pendente, arquivo: String, tentativa: Int) {
        comoAPessoa(
            { chave, _ -> api.enviarArquivo(chave, p.conversa, p.idLocal, arquivo) },
            outra = { falhouOEnvio(p.idLocal, tentativa) },
        ) { r, chave ->
            when {
                r is Resposta.Ok -> enviou(p.idLocal, r.valor)
                ehChave(r) -> fora(chave)
                else -> {
                    val semOArquivo = r is Resposta.Recusa && r.status == 400 && r.erro == "invalido" &&
                        r.campo == "arquivo"
                    if (semOArquivo && tentativasDosEnvios[p.idLocal] == tentativa) {
                        trocarOPendente(p.idLocal) { it.copy(arquivo = null) }
                    }
                    falhouOEnvio(p.idLocal, tentativa)
                }
            }
        }
    }

    // A mensagem do envio [idLocal] voltou na resposta: ela entra ([chegouOEnvio]), e a vez dele passa, também se ela
    // não o tirou dos pendentes (a fila dos anexos e o lote não ficam presos).
    private fun enviou(idLocal: String, m: Mensagem) {
        chegouOEnvio(m)
        passouAVez(idLocal)
    }

    // A tentativa de agora do envio [idLocal] não foi: ele fica "Não enviada", e a vez dele passa. Com [paraOLote] (uma
    // falha que o "Tentar de novo" resolve), os do lote que esperavam depois dele também ficam "Não enviada" (eles não
    // passam na frente dele); sem ela (o anexo que não prepara), o lote segue com o próximo.
    private fun falhouOEnvio(idLocal: String, tentativa: Int, paraOLote: Boolean = true) {
        if (tentativasDosEnvios[idLocal] != tentativa) return
        naoEnviada(idLocal)
        val lote = lotes[idLocal]
        if (paraOLote && lote != null && lote.daVez == idLocal) {
            for (id in lote.itens.drop(lote.itens.indexOf(idLocal) + 1)) if (lote.esperando.remove(id)) naoEnviada(id)
        }
        passouAVez(idLocal)
    }

    // O pedido do envio [idLocal] acabou (a mensagem voltou, ou ele falhou): a vez dele na fila dos anexos e no lote
    // passa ao próximo que espera.
    private fun passouAVez(idLocal: String) {
        acabouOAnexo(idLocal)
        val lote = lotes[idLocal] ?: return
        if (lote.daVez != idLocal) return
        lote.daVez = null
        andarOLote(lote)
    }

    // O anexo [idLocal] deixou a vez de subir (a mensagem dele chegou, ele falhou ou saiu): sobe o próximo da fila.
    private fun acabouOAnexo(idLocal: String) {
        if (anexoDaVez != idLocal) return
        anexoDaVez = null
        andarAFila()
    }

    // A mensagem de um envio meu, pela resposta: na lista (como a última da conversa), na conversa aberta e fora dos
    // pendentes. A de uma conversa que saiu da lista não vale.
    private fun chegouOEnvio(m: Mensagem) {
        if (ui.value.conversas.none { it.id == m.conversa }) return
        aplicarNaLista(DaLista.DoEvento(Evento.NovaMensagem(m)))
        abertura?.takeIf { it.id == m.conversa }?.chegou(m, pelosEventos = false)
        chegaram(listOf(m))
        mostrar()
    }

    // As mensagens que chegaram (pela resposta, pelo evento ou numa página): os meus pendentes que viraram uma delas
    // saem. Quem chama mostra a ui nova.
    private fun chegaram(mensagens: List<Mensagem>) {
        val eu = ui.value.eu ?: return
        val minhas = mensagens.mapNotNullTo(HashSet()) { m -> m.idLocal.takeIf { m.autor?.id == eu } }
        if (minhas.isEmpty()) return
        pendentes.removeAll { it.idLocal in minhas }
        soltarOsEnvios(minhas)
    }

    // Os envios [ids] acabaram (a mensagem chegou, ou a conversa saiu da lista): o que ainda chegar das tentativas
    // deles não vale, e os arquivos preparados deles saem. Eles saem dos lotes antes de a vez passar (o próximo de um
    // lote nunca é um que está saindo): a fila dos anexos anda se um deles era o da vez, e o lote, se era a vez dele.
    private fun soltarOsEnvios(ids: Set<String>) {
        tentativasDosEnvios.keys.removeAll(ids)
        for (id in ids) preparados.remove(id)?.descartar()
        filaDosAnexos.removeAll(ids)
        val andam = mutableListOf<Lote>()
        for (id in ids) {
            val lote = lotes.remove(id) ?: continue
            lote.itens.remove(id)
            lote.esperando.remove(id)
            if (lote.daVez != id) continue
            lote.daVez = null
            andam += lote
        }
        anexoDaVez?.let { if (it in ids) acabouOAnexo(it) }
        for (lote in andam) andarOLote(lote)
    }

    private fun naoEnviada(idLocal: String) = trocarOPendente(idLocal) { it.copy(estado = EstadoDoEnvio.NAO_ENVIADA) }

    private fun naoFoi(idLocal: String): Boolean =
        pendentes.any { it.idLocal == idLocal && it.estado == EstadoDoEnvio.NAO_ENVIADA }

    private fun trocarOPendente(idLocal: String, muda: (Pendente) -> Pendente) {
        val i = pendentes.indexOfFirst { it.idLocal == idLocal }
        if (i < 0) return
        pendentes[i] = muda(pendentes[i])
        mostrar()
    }

    // A conversa saiu da lista: os pendentes dela saem, e o que ainda chegar dos envios dela não vale.
    private fun soltarOsPendentes(conversa: Long) {
        val sairam = pendentes.filter { it.conversa == conversa }.mapTo(HashSet()) { it.idLocal }
        if (sairam.isEmpty()) return
        pendentes.removeAll { it.idLocal in sairam }
        soltarOsEnvios(sairam)
    }

    // Uma ação de uma tela: o [pedido] na rede como a pessoa da vez, e o [deu] na thread do estado com o que veio. Sem
    // a pessoa no chat, ou com a resposta de outra pessoa, Falha(null). O 401 "chave" é o celular fora do chat, e o 404
    // de uma [conversa] relê a lista (ela não é mais da pessoa); o resto segue o [textoDaFalha].
    private suspend fun <T, R> acao(
        conversa: Long? = null,
        pedido: (chave: String, eu: Long) -> Resposta<T>,
        deu: (T) -> R,
    ): Resultado<R> = suspendCancellableCoroutine { continuacao ->
        naThread {
            comoAPessoa(pedido, outra = { continuacao.resume(Resultado.Falha(null)) }) { r, chave ->
                val resultado = when {
                    r is Resposta.Ok -> Resultado.Ok(deu(r.valor))
                    ehChave(r) -> {
                        fora(chave)
                        Resultado.Falha(null)
                    }
                    else -> {
                        if (conversa != null && r is Resposta.Recusa && r.status == 404) reler()
                        Resultado.Falha(textoDaFalha(r))
                    }
                }
                continuacao.resume(resultado)
            }
        }
    }

    // A conversa que uma tela criou (ou a dupla que já existia) entra na lista, se ainda não está nela: a tela da
    // conversa abre uma conversa da lista.
    private fun naLista(c: Conversa): Conversa {
        aplicarNaLista(DaLista.Criada(c))
        return c
    }

    // O download do arquivo [a], ou da miniatura dele ([miniatura]), para a pasta da pessoa da vez.
    private suspend fun baixar(a: Arquivo, miniatura: Boolean): Resultado<File> =
        suspendCancellableCoroutine { continuacao ->
            naThread { baixarAgora(a, miniatura) { continuacao.resume(it) } }
        }

    // O download, como a pessoa da vez ([comoAPessoa]), na thread do estado: o [pronto] recebe o resultado, e também
    // quem pedir o mesmo enquanto ele vai. Um id que não é o do protocolo não vira caminho nem pedido. O que a resposta
    // de outra pessoa deixou na pasta sai. O 401 "chave" é o celular fora do chat; o 410, o arquivo expirado.
    private fun baixarAgora(a: Arquivo, miniatura: Boolean, pronto: (Resultado<File>) -> Unit) {
        val download = Download(vezDaPessoa, a.id, miniatura)
        val esperando = downloads[download]
        if (esperando != null) {
            esperando += pronto
            return
        }
        if (!ehIdDeArquivo(a.id)) return pronto(Resultado.Falha(null))
        downloads[download] = mutableListOf(pronto)
        fun acabou(r: Resultado<File>) {
            downloads.remove(download)?.forEach { it(r) }
        }
        // O destino, que o pedido acha com a pessoa dele, na rede (a resposta volta depois, na thread do estado).
        var destino: File? = null
        comoAPessoa(
            { chave, eu ->
                val f = if (miniatura) pasta.miniatura(eu, a.id) else pasta.arquivo(eu, a)
                destino = f
                baixarPara(f, chave, a.id, miniatura)
            },
            outra = {
                destino?.let { apagarOBaixado(it, miniatura) }
                acabou(Resultado.Falha(null))
            },
            // A rede só dos downloads: um arquivo grande numa rede lenta não segura o resto.
            naRede = redeDosDownloads,
        ) { r, chave ->
            val resultado = when {
                r is Resposta.Ok -> Resultado.Ok(checkNotNull(destino))
                ehChave(r) -> {
                    fora(chave)
                    Resultado.Falha(null)
                }
                r is Resposta.Recusa && r.status == 410 -> {
                    abertura?.expirou(a.id)
                    mostrar()
                    Resultado.Falha(ARQUIVO_EXPIRADO)
                }
                else -> Resultado.Falha(textoDaFalha(r))
            }
            acabou(resultado)
        }
    }

    // Na rede: o download para o [destino], se ele ainda não está lá. A pasta de um arquivo que não veio não fica.
    private fun baixarPara(destino: File, chave: String, arquivo: String, miniatura: Boolean): Resposta<Unit> {
        if (destino.isFile) return Resposta.Ok(Unit)
        destino.parentFile?.mkdirs()
        val r = if (miniatura) {
            api.baixarMiniatura(chave, arquivo, destino)
        } else {
            api.baixarArquivo(chave, arquivo, destino)
        }
        if (r !is Resposta.Ok && !miniatura) destino.parentFile?.delete()
        return r
    }

    // O que o download de outra pessoa deixou sai da pasta: o arquivo, e a pasta só dele.
    private fun apagarOBaixado(destino: File, miniatura: Boolean) {
        destino.delete()
        if (!miniatura) destino.parentFile?.delete()
    }

    // Um pedido como a pessoa da vez (a chave e o id dela), na rede (a [rede], ou a dos downloads), com o 409 "pessoa"
    // tratado ([comAPessoa]). A resposta volta à thread do estado e vai para o [depois] só se a pessoa ainda é a
    // mesma; sem a pessoa no chat, ou com outra, vai para o [outra]. Um pedido que ainda não saiu quando a pessoa troca
    // não sai mais: ele iria como a pessoa nova.
    private fun <T> comoAPessoa(
        pedido: (chave: String, eu: Long) -> Resposta<T>,
        outra: () -> Unit = {},
        naRede: Executor = rede,
        depois: (r: Resposta<T>, chave: String) -> Unit,
    ) {
        val chave = chaveDaPessoa
        val eu = ui.value.eu
        if (chave == null || eu == null) return outra()
        val dela = vezDaPessoa
        naRede.execute {
            val r = if (vezDaPessoa != dela) {
                null
            } else {
                try {
                    comAPessoa(eu) { pedido(chave, eu) }
                } catch (_: Exception) {
                    Resposta.SemRede
                }
            }
            naThread { if (r != null && vezDaPessoa == dela) depois(r, chave) else outra() }
        }
    }

    // Na rede: o [pedido] e, com o 409 "pessoa" (o servidor esqueceu quem está neste aparelho), a entrada de novo e o
    // pedido mais uma vez, se o aparelho continua com a pessoa [eu]. A chave recusada na entrada vale como o 401
    // "chave".
    private fun <T> comAPessoa(eu: Long, pedido: () -> Resposta<T>): Resposta<T> {
        val r = pedido()
        if (r !is Resposta.Recusa || r.status != 409 || r.erro != "pessoa") return r
        return when (linker.entrarDeNovo()) {
            Entrada.Entrou, Entrada.JaEstava -> if (store.load()?.pessoa == eu) pedido() else r
            Entrada.Tirado -> Resposta.Recusa(401, "chave")
            Entrada.SemLigacao, Entrada.SemRede -> r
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

    // Um Enviar (o R38 do PC): os idLocal dos itens que ainda não chegaram, na ordem (os anexos, e o texto por último);
    // os que esperam a vez; e o da vez (o pedido dele está indo, ou ele espera a fila dos anexos; null: nenhum).
    private class Lote(val itens: MutableList<String>) {
        val esperando: MutableSet<String> = itens.toMutableSet()
        var daVez: String? = null
    }

    // Um download em curso: o arquivo, ou a miniatura dele, de uma pessoa (a [vezDaPessoa] em que ele começou).
    private data class Download(val pessoa: Int, val arquivo: String, val miniatura: Boolean)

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
