package br.com.starsonic.phone.chat

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.Random
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * O cliente das conversas (OkHttp) contra servidores HTTP locais do JDK: o método, o caminho, a busca, os cabeçalhos e
 * o corpo de cada operação, a leitura das respostas, as recusas, o envio e o download de arquivos.
 */
class OkConversasApiTest {
    private val servers = mutableListOf<TestServer>()
    private val pastas = mutableListOf<File>()

    @After
    fun stopServers() {
        servers.forEach { it.close() }
        pastas.forEach { it.deleteRecursively() }
    }

    private fun server(lerCorpo: Int = Int.MAX_VALUE, handler: (Request) -> Reply): TestServer =
        TestServer(lerCorpo, handler).also { servers += it }

    private fun api(server: TestServer, cliente: OkHttpClient = clienteDoChat()) =
        OkConversasApi(cliente, { server.base }, AGENT)

    private fun pasta(): File = Files.createTempDirectory("conversas-api").toFile().also { pastas += it }

    private fun json(texto: String) = Reply(200, texto.toByteArray(Charsets.UTF_8))

    @Test
    fun `the client has the chat timeouts, no redirects and a ping interval`() {
        val c = clienteDoChat()
        assertEquals(15_000, c.connectTimeoutMillis)
        assertEquals(30_000, c.readTimeoutMillis)
        assertEquals(30_000, c.writeTimeoutMillis)
        assertFalse(c.followRedirects)
        assertFalse(c.followSslRedirects)
        assertEquals(60_000, c.pingIntervalMillis)
    }

    @Test
    fun `the colleagues are a GET with the key and the user agent`() {
        val server = server { json("""{"pessoas":[$ANA,$BRUNO]}""") }
        val result = api(server).pessoas(CHAVE)
        val esperadas = listOf(Pessoa(12, "2003", "Ana Souza", false), Pessoa(13, "2001", "Bruno Lima", false))
        assertEquals(Resposta.Ok(esperadas), result)
        val request = server.requests.single()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/pessoas", request.path)
        assertEquals("Bearer $CHAVE", request.header("Authorization"))
        assertEquals(AGENT, request.header("User-Agent"))
    }

    @Test
    fun `the conversations are a GET and come in the order of the server`() {
        val server = server { json("""{"conversas":[$DUPLA,$GRUPO]}""") }
        val result = api(server).conversas(CHAVE) as Resposta.Ok
        assertEquals(listOf(7L, 8L), result.valor.map { it.id })
        val request = server.requests.single()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/conversas", request.path)
        assertEquals("Bearer $CHAVE", request.header("Authorization"))
    }

    @Test
    fun `creating a pair posts the type and the person, and a 200 or a 201 are both accepted`() {
        val server = server { json("""{"conversa":$DUPLA}""") }
        val tres = server { Reply(201, """{"conversa":$DUPLA}""".toByteArray()) }
        for (s in listOf(server, tres)) {
            val result = api(s).criarDupla(CHAVE, 12) as Resposta.Ok
            assertEquals(7L, result.valor.id)
            val request = s.requests.single()
            assertEquals("POST", request.method)
            assertEquals("/api/v1/conversas", request.path)
            assertEquals("application/json; charset=utf-8", request.header("Content-Type"))
            val corpo = JSONObject(request.bodyText)
            assertEquals(setOf("tipo", "com"), corpo.chaves())
            assertEquals("dupla", corpo.getString("tipo"))
            assertEquals(12L, corpo.getLong("com"))
        }
    }

    @Test
    fun `creating a group posts the type, the name and the people`() {
        val server = server { Reply(201, """{"conversa":$GRUPO}""".toByteArray()) }
        val result = api(server).criarGrupo(CHAVE, "Comercial", listOf(12, 13)) as Resposta.Ok
        assertEquals(8L, result.valor.id)
        val request = server.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/conversas", request.path)
        val corpo = JSONObject(request.bodyText)
        assertEquals(setOf("tipo", "nome", "pessoas"), corpo.chaves())
        assertEquals("grupo", corpo.getString("tipo"))
        assertEquals("Comercial", corpo.getString("nome"))
        assertEquals(listOf(12L, 13L), List(2) { corpo.getJSONArray("pessoas").getLong(it) })
    }

