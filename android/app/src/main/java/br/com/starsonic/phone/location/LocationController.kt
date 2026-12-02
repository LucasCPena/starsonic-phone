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
 * A localização do motorista (spec 4.2): consulta o servidor do chat, liga e desliga o GPS e manda a posição.
 *
 * - **As consultas** (`GET /localizacao`) vêm no [start], no [consultarAgora] e depois na [proximaConsulta]: a de cada
 *   hora e a de logo depois do muda. Uma consulta sem resposta volta a cada [Envios.PERIODO] até uma responder, e o
 *   último estado respondido vale até o muda. No muda, o controlador para antes de consultar: só a resposta seguinte
 *   diz como o expediente ficou. Com o celular dormindo, o aviso do muda atrasa (o relógio só conta o tempo
 *   acordado): a volta do ciclo e a posição que chega conferem a hora da parede, e param também. Um muda que o
 *   relógio do celular já passou na resposta (o do servidor está atrás) traz a consulta de volta em um período, e não
 *   em uma hora.
 * - **Localiza só com tudo junto** ([localiza]): o celular ligado ao chat, a localização da empresa ligada, o
 *   expediente agora, a marca e nenhuma pausa. Então, a cada [Envios.PERIODO], pede a posição, e ela vai quando
 *   [deveMandar] deixa. Sem a permissão da localização precisa, a do tempo todo ou a localização do celular, o GPS
 *   fica de fora, e vai o semLocalizacao, no máximo a cada 2 min. Os 2 min contam das voltas do ciclo, e não da hora
 *   em que o GPS ou o Keystore responderam.
 * - **Antes de cada consulta e de cada envio, entra no chat** como a conta de agora ([ChatLinker.entrarSePreciso]).
 *   Com outra pessoa no celular, consulta antes e só manda se ela localiza. Sem ligação ou sem conta, para tudo, e
 *   a ui perde a empresa. Sem conseguir entrar, a posição espera a volta seguinte.
 * - **Sem fila:** de uma posição que não foi, fica só a mais nova, para a volta seguinte. Ela vai com a idade da hora
 *   do envio (a que ela tinha ao chegar mais o tempo que esperou), e a que passaria de [Envios.POSICAO_MAIS_VELHA]
 *   sai sem ir. Uma posição com um número que não é finito vale como nenhuma.
 * - **Toda parada** (a recusa do servidor, a pausa, o fim do expediente, o celular tirado do chat, o [stop]) joga
 *   fora a posição que não foi, e depois dela só vão as posições tiradas de novo.
 * - **As respostas ao envio** seguem [reacaoA]: o 409 para até a consulta seguinte; o "pessoa" entra de novo
 *   ([ChatLinker.entrarDeNovo]), e o envio vai na volta seguinte; o 401 "chave" esquece a ligação.
 * - **O diagnóstico** ([note]) recebe só se a localização está ligada, por que parou e a hora de cada posição
 *   mandada. Nunca a posição, o endereço, a chave ou o texto do servidor.
 *
 * Threads: tudo roda na thread do [clock], uma coisa por vez, e a resposta da posição pula para ela. A rede, o disco e
 * o Keystore só ali: [start], [stop] e [consultarAgora] voltam na hora, e servem na thread principal.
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
    // semLocalizacao (false).
    private var ciclo: Scheduled? = null
    private var gps: Boolean? = null

    // O pedido de posição que vale. Ele muda a cada pedido e a cada parada, e a resposta de um pedido que não vale sai.
    private var pedido = 0
    private var guardada: Guardada? = null
    private var ultimo: Mandado? = null
    private var ultimoSemLocalizacao: Long? = null

    // A última situação anotada no diagnóstico (ligada, ou parada e por quê).
    private var situacao: String? = null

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
     * Para tudo: as consultas, o GPS e a posição que não foi mandada, que não vai mais. O serviço do ramal chama ao
     * acabar.
     */
    fun stop() {
        naThread {
            if (rodando) {
                rodando = false
                pararTudo()
                situacao = null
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
        lerAcesso()
        val entrada = linker.entrarSePreciso()
        when (entrada) {
            Entrada.SemLigacao -> return foraDoChat(tirado = false)
            Entrada.Tirado -> return foraDoChat(tirado = true)
            Entrada.Entrou -> outraPessoa()
            Entrada.JaEstava, Entrada.SemRede -> {}
        }
        val ligacao = store.load() ?: return foraDoChat(tirado = false)
        ligado = true
        mostrar { it.copy(empresa = ligacao.empresa) }
        // Sem entrar como a conta de agora, a resposta seria a da pessoa de antes.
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
        consulta = clock.schedule(Envios.PERIODO) { consultar() }
        reavaliar()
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
    // já passou dele, para na hora. True se parou.
    private fun mudaQuePassou(agora: Long): Boolean {
        val em = mudaEm ?: return false
        if (agora < em) return false
        passouOMuda()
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
        ciclo = clock.schedule(Envios.PERIODO) { volta() }
        if (!lerAcesso()) {
            if (gps != false) {
                // O GPS sai, e a posição a caminho e a guardada saem com ele. Na volta dele, a primeira vai logo.
                gps = false
                pedido++
                guardada = null
                ultimo = null
                mostrar { it.copy(localizando = false) }
                anotarSituacao("localização: parada (sem permissão)")
            }
            val antes = ultimoSemLocalizacao
            if (antes == null || agora < antes || agora - antes >= Envios.IDADE_DO_ULTIMO) mandar(null, agora)
            return
        }
        if (gps != true) {
            gps = true
            ultimoSemLocalizacao = null
            mostrar { it.copy(localizando = true) }
            anotarSituacao("localização: ligada no expediente")
        }
        val esse = ++pedido
        source.current { fix -> clock.schedule(0) { chegou(esse, fix, agora) } }
    }

    // A posição pedida na volta da [horaDaVolta] chegou, na thread do relógio. Só a resposta do último pedido vale:
    // toda parada muda o [pedido].
    private fun chegou(esse: Int, fix: Fix?, horaDaVolta: Long) {
        if (esse != pedido) return
        pedido++
        val agora = clock.nowMillis()
        // O muda pode ter passado enquanto o GPS respondia, ou com o celular dormindo: aí a posição não vai.
        if (mudaQuePassou(agora)) return
        // Uma posição com um número que não é finito, ou mais velha que o limite, vale como nenhuma.
        val nova = fix?.takeIf(::valida)?.let {
            Guardada(it.lat, it.lon, it.precisao, it.idadeMs.coerceAtLeast(0), chegou = agora)
        }
        val posicao = nova ?: guardada ?: return
        guardada = null
        mandar(posicao, horaDaVolta)
    }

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
                note("localização: posição mandada às ${hora(clock.nowMillis())}")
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
                val e = estado
                if (e != null && resposta is Resposta.Recusa) estado = estadoDepoisDe(e, resposta)
                reavaliar()
            }
        }
    }

    // O servidor não reconhece a chave (401 "chave"): o celular foi tirado do chat. A ligação gravada é esquecida se
    // ainda é a dessa chave: uma ligação nova, feita nesse meio-tempo, fica.
    private fun tirado(chave: String) {
        if (store.load()?.chave == chave) store.clear()
        foraDoChat(tirado = true)
    }

    // O celular não está ligado ao chat, ou acaba de ser tirado dele: para tudo, e a ui perde a empresa. O
    // consultarAgora de depois de ligar de novo recomeça.
    private fun foraDoChat(tirado: Boolean) {
        pararTudo()
        ligado = false
        mostrar {
            LocationUi(
                faltaPrecisa = it.faltaPrecisa,
                faltaTempoTodo = it.faltaTempoTodo,
                desligadaNoCelular = it.desligadaNoCelular,
            )
        }
        if (tirado) anotarSituacao("localização: parada (celular tirado do chat)") else situacao = null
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
        pedido++
        guardada = null
        ultimo = null
        ultimoSemLocalizacao = null
        mostrar { it.copy(localizando = false) }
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

    // As permissões e a localização do celular, na ui. True com as três.
    private fun lerAcesso(): Boolean {
        val precisa = access.precisa()
        val tempoTodo = access.tempoTodo()
        val ligada = access.ligadaNoCelular()
        mostrar { it.copy(faltaPrecisa = !precisa, faltaTempoTodo = !tempoTodo, desligadaNoCelular = !ligada) }
        return precisa && tempoTodo && ligada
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
    }
}
