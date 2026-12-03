package br.com.starsonic.phone.chat

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * O cliente do chat de verdade (HttpURLConnection) contra servidores HTTP locais do JDK: os quatro pedidos (método,
 * caminho, cabeçalhos e corpo), a leitura das respostas, as recusas e a falta de rede sem o endereço, a chave ou o
 * corpo.
 */
class HttpChatApiTest {
    private val servers = mutableListOf<TestServer>()

    @After
    fun stopServers() {
        servers.forEach { it.close() }
    }

    private fun server(handler: (Request) -> Reply): TestServer = TestServer(handler).also { servers += it }

    private fun api(server: TestServer) = HttpChatApi({ server.base }, AGENT)

    @Test
    fun `connecting sends the cellphone type and returns the key and the company`() {
        val server = server { Reply(201, """{"chave":"$CHAVE","empresa":{"nome":"ACME Comércio Ltda"}}""") }
        val result = api(server).ligar("STAR-TEST-0001", "Pixel de teste")
        assertEquals(Resposta.Ok(Ligacao(CHAVE, "ACME Comércio Ltda")), result)
        val request = server.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/computadores", request.path)
        assertEquals("application/json", request.header("Content-Type"))
        assertEquals(AGENT, request.header("User-Agent"))
        assertNull(request.header("Authorization"))
        assertEquals(setOf("codigo", "computador", "tipo"), JSONObject(request.body).chaves())
        assertEquals("STAR-TEST-0001", JSONObject(request.body).getString("codigo"))
        assertEquals("Pixel de teste", JSONObject(request.body).getString("computador"))
        assertEquals("celular", JSONObject(request.body).getString("tipo"))
    }

    @Test
    fun `joining sends the key as Bearer and the extension and the name`() {
        val server = server { Reply(200, """{"pessoa":{"id":12,"ramal":"2001","nome":"Recepção","saiu":false}}""") }
        assertEquals(Resposta.Ok(12L), api(server).entrar(CHAVE, "2001", "Recepção"))
        val request = server.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/pessoas/eu", request.path)
        assertEquals("Bearer $CHAVE", request.header("Authorization"))
        assertEquals("application/json", request.header("Content-Type"))
        assertEquals(AGENT, request.header("User-Agent"))
        assertEquals(setOf("ramal", "nome"), JSONObject(request.body).chaves())
        assertEquals("2001", JSONObject(request.body).getString("ramal"))
        assertEquals("Recepção", JSONObject(request.body).getString("nome"))
    }

    @Test
    fun `joining without the person id in the answer is a refusal with its status`() {
        val semPessoa = server { Reply(200, "{}") }
        assertEquals(Resposta.Recusa(200, ""), api(semPessoa).entrar(CHAVE, "2001", "Recepção"))
        val semId = server { Reply(200, """{"pessoa":{"ramal":"2001"}}""") }
        assertEquals(Resposta.Recusa(200, ""), api(semId).entrar(CHAVE, "2001", "Recepção"))
    }

    @Test
    fun `a 429 brings the seconds to wait`() {
        val limite = server { Reply(429, """{"erro":"limite","esperarSegundos":30}""") }
        assertEquals(Resposta.Recusa(429, "limite", 30), api(limite).localizacao(CHAVE))
        val sem = server { Reply(429, """{"erro":"limite"}""") }
        assertEquals(Resposta.Recusa(429, "limite", null), api(sem).localizacao(CHAVE))
    }

    @Test
    fun `the location reads the six fields, the seven days and the change time`() {
        val body = """
            {"ligada":true,"expediente":{"fuso":"America/Sao_Paulo","dias":[null,
            {"inicio":"08:00","fim":"18:00"},{"inicio":"08:00","fim":"18:00"},{"inicio":"08:00","fim":"18:00"},
            {"inicio":"08:00","fim":"18:00"},{"inicio":"08:00","fim":"17:30"},null]},
            "dentro":true,"muda":1793790000000,"manda":true,"pausada":false,"mostraMapa":false,"creditoMapa":"© OSM"}
        """.trimIndent()
        val server = server { Reply(200, body) }
        val result = api(server).localizacao(CHAVE)
        val turno = Turno("08:00", "18:00")
        val esperado = EstadoDoChat(
            ligada = true,
            expediente = Expediente(
                "America/Sao_Paulo",
                listOf(null, turno, turno, turno, turno, Turno("08:00", "17:30"), null),
            ),
            dentro = true,
            muda = 1793790000000L,
            manda = true,
            pausada = false,
        )
        assertEquals(Resposta.Ok(esperado), result)
        val request = server.requests.single()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/localizacao", request.path)
        assertEquals("Bearer $CHAVE", request.header("Authorization"))
        assertEquals(AGENT, request.header("User-Agent"))
    }

