package br.com.starsonic.phone.location

import br.com.starsonic.phone.chat.EstadoDoChat
import br.com.starsonic.phone.chat.Resposta
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Os números do envio da posição. */
object Envios {
    /** Uma posição por minuto. */
    const val PERIODO = 60_000L
    const val DISTANCIA_METROS = 50.0

    /** 2 min: manda mesmo parado. */
    const val IDADE_DO_ULTIMO = 120_000L

    /** A consulta de cada hora. */
    const val CONSULTA = 3_600_000L

    /** Consulta 5 s depois do muda. */
    const val MARGEM_DO_MUDA = 5_000L

    /** O limite do idadeMs no servidor. */
    const val POSICAO_MAIS_VELHA = 600_000L
}

/** O último envio que o servidor aceitou: o instante (ms do relógio do aparelho) e o lugar. */
data class Mandado(val em: Long, val lat: Double, val lon: Double) {
    /** Sem o lugar (o texto pode ir parar num log). */
    override fun toString(): String = "Mandado(em=$em)"
}

/** O que o celular faz com um envio, conforme a resposta do servidor. */
sealed interface Reacao {
    /** Deu certo: segue no ritmo. */
    data object Segue : Reacao

    /** O servidor diz que não é para mandar agora: para de localizar até a próxima consulta. */
    data object Para : Reacao

    /** A pessoa da vez mudou: entra de novo. */
    data object Reentra : Reacao

    /** A chave não vale mais: o aparelho foi tirado. */
    data object Tirado : Reacao

    /** Não deu agora: guarda a posição e tenta de novo depois. */
    data object Espera : Reacao

    /** O servidor não aceita esta posição, e repetir não adianta: joga fora. */
    data object Descarta : Reacao
}

/** Só localiza com o chat ligado, a localização ligada, dentro do expediente, mandando e sem pausa. */
fun localiza(estado: EstadoDoChat?, ligadoAoChat: Boolean): Boolean =
    ligadoAoChat && estado != null && estado.ligada && estado.dentro && estado.manda && !estado.pausada

/**
 * Se esta posição vai agora: a primeira sempre; depois, ao andar [Envios.DISTANCIA_METROS] ou ao passar
 * [Envios.IDADE_DO_ULTIMO]. O relógio do aparelho é o da parede e pode voltar: com [agora] antes do último, o tempo
 * desde o último é desconhecido, e manda.
 */
fun deveMandar(ultimo: Mandado?, lat: Double, lon: Double, agora: Long): Boolean {
    if (ultimo == null || agora < ultimo.em) return true
    if (agora - ultimo.em >= Envios.IDADE_DO_ULTIMO) return true
    return distanciaEmMetros(ultimo.lat, ultimo.lon, lat, lon) >= Envios.DISTANCIA_METROS
}

/** A distância entre dois pontos pela fórmula de haversine, com a Terra de raio 6.371.000 m. */
fun distanciaEmMetros(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val p1 = Math.toRadians(lat1)
    val p2 = Math.toRadians(lat2)
    val dp = p2 - p1
    val dl = Math.toRadians(lon2 - lon1)
    val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
    return 2 * 6_371_000.0 * asin(min(1.0, sqrt(a)))
}

/** A próxima consulta: o menor entre [agora] mais uma hora e o [muda] mais a margem (o [muda] só vale no futuro). */
fun proximaConsulta(agora: Long, muda: Long?): Long {
    val daHora = agora + Envios.CONSULTA
    if (muda == null || muda <= agora) return daHora
    return min(daHora, muda + Envios.MARGEM_DO_MUDA)
}

/**
 * O que fazer com a resposta de um envio. Só vale o par (status, erro) conhecido; o resto espera. O
 * [Resposta.Recusa.erro] é o texto cru do servidor: só se compara com os códigos, e não vai a log nem a mensagem.
 */
fun reacaoA(resposta: Resposta<Unit>): Reacao = when (resposta) {
    is Resposta.Ok -> Reacao.Segue
    Resposta.SemRede -> Reacao.Espera
    is Resposta.Recusa -> when {
        resposta.status == 409 && resposta.erro in CODIGOS_QUE_PARAM -> Reacao.Para
        resposta.status == 409 && resposta.erro == "pessoa" -> Reacao.Reentra
        resposta.status == 401 && resposta.erro == "chave" -> Reacao.Tirado
        resposta.status == 400 -> Reacao.Descarta
        else -> Reacao.Espera
    }
}

private val CODIGOS_QUE_PARAM = setOf("desligada", "naoManda", "pausada", "foraDoExpediente")

/** O estado que o 409 ensina ao aparelho; qualquer outra recusa deixa o [estado] como está. */
fun estadoDepoisDe(estado: EstadoDoChat, recusa: Resposta.Recusa): EstadoDoChat {
    if (recusa.status != 409) return estado
    return when (recusa.erro) {
        "pausada" -> estado.copy(pausada = true)
        "foraDoExpediente" -> estado.copy(dentro = false)
        "naoManda" -> estado.copy(manda = false)
        "desligada" -> estado.copy(ligada = false)
        else -> estado
    }
}
