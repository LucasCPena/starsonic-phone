package br.com.starsonic.phone.chat

import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

/**
 * O que o canal avisa. Os avisos chegam nas threads da OkHttp: quem usa pula para a thread dele. Cada conexão dá um
 * [fechou] só, e nenhum aviso depois do [ConexaoDoCanal.fechar].
 */
interface OuvinteDoCanal {
    fun abriu()

    fun chegou(texto: String)

    /** A conexão acabou; [codigo] é o do fechamento do servidor, ou null se ela caiu sem código. */
    fun fechou(codigo: Int?)
}

/** Uma conexão aberta. */
fun interface ConexaoDoCanal {
    /** Fecha com o código 1000; o ouvinte não recebe mais nada. */
    fun fechar()
}

/** O canal dos eventos (`docs/chat-protocolo.md`, seção 7). */
interface CanalDeEventos {
    /** Abre o WebSocket com o [bilhete]. Não bloqueia: o resultado vem pelo [ouvinte]. */
    fun abrir(bilhete: String, ouvinte: OuvinteDoCanal): ConexaoDoCanal
}

/**
 * O [CanalDeEventos] sobre a OkHttp. A [base] dá o endereço da API na hora de abrir (`http` ou `https`; a OkHttp faz
 * o upgrade); o [userAgent] é o do app. Não manda `Origin`. Um endereço que não vale chega como `fechou(null)`, na
 * thread de quem chamou. Nada do que passa por aqui vai a log.
 */
class OkCanalDeEventos(
    private val cliente: OkHttpClient,
    private val base: () -> String,
    private val userAgent: String,
) : CanalDeEventos {
    override fun abrir(bilhete: String, ouvinte: OuvinteDoCanal): ConexaoDoCanal {
        val conexao = Conexao(ouvinte)
        val pedido = try {
            val url = base().toHttpUrl().newBuilder()
                .addPathSegments("api/v1/eventos")
                .addQueryParameter("bilhete", bilhete)
                .build()
            Request.Builder().url(url).header("User-Agent", userAgent).build()
        } catch (_: IllegalArgumentException) {
            conexao.acabou(null)
            return conexao
        }
        conexao.socket = cliente.newWebSocket(pedido, conexao)
        return conexao
    }

    private class Conexao(private val ouvinte: OuvinteDoCanal) : WebSocketListener(), ConexaoDoCanal {
        @Volatile var socket: WebSocket? = null
        private val acabada = AtomicBoolean(false)

        // `fechar()` e o fim da conexão disputam a mesma marca: quem a ganha é o único que avisa ou cala.
        override fun fechar() {
            if (acabada.compareAndSet(false, true)) socket?.close(1000, null)
        }

        fun acabou(codigo: Int?) {
            if (acabada.compareAndSet(false, true)) ouvinte.fechou(codigo)
        }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (!acabada.get()) ouvinte.abriu()
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!acabada.get()) ouvinte.chegou(text)
        }

        // Os binários não fazem parte do protocolo: ficam sem ouvir.
        override fun onMessage(webSocket: WebSocket, bytes: ByteString) = Unit

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, null)
            acabou(code)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = acabou(code)

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = acabou(null)
    }
}