    @Test
    fun `the members are a GET of the group`() {
        val server = server { json("""{"membros":[{"pessoa":$ANA,"cuida":true,"criou":true}]}""") }
        val result = api(server).membros(CHAVE, 8)
        val ana = Pessoa(12, "2003", "Ana Souza", false)
        assertEquals(Resposta.Ok(listOf(Membro(ana, cuida = true, criou = true))), result)
        val request = server.requests.single()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/conversas/8/membros", request.path)
    }

    @Test
    fun `adding people posts the ids and a 204 is Ok`() {
        val server = server { Reply(204) }
        assertEquals(Resposta.Ok(Unit), api(server).porPessoas(CHAVE, 8, listOf(12, 13)))
        val request = server.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/conversas/8/membros", request.path)
        assertEquals("""{"pessoas":[12,13]}""", request.bodyText)
    }

    @Test
    fun `removing a person, or leaving, is a DELETE of the member`() {
        val server = server { Reply(204) }
        assertEquals(Resposta.Ok(Unit), api(server).tirar(CHAVE, 8, 13))
        val request = server.requests.single()
        assertEquals("DELETE", request.method)
        assertEquals("/api/v1/conversas/8/membros/13", request.path)
        assertEquals("Bearer $CHAVE", request.header("Authorization"))
    }

    @Test
    fun `the messages go with the limit, and before or after only when given`() {
        val server = server { json("""{"mensagens":[$TEXTO],"temMais":true}""") }
        val api = api(server)
        val primeira = api.mensagens(CHAVE, 7) as Resposta.Ok
        assertEquals(listOf(123L), primeira.valor.mensagens.map { it.id })
        assertTrue(primeira.valor.temMais)
        api.mensagens(CHAVE, 7, antes = 100, limite = 20)
        api.mensagens(CHAVE, 7, depois = 120)
        val buscas = server.requests.map { it.query }
        assertEquals(listOf("limite=50", "antes=100&limite=20", "depois=120&limite=50"), buscas)
        assertTrue(server.requests.all { it.method == "GET" && it.path == "/api/v1/conversas/7/mensagens" })
    }

    @Test
    fun `a page of 50 messages of 4000 characters, over 64 KiB, is read`() {
        val longo = "ã".repeat(4000)
        val uma = """{"id":%d,"conversa":7,"autor":$ANA,"tipo":"texto","texto":"$longo","idLocal":null,"criadaEm":1}"""
        val corpo = """{"mensagens":[${(1..50).joinToString(",") { uma.format(it) }}],"temMais":false}"""
        assertTrue(corpo.toByteArray().size > 64 * 1024)
        val server = server { json(corpo) }
        val result = api(server).mensagens(CHAVE, 7) as Resposta.Ok
        assertEquals(50, result.valor.mensagens.size)
        assertEquals(longo, result.valor.mensagens.last().texto)
    }

    @Test
    fun `sending a text posts the local id and the text, and a repeated one answers 200`() {
        val tres = server { Reply(201, """{"mensagem":$TEXTO}""".toByteArray()) }
        val dois = server { json("""{"mensagem":$TEXTO}""") }
        for (s in listOf(tres, dois)) {
            val result = api(s).enviarTexto(CHAVE, 7, "local-1", "Bom dia, çã") as Resposta.Ok
            assertEquals(123L, result.valor.id)
            val request = s.requests.single()
            assertEquals("POST", request.method)
            assertEquals("/api/v1/conversas/7/mensagens", request.path)
            assertEquals("application/json; charset=utf-8", request.header("Content-Type"))
            val corpo = JSONObject(request.bodyText)
            assertEquals(setOf("idLocal", "texto"), corpo.chaves())
            assertEquals("local-1", corpo.getString("idLocal"))
            assertEquals("Bom dia, çã", corpo.getString("texto"))
        }
    }

