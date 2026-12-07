package br.com.starsonic.phone.agenda

import br.com.starsonic.phone.chat.Resposta
import br.com.starsonic.phone.chat.clienteDoChat
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** O cliente da lista da empresa (OkHttp) contra o servidor de mentira do `mockwebserver3`. */
class OkListaApiTest {
    private val servidor = MockWebServer()

    @Before
    fun ligar() {
        servidor.start()
    }

    @After
    fun desligar() {
        servidor.close()
    }

    private fun base(): String = servidor.url("/").toString().trimEnd('/')

    private fun api(base: String = base()) = OkListaApi(clienteDoChat(), { base }, AGENTE)

    // A próxima resposta do servidor, com o [corpo] e o cabeçalho Lista-Lida-Em ([lidaEm]), quando vêm.
    private fun responder(status: Int, corpo: String? = null, lidaEm: String? = null) {
        val resposta = MockResponse.Builder().code(status)
        if (corpo != null) resposta.body(corpo)
        if (lidaEm != null) resposta.addHeader("Lista-Lida-Em", lidaEm)
        servidor.enqueue(resposta.build())
    }

    // A lista de um 200.
    private fun listaDo(resposta: Resposta<ListaConferida>): ListaGuardada =
        ((resposta as Resposta.Ok).valor as ListaConferida.Nova).lista