    @Test
    fun `the location turned off has no working hours and no change time`() {
        val body = """{"ligada":false,"expediente":null,"dentro":false,"muda":null,"manda":false,"pausada":false}"""
        val server = server { Reply(200, body) }
        val result = api(server).localizacao(CHAVE)
        assertEquals(Resposta.Ok(EstadoDoChat(false, null, false, null, false, false)), result)
    }

    @Test
    fun `sending a position puts latitude, longitude, accuracy and age as numbers`() {
        val server = server { Reply(204) }
        assertEquals(Resposta.Ok(Unit), api(server).mandar(CHAVE, Envio.Posicao(-23.55, -46.63, 12.0, 3000)))
        val request = server.requests.single()
        assertEquals("PUT", request.method)
        assertEquals("/api/v1/localizacao/posicao", request.path)
        assertEquals("Bearer $CHAVE", request.header("Authorization"))
        assertEquals("application/json", request.header("Content-Type"))
        assertEquals(AGENT, request.header("User-Agent"))
        val json = JSONObject(request.body)
        assertEquals(setOf("lat", "lon", "precisao", "idadeMs"), json.chaves())
        assertEquals(-23.55, json.getDouble("lat"), 0.0)
        assertEquals(-46.63, json.getDouble("lon"), 0.0)
        assertEquals(12.0, json.getDouble("precisao"), 0.0)
        assertEquals(3000L, json.getLong("idadeMs"))
        assertTrue(json.get("lat") is Number && json.get("idadeMs") is Number)
    }

    @Test
    fun `sending no location is exactly the without-location body`() {
        val server = server { Reply(204) }
        assertEquals(Resposta.Ok(Unit), api(server).mandar(CHAVE, Envio.SemLocalizacao))
        val request = server.requests.single()
        assertEquals("PUT", request.method)
        assertEquals("""{"semLocalizacao":true}""", request.body)
    }

    @Test
    fun `a refusal brings the status and the error code, and none without a body`() {
        val pausada = server { Reply(409, """{"erro":"pausada"}""") }
        assertEquals(Resposta.Recusa(409, "pausada"), api(pausada).mandar(CHAVE, Envio.SemLocalizacao))
        val semCorpo = server { Reply(401) }
        assertEquals(Resposta.Recusa(401, ""), api(semCorpo).localizacao(CHAVE))
        val invalido = server { Reply(400, """{"erro":"invalido","campo":"lat"}""") }
        assertEquals(Resposta.Recusa(400, "invalido", campo = "lat"), api(invalido).ligar("STAR-TEST-0001", "Pixel"))
        val lixo = server { Reply(500, "não é JSON") }
        assertEquals(Resposta.Recusa(500, ""), api(lixo).entrar(CHAVE, "2001", "Recepção"))
    }

    @Test
    fun `a 401 key on a request with a body comes back as the key refusal`() {
        // O celular tirado do chat: o 401 "chave" chega com o corpo do erro mesmo num pedido que mandou um corpo (o PUT
        // da posição e o POST da entrada), e não vira um 401 sem o código.
        val tirado = server { Reply(401, """{"erro":"chave"}""") }
        val posicao = Envio.Posicao(-23.55, -46.63, 12.0, 3000)
        assertEquals(Resposta.Recusa(401, "chave"), api(tirado).mandar(CHAVE, posicao))
        assertEquals(Resposta.Recusa(401, "chave"), api(tirado).mandar(CHAVE, Envio.SemLocalizacao))
        assertEquals(Resposta.Recusa(401, "chave"), api(tirado).entrar(CHAVE, "2001", "Bruno Lima"))
        val metodos = tirado.requests.map { it.method }
        assertEquals(listOf("PUT", "PUT", "POST"), metodos)
        assertTrue("os três levaram um corpo", tirado.requests.all { it.body.isNotEmpty() })
    }

    @Test
    fun `a successful answer that cannot be read is a refusal with its status`() {
        val server = server { Reply(200, """{"ligada":true}""") }
        assertEquals(Resposta.Recusa(200, ""), api(server).localizacao(CHAVE))
        val lixo = server { Reply(201, "não é JSON") }
        assertEquals(Resposta.Recusa(201, ""), api(lixo).ligar("STAR-TEST-0001", "Pixel"))
    }

    @Test
    fun `a redirect is a refusal and is never followed with the key`() {
        val destino = server { Reply(200, "{}") }
        val origem = server { Reply(302, "", location = "${destino.base}/api/v1/localizacao") }
        assertEquals(Resposta.Recusa(302, ""), api(origem).localizacao(CHAVE))
        assertTrue(destino.requests.isEmpty())
    }

    @Test
    fun `no network is a closed port or a server that does not answer in time`() {
        val closed = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { "http://127.0.0.1:${it.localPort}" }
        assertEquals(Resposta.SemRede, HttpChatApi({ closed }, AGENT, 500, 500).localizacao(CHAVE))
        val mudo = server { Reply(204, hold = true) }
        val started = System.nanoTime()
        val result = HttpChatApi({ mudo.base }, AGENT, 5_000, 300).mandar(CHAVE, Envio.SemLocalizacao)
        assertEquals(Resposta.SemRede, result)
        assertTrue("esperou demais", System.nanoTime() - started < TimeUnit.SECONDS.toNanos(4))
    }