    @Test
    fun `sending a file posts the local id and the file id`() {
        val server = server { Reply(201, """{"mensagem":$TEXTO}""".toByteArray()) }
        assertTrue(api(server).enviarArquivo(CHAVE, 7, "local-2", ARQUIVO_ID) is Resposta.Ok)
        val request = server.requests.single()
        assertEquals("/api/v1/conversas/7/mensagens", request.path)
        val corpo = JSONObject(request.bodyText)
        assertEquals(setOf("idLocal", "arquivo"), corpo.chaves())
        assertEquals(ARQUIVO_ID, corpo.getString("arquivo"))
    }

    @Test
    fun `marking as read posts the last message id`() {
        val server = server { Reply(204) }
        assertEquals(Resposta.Ok(Unit), api(server).lida(CHAVE, 7, 123))
        val request = server.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/conversas/7/lida", request.path)
        assertEquals("""{"ate":123}""", request.bodyText)
    }

    @Test
    fun `the ticket is a POST that reads the ticket`() {
        val server = server { json("""{"bilhete":"$BILHETE"}""") }
        assertEquals(Resposta.Ok(BILHETE), api(server).bilhete(CHAVE))
        val request = server.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/eventos/bilhete", request.path)
        assertEquals("Bearer $CHAVE", request.header("Authorization"))
    }

    @Test
    fun `a refusal brings the status and the error code, and none without a body`() {
        val cheio = server { Reply(409, """{"erro":"grupoCheio"}""".toByteArray()) }
        assertEquals(Resposta.Recusa(409, "grupoCheio"), api(cheio).porPessoas(CHAVE, 8, listOf(1)))
        val semCorpo = server { Reply(401) }
        assertEquals(Resposta.Recusa(401, ""), api(semCorpo).conversas(CHAVE))
        val lixo = server { Reply(500, "não é JSON".toByteArray()) }
        assertEquals(Resposta.Recusa(500, ""), api(lixo).pessoas(CHAVE))
        val invalido = server { Reply(400, """{"erro":"invalido","campo":"com"}""".toByteArray()) }
        assertEquals(Resposta.Recusa(400, "invalido", campo = "com"), api(invalido).criarDupla(CHAVE, 1))
    }

    @Test
    fun `a 400 brings the field, and only a text is a field`() {
        val arquivo = server { Reply(400, """{"erro":"invalido","campo":"arquivo"}""".toByteArray()) }
        assertEquals(
            Resposta.Recusa(400, "invalido", campo = "arquivo"),
            api(arquivo).enviarArquivo(CHAVE, 7, "local-2", ARQUIVO_ID),
        )
        val numero = server { Reply(400, """{"erro":"invalido","campo":7}""".toByteArray()) }
        assertEquals(Resposta.Recusa(400, "invalido"), api(numero).enviarArquivo(CHAVE, 7, "local-2", ARQUIVO_ID))
        val semCampo = server { Reply(400, """{"erro":"invalido"}""".toByteArray()) }
        assertEquals(Resposta.Recusa(400, "invalido"), api(semCampo).enviarArquivo(CHAVE, 7, "local-2", ARQUIVO_ID))
    }

    @Test
    fun `a 429 brings the seconds to wait`() {
        val limite = server { Reply(429, """{"erro":"limite","esperarSegundos":30}""".toByteArray()) }
        assertEquals(Resposta.Recusa(429, "limite", 30), api(limite).enviarTexto(CHAVE, 7, "a", "b"))
        val sem = server { Reply(429, """{"erro":"limite"}""".toByteArray()) }
        assertEquals(Resposta.Recusa(429, "limite", null), api(sem).enviarTexto(CHAVE, 7, "a", "b"))
    }

    @Test
    fun `a successful answer that cannot be read is a refusal with its status`() {
        val vazio = server { json("""{"pessoas":[{"id":1}]}""") }
        assertEquals(Resposta.Recusa(200, ""), api(vazio).pessoas(CHAVE))
        val lixo = server { Reply(201, "não é JSON".toByteArray()) }
        assertEquals(Resposta.Recusa(201, ""), api(lixo).criarDupla(CHAVE, 1))
        val semConversa = server { Reply(200) }
        assertEquals(Resposta.Recusa(200, ""), api(semConversa).criarDupla(CHAVE, 1))
    }

