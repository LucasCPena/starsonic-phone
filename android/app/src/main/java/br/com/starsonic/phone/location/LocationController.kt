package br.com.starsonic.phone.location

import br.com.starsonic.phone.chat.ChatApi
import br.com.starsonic.phone.chat.ChatLinker
import br.com.starsonic.phone.chat.ChatStore
import br.com.starsonic.phone.chat.Entrada
import br.com.starsonic.phone.chat.Envio
import br.com.starsonic.phone.chat.EstadoDoChat
import br.com.starsonic.phone.chat.Expediente
import br.com.starsonic.phone.chat.Resposta
import br.com.starsonic.phone.core.Clock
import br.com.starsonic.phone.core.Scheduled
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * O que a tela e o serviço mostram da localização. [empresa] é a do chat ligado (null: o celular não está ligado ao
 * chat). [expediente], [ligada], [manda] e [pausada] vêm da última consulta e das recusas do servidor. Os três últimos
 * dizem o que falta no celular: a permissão da localização precisa, a do tempo todo e a localização do próprio celular.
 */
data class LocationUi(
    val empresa: String? = null,
    val expediente: Expediente? = null,
    val ligada: Boolean = false,
    val manda: Boolean = false,
    val pausada: Boolean = false,
    val localizando: Boolean = false,             // o GPS está nas posições agora
    val faltaPrecisa: Boolean = false,
    val faltaTempoTodo: Boolean = false,
    val desligadaNoCelular: Boolean = false,
)

/**
 * O celular manda a posição: a empresa ligou a localização, ele está ligado ao chat e a pessoa tem a marca. É o que as
 * telas leem para a explicação, a seção "Para a localização" das Permissões e os avisos da faixa.
 */
internal fun mandaAPosicao(ui: LocationUi): Boolean = ui.empresa != null && ui.ligada && ui.manda

/**
 * A localização do motorista (spec 4.2): consulta o servidor do chat, liga e desliga o GPS e manda a posição.
 *
 * - **As consultas** (`GET /localizacao`) vêm no [start], no [consultarAgora] e depois na [proximaConsulta]: a de cada
 *   hora e a de logo depois do muda. Uma consulta sem resposta volta a cada [Envios.PERIODO] até uma responder, e o
 *   último estado respondido vale até o muda. No muda, o controlador para antes de consultar: só a resposta seguinte
 *   diz como o expediente ficou. Com o celular dormindo, o aviso do muda atrasa (o relógio só conta o tempo
 *   acordado): a volta do ciclo e a posição que chega conferem a hora da parede, e param também. Um muda que o
 *   relógio do celular já passou na resposta (o do servidor está atrás) traz a consulta de volta em um período, e não
 *   em uma hora. O mesmo vale para as paradas que desmentem o que o celular sabia (E37): a da hora da parede que passou
 *   do muda, e o 409 "foraDoExpediente" que chega antes do muda.
 * - **Localiza só com tudo junto** ([localiza]): o celular ligado ao chat, a localização da empresa ligada, o
 *   expediente agora, a marca e nenhuma pausa. Então, a cada [Envios.PERIODO], pede a posição, e ela vai quando
 *   [deveMandar] deixa. Sem a permissão da localização precisa, a do tempo todo ou a localização do celular, o GPS
 *   fica de fora, e vai o semLocalizacao, no máximo a cada 2 min. Os 2 min contam das voltas do ciclo, e não da hora
 *   em que o GPS ou o Keystore responderam.
 * - **Antes de cada consulta e de cada envio, entra no chat** como a conta de agora ([ChatLinker.entrarSePreciso]).
 *   Com outra pessoa no celular, consulta antes e só manda se ela localiza. Sem ligação ou sem conta, para tudo, e
 *   a ui perde a empresa. Com a conta de outro ramal, a consulta esquece o estado e as marcas da pessoa de antes já
 *   antes de entrar; a que não consegue entrar como a conta de agora também (o GPS fica de fora até a entrada dar
 *   certo); no envio, a posição espera a volta seguinte. A empresa da ligação gravada vai à ui antes de entrar: uma
 *   entrada lenta não mostra o celular como desligado.
 * - **Sem fila:** de uma posição que não foi, fica só a mais nova, para a volta seguinte. Ela vai com a idade da hora
 *   do envio (a que ela tinha ao chegar ao app mais o tempo que esperou), e a que passaria de
 *   [Envios.POSICAO_MAIS_VELHA] sai sem ir. Uma posição com um número que não é finito, ou tirada antes de o ciclo
 *   começar, vale como nenhuma.
 * - **Toda parada** (a recusa do servidor, a pausa, o fim do expediente, o celular tirado do chat, o [stop]) cancela
 *   o pedido ao GPS que ainda não respondeu (o GPS desliga na hora), joga fora a posição que não foi, e depois dela só
 *   vão as posições tiradas de novo (E3): o Android pode responder com uma que ele já tinha, de antes do expediente ou
 *   da pausa.
 * - **As respostas ao envio** seguem [reacaoA]: o 409 para até a consulta seguinte; o "pessoa" entra de novo
 *   ([ChatLinker.entrarDeNovo]), e o envio vai na volta seguinte; o 401 "chave" esquece a ligação.
 * - **O [stop]** (o serviço parou: o Sair, por exemplo) deixa na ui só o que falta no celular: a empresa, o expediente
 *   e as marcas da pessoa de antes saem.
 * - **O diagnóstico** ([note]) recebe só se a localização está ligada, por que parou (cada motivo quando muda) e a hora
 *   da primeira posição mandada depois de ligar e, depois, de uma a cada 10 min no máximo. Nunca a posição, o endereço,
 *   a chave ou o texto do servidor.
 *
 * Threads: tudo roda na thread do [clock], uma coisa por vez, e a resposta da posição pula para ela (a hora em que ela
 * chegou é a da resposta). A rede, o disco e o Keystore só ali: [start], [stop] e [consultarAgora] voltam na hora, e
 * servem na thread principal.
 */