    @Test
    fun `the address is read at every request`() {
        val first = server { Reply(204) }
        val second = server { Reply(204) }
        var current = first.base
        val api = HttpChatApi({ current }, AGENT)
        api.mandar(CHAVE, Envio.SemLocalizacao)
        current = second.base
        api.mandar(CHAVE, Envio.SemLocalizacao)
        assertEquals(1, first.requests.size)
        assertEquals(1, second.requests.size)
    }

    @Test
    fun `nothing returned has the address, the key or the body`() {
        val closed = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { "http://127.0.0.1:${it.localPort}" }
        val mudo = server { Reply(204, hold = true) }
        val recusa = server { Reply(409, """{"erro":"pausada","detalhe":"$CHAVE STAR-TEST-0001"}""") }
        val results = listOf(
            HttpChatApi({ closed }, AGENT, 500, 500).ligar("STAR-TEST-0001", "Pixel"),
            HttpChatApi({ mudo.base }, AGENT, 500, 300).entrar(CHAVE, "2001", "Recepção"),
            api(recusa).ligar("STAR-TEST-0001", "Pixel"),
            api(recusa).mandar(CHAVE, Envio.Posicao(-23.55, -46.63, 12.0, 3000)),
        )
        val text = results.joinToString(" ") { it.toString() }
        val secrets = listOf(closed, mudo.base, recusa.base, "127.0.0.1", CHAVE, "STAR-TEST-0001", "-23.55", "Recepção")
        for (secret in secrets) {
            assertFalse("$secret em $text", text.contains(secret))
        }
        assertEquals(Resposta.Recusa(409, "pausada"), results[2])
    }

    @Test
    fun `the position's text has no latitude, longitude or accuracy`() {
        // O texto pode ir parar num log: só a idade fica.
        val posicao = Envio.Posicao(-23.561729, -46.655981, 12.75, 3000)
        val texto = posicao.toString()
        for (segredo in listOf("23.56", "23,56", "561729", "46.65", "46,65", "655981", "12.75", "12,75")) {
            assertFalse("$texto tem $segredo", texto.contains(segredo))
        }
        assertTrue(texto, texto.contains("3000"))
        // A igualdade continua a de antes.
        assertEquals(Envio.Posicao(-23.561729, -46.655981, 12.75, 3000), posicao)
        assertFalse(posicao == Envio.Posicao(-23.56, -46.655981, 12.75, 3000))
    }

    private fun JSONObject.chaves(): Set<String> = keys().asSequence().toSet()

    // O pedido que o servidor recebeu.
    private class Request(val method: String, val path: String, val headers: Map<String, String>, val body: String) {
        fun header(name: String): String? = headers[name.lowercase()]
    }

    // A resposta do servidor; [hold] a segura até o servidor fechar (o servidor que não responde).
    private class Reply(val status: Int, val body: String = "", val location: String? = null, val hold: Boolean = false)

    /** Um servidor HTTP do JDK em 127.0.0.1, numa porta livre, que guarda os pedidos em [requests]. */
    private class TestServer(private val handler: (Request) -> Reply) {
        private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        private val release = CountDownLatch(1)
        val requests = CopyOnWriteArrayList<Request>()
        val base = "http://127.0.0.1:${server.address.port}"

        init {
            server.executor = Executors.newCachedThreadPool { runnable -> Thread(runnable).also { it.isDaemon = true } }
            server.createContext("/", ::serve)
            server.start()
        }

        private fun serve(exchange: HttpExchange) {
            exchange.use {
                val headers = it.requestHeaders.entries.associate { (nome, vals) -> nome.lowercase() to vals.first() }
                val body = String(it.requestBody.readBytes(), Charsets.UTF_8)
                val reply = handler(Request(it.requestMethod, it.requestURI.path, headers, body))
                requests += Request(it.requestMethod, it.requestURI.path, headers, body)
                if (reply.hold) release.await(10, TimeUnit.SECONDS)
                reply.location?.let { location -> it.responseHeaders.add("Location", location) }
                val bytes = reply.body.toByteArray(Charsets.UTF_8)
                if (bytes.isEmpty()) {
                    it.sendResponseHeaders(reply.status, -1)
                } else {
                    it.sendResponseHeaders(reply.status, bytes.size.toLong())
                    it.responseBody.write(bytes)
                }
            }
        }

        fun close() {
            release.countDown()
            server.stop(0)
        }
    }

    private companion object {
        const val AGENT = "Starsonic Phone Android/0.2.1"
        const val CHAVE = "chave-de-teste-0123456789abcdefghijklmnopqrstuvwxy"
    }
}