    @Test
    fun `an answer over 2 MiB is a refusal with its status`() {
        val grande = """{"pessoas":[],"x":"${"a".repeat(2 * 1024 * 1024 + 10)}"}"""
        val server = server { json(grande) }
        assertEquals(Resposta.Recusa(200, ""), api(server).pessoas(CHAVE))
    }

    @Test
    fun `an error body over 64 KiB is read as no error code`() {
        val grande = """{"erro":"limite","x":"${"a".repeat(70 * 1024)}"}"""
        val server = server { Reply(409, grande.toByteArray()) }
        assertEquals(Resposta.Recusa(409, ""), api(server).pessoas(CHAVE))
    }

    @Test
    fun `a redirect is a refusal and is never followed with the key`() {
        val destino = server { json("{}") }
        val origem = server { Reply(302, location = "${destino.base}/api/v1/pessoas") }
        assertEquals(Resposta.Recusa(302, ""), api(origem).pessoas(CHAVE))
        assertTrue(destino.requests.isEmpty())
    }

    @Test
    fun `no network is a closed port or a server that does not answer in time`() {
        val closed = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { "http://127.0.0.1:${it.localPort}" }
        assertEquals(Resposta.SemRede, OkConversasApi(clienteDoChat(), { closed }, AGENT).pessoas(CHAVE))
        val mudo = server { Reply(204, hold = true) }
        val pressa = clienteDoChat().newBuilder().readTimeout(300, TimeUnit.MILLISECONDS).build()
        val started = System.nanoTime()
        assertEquals(Resposta.SemRede, api(mudo, pressa).lida(CHAVE, 7, 1))
        assertTrue("esperou demais", System.nanoTime() - started < TimeUnit.SECONDS.toNanos(4))
    }

    @Test
    fun `an address that is not valid is no network, and nothing returned has the address, the key or the text`() {
        val invalido = OkConversasApi(clienteDoChat(), { "isto não é um endereço" }, AGENT)
        assertEquals(Resposta.SemRede, invalido.pessoas(CHAVE))
        val closed = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { "http://127.0.0.1:${it.localPort}" }
        val recusa = server { Reply(409, """{"erro":"grupoCheio","detalhe":"$CHAVE Segredo"}""".toByteArray()) }
        val resultados = listOf(
            OkConversasApi(clienteDoChat(), { closed }, AGENT).enviarTexto(CHAVE, 7, "local-1", "Segredo do orçamento"),
            api(recusa).enviarTexto(CHAVE, 7, "local-1", "Segredo do orçamento"),
        )
        val texto = resultados.joinToString(" ") { it.toString() }
        for (segredo in listOf(closed, recusa.base, "127.0.0.1", CHAVE, "Segredo", "local-1")) {
            assertFalse("$segredo em $texto", texto.contains(segredo))
        }
        assertEquals(Resposta.Recusa(409, "grupoCheio"), resultados[1])
    }

    @Test
    fun `the address is read at every request`() {
        val primeiro = server { json("""{"pessoas":[]}""") }
        val segundo = server { json("""{"pessoas":[]}""") }
        var atual = primeiro.base
        val api = OkConversasApi(clienteDoChat(), { atual }, AGENT)
        api.pessoas(CHAVE)
        atual = segundo.base
        api.pessoas(CHAVE)
        assertEquals(1, primeiro.requests.size)
        assertEquals(1, segundo.requests.size)
    }

    @Test
    fun `uploading a file sends the type, the encoded name, the exact length and every byte`() {
        val bytes = ByteArray(300_000).also { Random(7).nextBytes(it) }
        val server = server { Reply(201, """{"arquivo":$ARQUIVO}""".toByteArray()) }
        val result = api(server).subirArquivo(CHAVE, "Proposta ACME.pdf", "application/pdf", bytes.size.toLong()) {
            ByteArrayInputStream(bytes)
        } as Resposta.Ok
        assertEquals(ARQUIVO_ID, result.valor.id)
        val request = server.requests.single()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/arquivos", request.path)
        assertEquals("Bearer $CHAVE", request.header("Authorization"))
        assertEquals("application/pdf", request.header("Content-Type"))
        assertEquals("Proposta%20ACME.pdf", request.header("X-Arquivo-Nome"))
        assertEquals(bytes.size.toString(), request.header("Content-Length"))
        assertNull("o corpo não vai em pedaços", request.header("Transfer-Encoding"))
        assertArrayEquals(bytes, request.body)
    }