    private fun responderEmGzip(corpo: String) {
        val compactado = ByteArrayOutputStream()
        GZIPOutputStream(compactado).use { it.write(corpo.toByteArray(Charsets.UTF_8)) }
        servidor.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Encoding", "gzip")
                .body(Buffer().write(compactado.toByteArray()))
                .build(),
        )
    }

    private fun pedido(): RecordedRequest = servidor.takeRequest(5, TimeUnit.SECONDS)!!

    @Test
    fun `the request is a GET of the company contacts with the key, the user agent and the version`() {
        responder(304)
        api().buscar(CHAVE, "0123456789abcdef0123456789abcdef")
        val pedido = pedido()
        assertEquals("GET", pedido.method)
        assertEquals("/api/v1/empresa/contatos", pedido.target)
        assertEquals("Bearer $CHAVE", pedido.headers["Authorization"])
        assertEquals(AGENTE, pedido.headers["User-Agent"])
        assertEquals("\"0123456789abcdef0123456789abcdef\"", pedido.headers["If-None-Match"])
    }

    @Test
    fun `the version goes only when there is one`() {
        responder(200, SEM_LISTA)
        responder(200, SEM_LISTA)
        api().buscar(CHAVE, null)
        api().buscar(CHAVE, "")
        assertNull(pedido().headers["If-None-Match"])
        assertNull(pedido().headers["If-None-Match"])
    }

    @Test
    fun `the 200 gives the contacts in order, with the missing obs as empty`() {
        responder(200, """{"versao":"$VERSAO","lidaEm":1793790000000,"contatos":[$HELENA,$IGOR]}""")
        val esperada = ListaGuardada(
            VERSAO,
            1_793_790_000_000,
            listOf(
                ContatoDaEmpresa("Helena Costa", "11911112222", "Financeiro"),
                ContatoDaEmpresa("Igor Mendes", "11933334444", ""),
            ),
        )
        assertEquals(Resposta.Ok(ListaConferida.Nova(esperada)), api().buscar(CHAVE, null))
    }

    @Test
    fun `the 200 of a company without a list gives the empty version`() {
        responder(200, SEM_LISTA)
        assertEquals(Resposta.Ok(ListaConferida.Nova(ListaGuardada("", 0, emptyList()))), api().buscar(CHAVE, null))
    }

    @Test
    fun `the 304 is the list without a change, with the time of the last read from the header`() {
        responder(304, lidaEm = "1793790900000")
        assertEquals(Resposta.Ok(ListaConferida.SemMudanca(1_793_790_900_000)), api().buscar(CHAVE, VERSAO))
        // Sem o cabeçalho, ou com um que não é uma hora, o 304 vem sem a hora.
        for (valor in listOf(null, "ontem", "0", "-5")) {
            responder(304, lidaEm = valor)
            assertEquals("$valor", Resposta.Ok(ListaConferida.SemMudanca(null)), api().buscar(CHAVE, VERSAO))
        }
    }

    @Test
    fun `the refusals bring the status and the error code`() {
        responder(401, """{"erro":"chave"}""")
        assertEquals(Resposta.Recusa(401, "chave"), api().buscar(CHAVE, VERSAO))
        responder(404, """{"erro":"naoEncontrado"}""")
        assertEquals(Resposta.Recusa(404, "naoEncontrado"), api().buscar(CHAVE, VERSAO))
        responder(500)
        assertEquals(Resposta.Recusa(500, ""), api().buscar(CHAVE, VERSAO))
    }

    @Test
    fun `a body that is not the list is no network`() {
        val corpos = listOf(
            """{"versao":"$VERSAO","lidaEm":1793790000000,"contatos":[$HELENA""",   // cortado
            """{"outra":1}""",
            muitosContatos(MAX + 1),
            """{"versao":7,"lidaEm":1793790000000,"contatos":[]}""",
            """{"versao":"$VERSAO","lidaEm":"ontem","contatos":[]}""",
            """{"versao":"$VERSAO","lidaEm":1793790000000,"contatos":{}}""",
            "[]",
            "",
        )
        for (corpo in corpos) {
            responder(200, corpo)
            assertEquals(corpo.take(60), Resposta.SemRede, api().buscar(CHAVE, null))
        }
    }

    @Test
    fun `a list of exactly 10 000 contacts is read`() {
        responder(200, muitosContatos(MAX))
        val lista = listaDo(api().buscar(CHAVE, null))
        assertEquals(MAX, lista.contatos.size)
        assertEquals(ContatoDaEmpresa("Helena Costa", "11900000000", ""), lista.contatos.first())
    }

    @Test
    fun `an item without the name or the number stays out and the rest counts`() {
        val itens = listOf(
            HELENA,
            """{"numero":"11955556666"}""",
            """{"nome":"Bruno Lima"}""",
            """{"nome":"","numero":"11955556666"}""",
            """{"nome":"Bruno Lima","numero":null}""",
            """{"nome":"Bruno Lima","numero":11955556666}""",
            "\"Ana Souza\"",
            IGOR,
        )
        responder(200, """{"versao":"$VERSAO","lidaEm":1,"contatos":[${itens.joinToString(",")}]}""")
        val lista = listaDo(api().buscar(CHAVE, null))
        assertEquals(listOf("Helena Costa", "Igor Mendes"), lista.contatos.map { it.nome })
    }

    // O servidor aceita o JSON dos contatos até 16 MiB, e o corpo tem a versão e o lidaEm em volta dele: o celular lê
    // 1 KiB a mais.
    @Test
    fun `a body of 16 MiB and 1 KiB is read, and one byte more is no network, also unzipped`() {
        responder(200, listaDoTamanho(LIMITE))
        val lida = listaDo(api().buscar(CHAVE, null))
        assertEquals(listOf("Helena Costa"), lida.contatos.map { it.nome })
        responder(200, listaDoTamanho(LIMITE + 1))
        assertEquals(Resposta.SemRede, api().buscar(CHAVE, null))
        // Compactado, o corpo é pequeno: o limite conta o que a OkHttp descompacta.
        responderEmGzip(listaDoTamanho(LIMITE + 1))
        assertEquals(Resposta.SemRede, api().buscar(CHAVE, null))
    }

    @Test
    fun `the gzip body is read, and the OkHttp asks for it`() {
        responderEmGzip("""{"versao":"$VERSAO","lidaEm":1793790000000,"contatos":[$HELENA,$IGOR]}""")
        val lista = listaDo(api().buscar(CHAVE, null))
        assertEquals(listOf("Helena Costa", "Igor Mendes"), lista.contatos.map { it.nome })
        assertEquals("gzip", pedido().headers["Accept-Encoding"])
    }

    @Test
    fun `no network is a closed port or an address that is not valid`() {
        val fechada = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { "http://127.0.0.1:${it.localPort}" }
        assertEquals(Resposta.SemRede, api(fechada).buscar(CHAVE, VERSAO))
        assertEquals(Resposta.SemRede, api("isto não é um endereço").buscar(CHAVE, VERSAO))
    }

    @Test
    fun `the text of a list shows only the version and the count`() {
        val lista = ListaGuardada(
            "v1",
            1_793_790_000_000,
            listOf(ContatoDaEmpresa("Helena Costa", "11911112222", "Financeiro")),
        )
        assertEquals("ListaGuardada(versao=v1, contatos=1)", lista.toString())
        val texto = Resposta.Ok(ListaConferida.Nova(lista)).toString() + lista.contatos.single().toString()
        for (segredo in listOf("Helena", "Costa", "11911112222", "Financeiro")) {
            assertFalse("$segredo em $texto", texto.contains(segredo))
        }
    }

    private companion object {
        const val AGENTE = "Starsonic Phone Android/0.2.3"
        const val CHAVE = "chave-de-teste-0123456789abcdefghijklmnopqrstuvwxy"
        const val VERSAO = "0123456789abcdef0123456789abcdef"
        const val SEM_LISTA = """{"versao":"","lidaEm":0,"contatos":[]}"""
        const val HELENA = """{"nome":"Helena Costa","numero":"11911112222","obs":"Financeiro"}"""
        const val IGOR = """{"nome":"Igor Mendes","numero":"11933334444"}"""
        const val MAX = 10_000
        const val LIMITE = 16 * 1024 * 1024 + 1024
        val NOMES = listOf("Helena Costa", "Igor Mendes", "Carla Dias", "Bruno Lima", "Ana Souza")

        // A lista com [n] contatos inventados (os nomes de sempre, e números diferentes).
        fun muitosContatos(n: Int): String {
            val itens = (0 until n).joinToString(",") { i ->
                """{"nome":"${NOMES[i % NOMES.size]}","numero":"119${i.toString().padStart(8, '0')}"}"""
            }
            return """{"versao":"$VERSAO","lidaEm":1793790000000,"contatos":[$itens]}"""
        }

        // Uma lista com um contato e um campo a mais, que a leitura deixa de lado, com [bytes] bytes ao todo.
        fun listaDoTamanho(bytes: Int): String {
            val comeco = """{"versao":"$VERSAO","lidaEm":1,"contatos":[$HELENA],"x":""""
            val fim = "\"}"
            return comeco + "a".repeat(bytes - comeco.length - fim.length) + fim
        }
    }
}
