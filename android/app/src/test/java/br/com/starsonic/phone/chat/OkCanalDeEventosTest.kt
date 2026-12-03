package br.com.starsonic.phone.chat

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** O canal dos eventos (WebSocket da OkHttp) contra o servidor de mentira do `mockwebserver3`. */
class OkCanalDeEventosTest {
    private val servidor = MockWebServer()
    private val servidores = LinkedBlockingQueue<WebSocket>()
    private val codigosNoServidor = LinkedBlockingQueue<Int>()
    private val doServidor = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            servidores.add(webSocket)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            codigosNoServidor.add(code)
            webSocket.close(code, null)
        }
    }

    @Before
    fun ligar() {
        servidor.start()
    }

    @After
    fun desligar() {
        servidor.close()
    }

    /** Um ouvinte que anota tudo o que recebe, na ordem. */
    private class Anotador : OuvinteDoCanal {
        val anotacoes = CopyOnWriteArrayList<String>()
        val abriu = CountDownLatch(1)
        val fechou = CountDownLatch(1)
        val codigos = CopyOnWriteArrayList<Int?>()
        private val textos = LinkedBlockingQueue<String>()

        override fun abriu() {
            anotacoes += "abriu"
            abriu.countDown()
        }

        override fun chegou(texto: String) {
            anotacoes += "chegou:$texto"
            textos.add(texto)
        }

        override fun fechou(codigo: Int?) {
            anotacoes += "fechou:$codigo"
            codigos += codigo
            fechou.countDown()
        }

        fun proximoTexto(): String? = textos.poll(5, TimeUnit.SECONDS)
    }

    private fun canal() =
        OkCanalDeEventos(clienteDoChat(), { servidor.url("/").toString().trimEnd('/') }, "StarsonicTeste/1")

    private fun abrirCanal(ouvinte: Anotador, bilhete: String = "abc"): Pair<ConexaoDoCanal, WebSocket> {
        servidor.enqueue(MockResponse.Builder().webSocketUpgrade(doServidor).build())
        val conexao = canal().abrir(bilhete, ouvinte)
        assertTrue(ouvinte.abriu.await(5, TimeUnit.SECONDS))
        return conexao to servidores.poll(5, TimeUnit.SECONDS)!!
    }

    @Test
    fun `the request goes to the events path with the encoded ticket, the user agent and no origin`() {
        val ouvinte = Anotador()
        val (conexao, _) = abrirCanal(ouvinte, "a+b/c=d e&f")
        val pedido = servidor.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/eventos?bilhete=a%2Bb%2Fc%3Dd%20e%26f", pedido.target)
        assertEquals("StarsonicTeste/1", pedido.headers["User-Agent"])
        assertNull(pedido.headers["Origin"])
        assertEquals("websocket", pedido.headers["Upgrade"]?.lowercase())
        conexao.fechar()
    }

    @Test
    fun `each text of the server arrives in order and the opening arrives first`() {
        val ouvinte = Anotador()
        val (conexao, servidorWs) = abrirCanal(ouvinte)
        servidorWs.send("um")
        servidorWs.send("dois")
        servidorWs.send("""{"tipo":"fora"}""")
        assertEquals("um", ouvinte.proximoTexto())
        assertEquals("dois", ouvinte.proximoTexto())
        assertEquals("""{"tipo":"fora"}""", ouvinte.proximoTexto())
        assertEquals(listOf("abriu", "chegou:um", "chegou:dois", "chegou:{\"tipo\":\"fora\"}"), ouvinte.anotacoes)
        conexao.fechar()
    }

    @Test
    fun `binary frames are ignored`() {
        val ouvinte = Anotador()
        val (conexao, servidorWs) = abrirCanal(ouvinte)
        servidorWs.send(okio.ByteString.of(1, 2, 3))
        servidorWs.send("depois")
        assertEquals("depois", ouvinte.proximoTexto())
        assertEquals(listOf("abriu", "chegou:depois"), ouvinte.anotacoes)
        conexao.fechar()
    }

    @Test
    fun `a close of the server with 4001 arrives once as 4001`() {
        val ouvinte = Anotador()
        val (_, servidorWs) = abrirCanal(ouvinte)
        servidorWs.close(4001, "")
        assertTrue(ouvinte.fechou.await(5, TimeUnit.SECONDS))
        Thread.sleep(200)
        assertEquals(listOf<Int?>(4001), ouvinte.codigos)
    }

    @Test
    fun `a drop of the server arrives as no code`() {
        val ouvinte = Anotador()
        abrirCanal(ouvinte)
        servidor.close() // o servidor some, com a conexão aberta
        assertTrue(ouvinte.fechou.await(5, TimeUnit.SECONDS))
        Thread.sleep(200)
        assertEquals(listOf<Int?>(null), ouvinte.codigos)
    }

    @Test
    fun `a server that refuses the upgrade arrives as no code`() {
        servidor.enqueue(MockResponse.Builder().code(401).body("{\"erro\":\"chave\"}").build())
        val ouvinte = Anotador()
        canal().abrir("ruim", ouvinte)
        assertTrue(ouvinte.fechou.await(5, TimeUnit.SECONDS))
        assertEquals(listOf<Int?>(null), ouvinte.codigos)
        assertEquals(1L, ouvinte.abriu.count)
    }

    @Test
    fun `closing sends 1000 and then the listener hears nothing more`() {
        val ouvinte = Anotador()
        val (conexao, servidorWs) = abrirCanal(ouvinte)
        conexao.fechar()
        assertEquals(1000, codigosNoServidor.poll(5, TimeUnit.SECONDS))
        servidorWs.send("tarde demais")
        Thread.sleep(300)
        assertEquals(listOf("abriu"), ouvinte.anotacoes)
        conexao.fechar()
        assertEquals(listOf("abriu"), ouvinte.anotacoes)
    }

    @Test
    fun `an address that is not valid arrives as no code`() {
        val ouvinte = Anotador()
        OkCanalDeEventos(clienteDoChat(), { "isto não é um endereço" }, "x").abrir("b", ouvinte)
        assertTrue(ouvinte.fechou.await(5, TimeUnit.SECONDS))
        assertEquals(listOf<Int?>(null), ouvinte.codigos)
    }
}