    @Test
    fun `the file name goes in UTF-8 percent-encoding, and only the letters, digits and four marks stay`() {
        val server = server { Reply(201, """{"arquivo":$ARQUIVO}""".toByteArray()) }
        val nomeCompleto = "Relatório +final (1).pdf"
        api(server).subirArquivo(CHAVE, nomeCompleto, "application/pdf", 1) { ByteArrayInputStream(ByteArray(1)) }
        val nome = server.requests.single().header("X-Arquivo-Nome")!!
        assertEquals("Relat%C3%B3rio%20%2Bfinal%20%281%29.pdf", nome)
    }

    @Test
    fun `the stream is opened again at every upload and closed after it`() {
        val bytes = ByteArray(20_000) { it.toByte() }
        val server = server { Reply(201, """{"arquivo":$ARQUIVO}""".toByteArray()) }
        val abertos = AtomicInteger()
        val fechados = AtomicInteger()
        val abrir = {
            abertos.incrementAndGet()
            object : ByteArrayInputStream(bytes) {
                override fun close() {
                    fechados.incrementAndGet()
                    super.close()
                }
            }
        }
        val api = api(server)
        repeat(2) {
            val resposta = api.subirArquivo(CHAVE, "a.bin", "application/octet-stream", bytes.size.toLong(), abrir)
            assertTrue(resposta is Resposta.Ok)
        }
        assertEquals(2, abertos.get())
        assertEquals(2, fechados.get())
        assertEquals(2, server.requests.size)
        assertTrue(server.requests.all { it.body.contentEquals(bytes) })
    }

    @Test
    fun `a 401 key answer in the middle of the upload body is the key refusal`() {
        val bytes = ByteArray(8 * 1024 * 1024).also { Random(3).nextBytes(it) }
        val tirado = server(lerCorpo = 1024) { Reply(401, """{"erro":"chave"}""".toByteArray()) }
        val result = api(tirado).subirArquivo(CHAVE, "grande.bin", "application/octet-stream", bytes.size.toLong()) {
            ByteArrayInputStream(bytes)
        }
        assertEquals(Resposta.Recusa(401, "chave"), result)
    }

    @Test
    fun `a 413 or a 429 on the upload are refusals with their codes`() {
        val grande = server { Reply(413, """{"erro":"grande"}""".toByteArray()) }
        assertEquals(
            Resposta.Recusa(413, "grande"),
            api(grande).subirArquivo(CHAVE, "a", "text/plain", 3) { ByteArrayInputStream(ByteArray(3)) },
        )
        val limite = server { Reply(429, """{"erro":"limite","esperarSegundos":12}""".toByteArray()) }
        assertEquals(
            Resposta.Recusa(429, "limite", 12),
            api(limite).subirArquivo(CHAVE, "a", "text/plain", 3) { ByteArrayInputStream(ByteArray(3)) },
        )
    }