class LocationController(
    private val api: ChatApi,
    private val linker: ChatLinker,
    private val store: ChatStore,
    private val source: PositionSource,
    private val access: LocationAccess,
    private val clock: Clock,
    private val note: (String) -> Unit,
) {
    private val mutableUi = MutableStateFlow(LocationUi())

    /** O estado de agora, para a tela e para o serviço. Qualquer thread lê. */
    val ui: StateFlow<LocationUi> = mutableUi

    // Daqui para baixo, só na thread do relógio.
    private var rodando = false
    private var ligado = false
    private var estado: EstadoDoChat? = null
    private var consulta: Scheduled? = null

    // A parada do muda: o aviso marcado, e a hora da parede em que ela vence. O aviso só conta o tempo em que o celular
    // está acordado, e por isso a volta do ciclo e a posição que chega também conferem a hora.
    private var mudanca: Scheduled? = null
    private var mudaEm: Long? = null

    // O ciclo das posições, marcado enquanto localiza. Em [gps], se a volta pede a posição (true) ou manda o
    // semLocalizacao (false). Em [comecoDoCiclo], a hora (da parede) em que ele começou ou recomeçou: uma posição
    // tirada antes dela não vai.
    private var ciclo: Scheduled? = null
    private var gps: Boolean? = null
    private var comecoDoCiclo = 0L

    // O pedido de posição que vale. Ele muda a cada pedido e a cada parada, e a resposta de um pedido que não vale sai.
    // Em [aCaminho], o pedido ao GPS que ainda não respondeu (null: nenhum): toda parada o cancela, e o GPS desliga na
    // hora, sem esperar o tempo dele.
    private var pedido = 0
    private var aCaminho: PositionRequest? = null
    private var guardada: Guardada? = null
    private var ultimo: Mandado? = null
    private var ultimoSemLocalizacao: Long? = null

    // A última situação anotada no diagnóstico (ligada, ou parada e por quê), e a hora da última posição mandada
    // anotada (null: nenhuma desde que o GPS ligou).
    private var situacao: String? = null
    private var anotadaEm: Long? = null

    /** Começa: consulta o servidor agora e segue as consultas e as posições. O serviço do ramal chama ao começar. */
    fun start() {
        naThread {
            if (!rodando) {
                rodando = true
                consultar()
            }
        }
    }

    /**
     * Para tudo: as consultas, o GPS e a posição que não foi mandada, que não vai mais. Na ui, só o que falta no
     * celular fica (a pessoa que entrar depois do Sair não herda as marcas da de antes). O serviço do ramal chama ao
     * acabar.
     */
    fun stop() {
        naThread {
            if (rodando) {
                rodando = false
                pararTudo()
                ligado = false
                limparUi()
                anotarSituacao("localização: parada (serviço parado)")
            }
        }
    }

    /** Consulta o servidor agora: ao abrir o app, e depois de ligar ao chat. Só entre o [start] e o [stop]. */
    fun consultarAgora() {
        naThread { if (rodando) consultar() }
    }

    // A consulta: entra como a conta de agora e pergunta ao servidor o estado deste celular.
    private fun consultar() {
        consulta?.cancel()
        consulta = null
        // A conta de outro ramal (o Editar): o estado e as marcas são da pessoa de antes, e saem já, antes da entrada
        // no chat como a nova, que pode demorar. Nenhuma tela mostra a localização da de antes como se fosse da nova
        // (spec 5.2, ponto 5), e, se o chat da empresa entrar antes (a entrada daqui volta JaEstava), nada segue as
        // marcas dela.
        if (!linker.entrouComoORamalDaConta()) outraPessoa()
        lerAcesso()
        // A empresa da ligação gravada vai à ui antes da entrada, que pode demorar: o celular ligado não aparece
        // desligado (e o Chat da empresa não pede o código de novo, o que deixaria outro aparelho no chat).
        store.load()?.let { gravada -> mostrar { it.copy(empresa = gravada.empresa) } }
        val entrada = linker.entrarSePreciso()
        when (entrada) {
            Entrada.SemLigacao -> return foraDoChat(tirado = false)
            Entrada.Tirado -> return foraDoChat(tirado = true)
            // O SemRede quer dizer que o celular não entrou como a conta de agora (sem mudança, a entrada nem usa a
            // rede): como no Entrou, o estado e as marcas eram os da pessoa de antes.
            Entrada.Entrou, Entrada.SemRede -> outraPessoa()
            Entrada.JaEstava -> {}
        }
        val ligacao = store.load() ?: return foraDoChat(tirado = false)
        ligado = true
        mostrar { it.copy(empresa = ligacao.empresa) }
        // Sem entrar como a conta de agora, a resposta seria a da pessoa de antes: o GPS fica de fora até a entrada
        // dar certo, numa das consultas seguintes.
        if (entrada == Entrada.SemRede) return semResposta()
        when (val resposta = api.localizacao(ligacao.chave)) {
            is Resposta.Ok -> respondeu(resposta.valor)
            is Resposta.Recusa -> if (reacaoA(resposta) == Reacao.Tirado) tirado(ligacao.chave) else semResposta()
            Resposta.SemRede -> semResposta()
        }
    }

    // A resposta da consulta: o estado vale até o muda, e marca a parada do muda e a consulta seguinte.
    private fun respondeu(novo: EstadoDoChat) {
        estado = novo
        val agora = clock.nowMillis()
        mudanca?.cancel()
        mudanca = null
        mudaEm = null
        val muda = novo.muda
        if (muda != null && muda > agora) {
            mudaEm = muda
            mudanca = clock.schedule(muda - agora) { passouOMuda() }
        }
        // Um muda que o relógio do celular já passou: a mudança está para chegar ao servidor, e a consulta volta logo.
        val proxima = if (muda != null && muda <= agora) agora + Envios.PERIODO else proximaConsulta(agora, muda)
        consulta = clock.schedule(proxima - agora) { consultar() }
        reavaliar()
    }

    // Uma consulta sem resposta: de novo daqui a um período. O último estado respondido vale até o muda.
    private fun semResposta() {
        consultarDaquiAUmPeriodo()
        reavaliar()
    }

    // A próxima consulta, daqui a um período, no lugar da que estava marcada.
    private fun consultarDaquiAUmPeriodo() {
        consulta?.cancel()
        consulta = clock.schedule(Envios.PERIODO) { consultar() }
    }

    // O muda: o expediente mudou, e só a resposta seguinte diz como ele ficou. Até lá, o celular não localiza.
    private fun passouOMuda() {
        mudanca?.cancel()
        mudanca = null
        mudaEm = null
        estado = estado?.copy(dentro = false, muda = null)
        reavaliar()
    }

    // O muda que o aviso ainda não trouxe (com o celular dormindo, ele atrasa, e a hora da parede, não): se a [agora]
    // já passou dele, para na hora. A consulta marcada para logo depois do muda atrasou junto com o aviso: ela vem
    // daqui a um período, e não quando o relógio do celular, que só conta o tempo acordado, chegar a ela. True se
    // parou.
    private fun mudaQuePassou(agora: Long): Boolean {
        val em = mudaEm ?: return false
        if (agora < em) return false
        passouOMuda()
        consultarDaquiAUmPeriodo()
        return true
    }

    // Põe o estado na ui, e liga ou desliga o ciclo das posições conforme ele.
    private fun reavaliar() {
        val e = estado
        if (e != null) {
            mostrar { it.copy(expediente = e.expediente, ligada = e.ligada, manda = e.manda, pausada = e.pausada) }
        }
        if (localiza(e, ligado)) {
            if (ciclo == null) volta()
            return
        }
        pararCiclo()
        motivoDaParada(e)?.let { anotarSituacao("localização: parada ($it)") }
    }

    // Uma volta do ciclo, a cada período: pede a posição. Sem a permissão ou a localização do celular, manda o
    // semLocalizacao no lugar dela, no máximo a cada 2 min (como a posição de quem está parado). A hora da volta é lida
    // antes de marcar a seguinte: duas voltas ficam sempre a um período ou mais uma da outra, e os 2 min contam delas,
    // e não da hora em que o GPS ou o Keystore responderam.
    private fun volta() {
        val agora = clock.nowMillis()
        if (mudaQuePassou(agora)) return
        // O ciclo começa (ou recomeça, depois de uma parada) nesta volta: só as posições tiradas daqui em diante vão.
        if (ciclo == null) comecoDoCiclo = agora
        ciclo = clock.schedule(Envios.PERIODO) { volta() }
        val falta = lerAcesso()
        if (falta != null) {
            if (gps != false) {
                // O GPS sai, e a posição a caminho e a guardada saem com ele. Na volta dele, a primeira vai logo.
                gps = false
                desligarOGps()
                mostrar { it.copy(localizando = false) }
            }
            anotarSituacao("localização: parada ($falta)")
            val antes = ultimoSemLocalizacao
            if (antes == null || agora < antes || agora - antes >= Envios.IDADE_DO_ULTIMO) mandar(null, agora)
            return
        }
        if (gps != true) {
            gps = true
            ultimoSemLocalizacao = null
            anotadaEm = null
            mostrar { it.copy(localizando = true) }
            anotarSituacao("localização: ligada no expediente")
        }
        val esse = ++pedido
        aCaminho?.cancel()   // o de antes, se ainda não respondeu: a resposta dele não vale mais
        // A hora da chegada é a da resposta, na thread dela: a do relógio pode estar presa num pedido ao chat.
        aCaminho = source.current { fix ->
            val chegada = clock.nowMillis()
            clock.schedule(0) { chegou(esse, fix, agora, chegada) }
        }
    }

    // A posição pedida na volta da [horaDaVolta] chegou ao app na [chegada] e, agora, à thread do relógio. Só a
    // resposta do último pedido vale: toda parada muda o [pedido].
    private fun chegou(esse: Int, fix: Fix?, horaDaVolta: Long, chegada: Long) {
        if (esse != pedido) return
        pedido++
        aCaminho = null
        // O muda pode ter passado enquanto o GPS respondia, ou com o celular dormindo: aí a posição não vai.
        if (mudaQuePassou(clock.nowMillis())) return
        // Uma posição com um número que não é finito, mais velha que o limite ou tirada antes de o ciclo começar (o
        // Android pode dar a que ele já tinha, de antes do expediente ou da pausa) vale como nenhuma.
        val nova = fix?.takeIf { valida(it) && tiradaNoCiclo(it, chegada) }?.let {
            Guardada(it.lat, it.lon, it.precisao, it.idadeMs.coerceAtLeast(0), chegou = chegada)
        }
        val posicao = nova ?: guardada ?: return
        guardada = null
        mandar(posicao, horaDaVolta)
    }

    // A posição que chegou na [chegada] foi tirada (a chegada menos a idade) depois de o ciclo começar. A hora é a da
    // parede, que pode voltar (o celular acertou o relógio): com a chegada antes do começo, o tempo desde ele é
    // desconhecido, e a posição vale (como no [deveMandar]). Senão, um relógio que voltou horas pararia as posições.
    private fun tiradaNoCiclo(fix: Fix, chegada: Long): Boolean =
        chegada < comecoDoCiclo || chegada - fix.idadeMs.coerceAtLeast(0) >= comecoDoCiclo

    // Manda a posição (com null, o semLocalizacao), depois de entrar no chat como a conta de agora. Os 2 min contam da
    // [horaDaVolta]; a idade da posição, da hora do envio.
    private fun mandar(posicao: Guardada?, horaDaVolta: Long) {
        when (linker.entrarSePreciso()) {
            Entrada.JaEstava -> {}
            // Não deu para entrar: como sem rede, a posição espera a volta seguinte.
            Entrada.SemRede -> return guardar(posicao)
            Entrada.SemLigacao -> return foraDoChat(tirado = false)
            Entrada.Tirado -> return foraDoChat(tirado = true)
            Entrada.Entrou -> {
                // Outra pessoa no celular: só manda se a consulta diz que ela localiza.
                outraPessoa()
                consultar()
                if (ciclo == null) return
            }
        }
        val ligacao = store.load() ?: return foraDoChat(tirado = false)
        val envio = if (posicao == null) {
            ultimoSemLocalizacao = horaDaVolta
            Envio.SemLocalizacao
        } else {
            if (!deveMandar(ultimo, posicao.lat, posicao.lon, horaDaVolta)) return
            val idade = posicao.idadeEm(clock.nowMillis())
            if (idade > Envios.POSICAO_MAIS_VELHA) return   // velha demais para o servidor: sai sem ir
            Envio.Posicao(posicao.lat, posicao.lon, posicao.precisao, idade)
        }
        reagir(api.mandar(ligacao.chave, envio), ligacao.chave, posicao, horaDaVolta)
    }

    // O que fazer com a resposta do servidor ao envio feito na volta da [horaDaVolta].
    private fun reagir(resposta: Resposta<Unit>, chave: String, posicao: Guardada?, horaDaVolta: Long) {
        when (reacaoA(resposta)) {
            Reacao.Segue -> if (posicao != null) {
                ultimo = Mandado(horaDaVolta, posicao.lat, posicao.lon)
                anotarPosicaoMandada()
            }
            Reacao.Espera -> guardar(posicao)
            Reacao.Descarta -> {}
            Reacao.Reentra -> {
                // O servidor não sabe quem está neste celular: entra de novo agora, e o envio vai na volta seguinte.
                guardar(posicao)
                if (posicao == null) ultimoSemLocalizacao = null
                ultimo = null
                when (linker.entrarDeNovo()) {
                    Entrada.SemLigacao -> foraDoChat(tirado = false)
                    Entrada.Tirado -> foraDoChat(tirado = true)
                    Entrada.JaEstava, Entrada.Entrou, Entrada.SemRede -> {}
                }
            }
            Reacao.Tirado -> tirado(chave)
            Reacao.Para -> {
                // O fim do expediente antes do muda que a consulta deu desmente o que o celular sabia (uma posição de
                // antes do começo, os relógios que discordam): parado, ele consulta daqui a um período, e não numa
                // hora.
                val desmente = resposta is Resposta.Recusa && resposta.erro == "foraDoExpediente" &&
                    mudaEm.let { it != null && clock.nowMillis() < it }
                val e = estado
                if (e != null && resposta is Resposta.Recusa) estado = estadoDepoisDe(e, resposta)
                reavaliar()
                if (desmente) consultarDaquiAUmPeriodo()
            }
        }
    }

    // O servidor não reconhece a chave (401 "chave"): o celular foi tirado do chat. A ligação gravada é esquecida se
    // ainda é a dessa chave: uma ligação nova, feita nesse meio-tempo, fica.
    private fun tirado(chave: String) {
        if (store.load()?.chave == chave) store.clear()
        foraDoChat(tirado = true)
    }

    // O celular não está ligado ao chat (ou está sem conta), ou acaba de ser tirado dele: para tudo, e a ui perde a
    // empresa. O consultarAgora de depois de ligar de novo recomeça.
    private fun foraDoChat(tirado: Boolean) {
        pararTudo()
        ligado = false
        limparUi()
        anotarSituacao("localização: parada (${if (tirado) "celular tirado do chat" else "fora do chat"})")
    }

    // A ui sem a empresa, o expediente e as marcas: só o que falta no celular (as permissões e a localização dele)
    // fica.
    private fun limparUi() {
        mostrar {
            LocationUi(
                faltaPrecisa = it.faltaPrecisa,
                faltaTempoTodo = it.faltaTempoTodo,
                desligadaNoCelular = it.desligadaNoCelular,
            )
        }
    }

    // A conta do celular mudou: o estado e as marcas eram os da pessoa de antes, e o servidor apagou o que ela mandou.
    private fun outraPessoa() {
        estado = null
        ultimo = null
        mostrar { it.copy(manda = false, pausada = false) }
    }

    // Para o ciclo e as consultas, e esquece o estado.
    private fun pararTudo() {
        pararCiclo()
        consulta?.cancel()
        consulta = null
        mudanca?.cancel()
        mudanca = null
        mudaEm = null
        estado = null
    }

    // Desliga o GPS da localização. A posição a caminho e a guardada saem, e o ciclo seguinte começa do zero: só as
    // posições tiradas depois vão, e a primeira vai sempre.
    private fun pararCiclo() {
        ciclo?.cancel()
        ciclo = null
        gps = null
        desligarOGps()
        ultimoSemLocalizacao = null
        mostrar { it.copy(localizando = false) }
    }

    // O GPS sai: o pedido a caminho é cancelado (a resposta dele, se ainda vier, não vale), e a posição guardada e o
    // último mandado saem.
    private fun desligarOGps() {
        pedido++
        aCaminho?.cancel()
        aCaminho = null
        guardada = null
        ultimo = null
    }

    // Por que não localiza, para o diagnóstico. Sem estado, ainda não se sabe.
    private fun motivoDaParada(e: EstadoDoChat?): String? = when {
        e == null -> null
        !e.ligada -> "desligada na empresa"
        !e.manda -> "sem a marca"
        e.pausada -> "pausada"
        !e.dentro -> "fora do expediente"
        else -> null
    }

    // A situação vai ao diagnóstico quando muda.
    private fun anotarSituacao(linha: String) {
        if (linha == situacao) return
        situacao = linha
        note(linha)
    }

    // A hora da posição mandada vai ao diagnóstico na primeira depois de o GPS ligar e, depois, no máximo a cada
    // [ANOTAR_A_CADA] (E34): o ritmo das linhas diria quando o celular andava. O relógio que voltou também anota.
    private fun anotarPosicaoMandada() {
        val agora = clock.nowMillis()
        val antes = anotadaEm
        if (antes != null && agora >= antes && agora - antes < ANOTAR_A_CADA) return
        anotadaEm = agora
        note("localização: posição mandada às ${hora(agora)}")
    }

    // As permissões e a localização do celular, na ui. Devolve o que falta, para o diagnóstico (null: nada falta): a
    // permissão (a precisa ou a do tempo todo) antes da localização do celular, na ordem da faixa de avisos.
    private fun lerAcesso(): String? {
        val precisa = access.precisa()
        val tempoTodo = access.tempoTodo()
        val ligada = access.ligadaNoCelular()
        mostrar { it.copy(faltaPrecisa = !precisa, faltaTempoTodo = !tempoTodo, desligadaNoCelular = !ligada) }
        return when {
            !precisa || !tempoTodo -> "sem permissão"
            !ligada -> "localização desligada no celular"
            else -> null
        }
    }

    private fun valida(fix: Fix): Boolean =
        fix.lat.isFinite() && fix.lon.isFinite() && fix.precisao.isFinite() && fix.idadeMs <= Envios.POSICAO_MAIS_VELHA

    private fun guardar(posicao: Guardada?) {
        if (posicao != null) guardada = posicao
    }

    // A hora do celular, como 14:05:09.
    private fun hora(millis: Long): String = HORA.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

    private fun mostrar(muda: (LocationUi) -> LocationUi) {
        mutableUi.value = muda(mutableUi.value)
    }

    private fun naThread(acao: () -> Unit) {
        clock.schedule(0, acao)
    }

    /** Uma posição à espera do envio: a idade que ela tinha ao chegar, e o instante do [clock] em que chegou. */
    private class Guardada(
        val lat: Double,
        val lon: Double,
        val precisao: Double,
        val idadeMs: Long,
        val chegou: Long,
    ) {
        /** A idade na hora de mandar: a de quando chegou mais o tempo desde então, nunca negativo. */
        fun idadeEm(agora: Long): Long = idadeMs + (agora - chegou).coerceAtLeast(0)
    }

    private companion object {
        val HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

        /** A posição mandada vai ao diagnóstico no máximo a cada 10 min (a primeira depois de o GPS ligar, sempre). */
        const val ANOTAR_A_CADA = 600_000L
    }
}
