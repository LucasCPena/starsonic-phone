package br.com.starsonic.phone.chat

import org.json.JSONException
import org.json.JSONObject

/** O fechamento do servidor de um computador que saiu do chat (`docs/chat-protocolo.md`, seção 7). */
const val FECHOU_FORA = 4001

/** Os eventos do chat que o servidor manda pelo WebSocket (seção 7). */
sealed interface Evento {
    /** Uma mensagem nova, também a de quem enviou. */
    data class NovaMensagem(val mensagem: Mensagem) : Evento

    /** A pessoa leu a [conversa] até a mensagem [ate], em outro computador dela. */
    data class Lida(val conversa: Long, val ate: Long) : Evento

    /** Uma conversa nova, ou com os membros mudados. */
    data class ConversaMudou(val conversa: Conversa) : Evento

    /** A pessoa foi tirada da conversa, ou saiu dela. */
    data class ConversaSaiu(val conversa: Long) : Evento

    /** Outro computador passou a agir como a pessoa. O nome do [computador] não vai para o texto do objeto. */
    data class ComputadorNovo(val computador: String) : Evento {
        override fun toString(): String = "ComputadorNovo"
    }

    /** A lista de contatos da empresa mudou. A [versao] é a da lista de agora no servidor ("" sem lista). */
    data class ListaDeContatos(val versao: String) : Evento

    /** Este computador saiu do chat. */
    data object Fora : Evento
}

/**
 * O evento de um texto do canal. Dá null para um tipo que não é do chat (reuniões, mapa…), para um JSON que não se lê
 * e para um evento do chat que não segue o protocolo (um campo que falta ou de outro tipo).
 */
fun eventoDe(texto: String): Evento? = try {
    val json = JSONObject(texto)
    when (json.get("tipo") as? String) {
        "mensagem" -> Evento.NovaMensagem(mensagemDe(json.get("mensagem") as? JSONObject ?: return null))
        "lida" -> Evento.Lida(json.inteiro("conversa"), json.inteiro("ate"))
        "conversa" -> Evento.ConversaMudou(conversaDe(json.get("conversa") as? JSONObject ?: return null))
        "conversaSaiu" -> Evento.ConversaSaiu(json.inteiro("conversa"))
        "computadorNovo" -> Evento.ComputadorNovo(json.get("computador") as? String ?: return null)
        "listaDeContatos" -> Evento.ListaDeContatos(json.get("versao") as? String ?: return null)
        "fora" -> Evento.Fora
        else -> null
    }
} catch (_: JSONException) {
    null
}

private fun JSONObject.inteiro(chave: String): Long = when (val v = get(chave)) {
    is Int -> v.toLong()
    is Long -> v
    else -> throw JSONException("$chave não é inteiro")
}

// As esperas da reconexão, por tentativa; depois da última, ela vale para todas (spec 10).
private val ESPERAS_MS = longArrayOf(0, 1000, 2000, 5000, 10_000, 30_000, 60_000)
private const val ESPERA_MAXIMA_MS = 60_000L

/**
 * A espera antes da tentativa [tentativa] (0 é a primeira, sem espera): a da tabela vezes um fator entre 0,5 e 1,5
 * ([aleatorio] de 0 a 1), nunca mais de 60 s.
 */
fun esperaDaVez(tentativa: Int, aleatorio: Double): Long {
    val base = ESPERAS_MS[tentativa.coerceIn(0, ESPERAS_MS.size - 1)]
    return minOf((base * (0.5 + aleatorio)).toLong(), ESPERA_MAXIMA_MS)
}