    @Test
    fun `a file longer than the told length fails before the body is complete, and never goes cut`() {
        val server = server { Reply(201, """{"arquivo":$ARQUIVO}""".toByteArray()) }
        // Um bloco e meio, dois blocos certos (o último pedaço é um bloco inteiro) e um byte só, cada um com um byte a
        // mais; e um fluxo que entrega um byte por vez.
        for (tamanho in listOf(12_288, 16_384, 1)) {
            val longo = api(server).subirArquivo(CHAVE, "a.bin", "application/octet-stream", tamanho.toLong()) {
                ByteArrayInputStream(ByteArray(tamanho + 1) { it.toByte() })
            }
            assertEquals(Resposta.SemRede, longo)
        }
        val aosPoucos = api(server).subirArquivo(CHAVE, "a.bin", "application/octet-stream", 3_000) {
            object : ByteArrayInputStream(ByteArray(3_001)) {
                override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(len, 1))
            }
        }
        assertEquals(Resposta.SemRede, aosPoucos)
        // O servidor nunca recebeu um corpo inteiro (o do tamanho que o pedido disse).
        assertTrue(server.requests.none { it.body.size.toString() == it.header("Content-Length") })
        // Do tamanho certo, ele sobe inteiro.
        val certo = ByteArray(16_384) { it.toByte() }
        assertTrue(api(server).subirArquivo(CHAVE, "a.bin", "application/octet-stream", 16_384) {
            ByteArrayInputStream(certo)
        } is Resposta.Ok)
        assertTrue(server.requests.any { it.body.contentEquals(certo) })
    }

    @Test
    fun `an upload whose file cannot be opened or ends short is no network`() {
        val server = server { Reply(201, """{"arquivo":$ARQUIVO}""".toByteArray()) }
        val semArquivo = api(server).subirArquivo(CHAVE, "a", "text/plain", 3) { throw IOException("sumiu") }
        assertEquals(Resposta.SemRede, semArquivo)
        val curto = api(server).subirArquivo(CHAVE, "a", "text/plain", 50) { ByteArrayInputStream(ByteArray(3)) }
        assertEquals(Resposta.SemRede, curto)
    }

    @Test
    fun `the thumbnail is a PUT of the JPEG bytes`() {
        val jpeg = ByteArray(5000) { (it * 7).toByte() }
        val server = server { Reply(204) }
        assertEquals(Resposta.Ok(Unit), api(server).subirMiniatura(CHAVE, ARQUIVO_ID, jpeg))
        val request = server.requests.single()
        assertEquals("PUT", request.method)
        assertEquals("/api/v1/arquivos/$ARQUIVO_ID/miniatura", request.path)
        assertEquals("image/jpeg", request.header("Content-Type"))
        assertArrayEquals(jpeg, request.body)
    }

    @Test
    fun `downloading a file writes the bytes in the destination and leaves no partial file`() {
        val bytes = ByteArray(200_000).also { Random(11).nextBytes(it) }
        val server = server { Reply(200, bytes) }
        val destino = File(pasta(), "baixado.bin")
        assertEquals(Resposta.Ok(Unit), api(server).baixarArquivo(CHAVE, ARQUIVO_ID, destino))
        val request = server.requests.single()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/arquivos/$ARQUIVO_ID", request.path)
        assertEquals("Bearer $CHAVE", request.header("Authorization"))
        assertArrayEquals(bytes, destino.readBytes())
        assertEquals(listOf("baixado.bin"), destino.parentFile!!.list()!!.toList())
    }

    @Test
    fun `downloading a thumbnail is a GET of the thumbnail path`() {
        val server = server { Reply(200, byteArrayOf(1, 2, 3)) }
        val destino = File(pasta(), "mini.jpg")
        assertEquals(Resposta.Ok(Unit), api(server).baixarMiniatura(CHAVE, ARQUIVO_ID, destino))
        assertEquals("/api/v1/arquivos/$ARQUIVO_ID/miniatura", server.requests.single().path)
        assertArrayEquals(byteArrayOf(1, 2, 3), destino.readBytes())
    }

    @Test
    fun `an expired file is a 410 with no destination and no partial file`() {
        val server = server { Reply(410, """{"erro":"expirado"}""".toByteArray()) }
        val pasta = pasta()
        val destino = File(pasta, "baixado.bin")
        assertEquals(Resposta.Recusa(410, "expirado"), api(server).baixarArquivo(CHAVE, ARQUIVO_ID, destino))
        assertFalse(destino.exists())
        assertFalse(File(pasta, "baixado.bin.parcial").exists())
        assertEquals(emptyList<String>(), pasta.list()!!.toList())
    }

    @Test
    fun `a download that drops in the middle leaves neither the destination nor the partial file`() {
        val server = server { Reply(200, ByteArray(100_000) { 1 }, cortarEm = 30_000) }
        val pasta = pasta()
        val destino = File(pasta, "baixado.bin")
        assertEquals(Resposta.SemRede, api(server).baixarArquivo(CHAVE, ARQUIVO_ID, destino))
        assertEquals(emptyList<String>(), pasta.list()!!.toList())
    }

    @Test
    fun `a download over an existing file replaces it whole, and a failure keeps the old one`() {
        val pasta = pasta()
        val destino = File(pasta, "baixado.bin").also { it.writeBytes(byteArrayOf(9, 9)) }
        val ok = server { Reply(200, byteArrayOf(1, 2, 3, 4)) }
        assertEquals(Resposta.Ok(Unit), api(ok).baixarArquivo(CHAVE, ARQUIVO_ID, destino))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), destino.readBytes())
        val cai = server { Reply(200, ByteArray(100_000), cortarEm = 10) }
        assertEquals(Resposta.SemRede, api(cai).baixarArquivo(CHAVE, ARQUIVO_ID, destino))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), destino.readBytes())
        assertEquals(listOf("baixado.bin"), pasta.list()!!.toList())
    }

    private fun JSONObject.chaves(): Set<String> = keys().asSequence().toSet()

    // O pedido que o servidor recebeu.
    private class Request(
        val method: String,
        val path: String,
        val query: String?,
        val headers: Map<String, String>,
        val body: ByteArray,
    ) {
        fun header(name: String): String? = headers[name.lowercase()]
        val bodyText: String get() = String(body, Charsets.UTF_8)
    }

    // A resposta do servidor; [hold] a segura até o servidor fechar; [cortarEm] manda só esses bytes do corpo e corta.
    private class Reply(
        val status: Int,
        val body: ByteArray = ByteArray(0),
        val location: String? = null,
        val hold: Boolean = false,
        val cortarEm: Int? = null,
    )

    /** Um servidor HTTP do JDK em 127.0.0.1, numa porta livre; lê até [lerCorpo] bytes do corpo e guarda os pedidos. */
    private class TestServer(private val lerCorpo: Int, private val handler: (Request) -> Reply) {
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
            try {
                exchange.use {
                    val headers = it.requestHeaders.entries.associate { (nome, vs) -> nome.lowercase() to vs.first() }
                    val body = it.requestBody.readNBytes(lerCorpo)
                    val request = Request(it.requestMethod, it.requestURI.path, it.requestURI.rawQuery, headers, body)
                    val reply = handler(request)
                    requests += request
                    if (reply.hold) release.await(10, TimeUnit.SECONDS)
                    reply.location?.let { location -> it.responseHeaders.add("Location", location) }
                    if (reply.body.isEmpty()) {
                        it.sendResponseHeaders(reply.status, -1)
                    } else {
                        it.sendResponseHeaders(reply.status, reply.body.size.toLong())
                        val quanto = reply.cortarEm ?: reply.body.size
                        it.responseBody.write(reply.body, 0, quanto)
                        it.responseBody.flush()
                    }
                }
            } catch (e: IOException) {
                // O corte de propósito (insufficient bytes written) e o cliente que fechou antes: nada a fazer.
            }
        }

        fun close() {
            release.countDown()
            server.stop(0)
        }
    }

    private companion object {
        const val AGENT = "Starsonic Phone Android/0.2.2"
        const val CHAVE = "chave-de-teste-0123456789abcdefghijklmnopqrstuvwxy"
        const val BILHETE = "bilhete-de-teste-0123456789abcdefghijklmnopqrstuv"
        const val ARQUIVO_ID = "9f1c0000000000000000000000000abc"
        const val ANA = """{"id":12,"ramal":"2003","nome":"Ana Souza","saiu":false}"""
        const val BRUNO = """{"id":13,"ramal":"2001","nome":"Bruno Lima","saiu":false}"""
        const val ARQUIVO = """{"id":"$ARQUIVO_ID","nome":"Proposta ACME.pdf","tipo":"application/pdf",
            "tamanho":1258291,"foto":false,"miniatura":false,"expirado":false}"""
        const val TEXTO = """{"id":123,"conversa":7,"autor":$ANA,"tipo":"texto","texto":"Bom dia","idLocal":"local-1",
            "criadaEm":1793790000000}"""
        const val DUPLA = """{"id":7,"tipo":"dupla","com":$ANA,"ultima":null,"naoLidas":0,"atualizadaEm":1}"""
        const val GRUPO = """{"id":8,"tipo":"grupo","nome":"Comercial","pessoas":5,"cuida":true,"ultima":null,
            "naoLidas":0,"atualizadaEm":2}"""
    }
}
