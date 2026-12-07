package br.com.starsonic.phone.agenda

import br.com.starsonic.phone.chat.ChatLink
import br.com.starsonic.phone.chat.ChatStore
import br.com.starsonic.phone.chat.Resposta
import br.com.starsonic.phone.chat.clienteDoChat
import br.com.starsonic.phone.core.Clock
import br.com.starsonic.phone.core.FakeClock
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A lista da empresa no celular com o relógio, a API e a ligação ao chat falsos, e o arquivo de verdade numa pasta
 * temporária. Só o teste do corpo que não é a lista usa a API de verdade, contra o servidor de mentira do
 * `mockwebserver3`.
 */
class AgendaDaEmpresaTest {
    private val clock = FakeClock(INICIO)
    private val api = FakeApi(clock)
    private val ligacao = FakeLigacao()
    private val pasta: File = Files.createTempDirectory("agenda-da-empresa").toFile()
    private val caminho = File(pasta, "lista-da-empresa.json")
    private val arquivo = ArquivoDaLista { caminho }
    private val notas = CopyOnWriteArrayList<String>()
    private val agenda = AgendaDaEmpresa(api, ligacao, arquivo, clock, NORMALIZAR) { notas += it }

    @After
    fun apagarAPasta() {
        pasta.deleteRecursively()
    }

    // O celular ligado ao chat com a [chave].
    private fun ligar(chave: String = CHAVE) {
        ligacao.ligacao = ChatLink(chave, "ACME", "2001\nBruno Lima", 12)
    }

    // A [lista] no arquivo, gravada para a ligação da [chave].
    private fun guardar(lista: ListaGuardada, chave: String = CHAVE) = arquivo.gravar(donaDa(chave), lista)

    // A lista no arquivo, lida para a ligação da [CHAVE] (só onde ela é a dona: a leitura com outra dona o apaga).
    private fun noDisco(): ListaGuardada? = arquivo.ler(donaDa(CHAVE))

    private fun comecar() {
        agenda.comecar()
        clock.advance()
    }

    private fun conferirAgora() {
        agenda.conferirAgora()
        clock.advance()
    }

    private fun voltarAoApp() {
        agenda.voltouAoApp()
        clock.advance()
    }

    private fun minutos(n: Int) = clock.advance(n * MINUTO)

    @Test
    fun `the stored list shows at start before the check answers`() {
        ligar()
        guardar(V1)
        var naHoraDoPedido: ListaGuardada? = null
        api.durante = { naHoraDoPedido = agenda.lista.value }
        api.resposta = Resposta.SemRede
        comecar()
        assertEquals(V1, naHoraDoPedido)
        assertEquals(V1, agenda.lista.value)
        assertEquals(listOf(CHAVE to "v1"), api.pedidos)
    }

    @Test
    fun `a 200 keeps the list in memory and on disk`() {
        ligar()
        api.resposta = nova(V2)
        comecar()
        assertEquals(listOf(CHAVE to null), api.pedidos)
        assertEquals(V2, agenda.lista.value)
        assertEquals(V2, noDisco())
        assertEquals(listOf("lista da empresa: 3 contatos"), notas)
    }

    private fun avisar(versao: String) {
        agenda.avisoDoServidor(versao)
        clock.advance()
    }

    @Test
    fun avisoComAMesmaVersaoNaoPede() {
        ligar()
        guardar(V1)
        comecar()
        api.pedidos.clear()
        notas.clear()
        avisar("v1")
        assertTrue(api.pedidos.isEmpty())
        assertEquals(listOf("lista da empresa: aviso sem mudança"), notas)
        // Sem lista, o aviso vazio é a mesma versão.
        agenda.apagar()
        clock.advance()
        avisar("")
        assertTrue(api.pedidos.isEmpty())
    }

    @Test
    fun avisoComOutraVersaoConfere() {
        ligar()
        guardar(V1)
        comecar()
        api.pedidos.clear()
        api.resposta = nova(V2)
        avisar("v2")
        assertEquals(listOf(CHAVE to "v1"), api.pedidos)
        assertEquals(V2, agenda.lista.value)
        assertEquals(V2, noDisco())
    }

    @Test
    fun avisoComVersaoVaziaTiraALista() {
        ligar()
        guardar(V1)
        comecar()
        api.pedidos.clear()
        api.resposta = nova(ListaGuardada("", 0, emptyList()))
        avisar("")
        assertEquals(listOf(CHAVE to "v1"), api.pedidos)
        assertNull(agenda.lista.value)
        assertFalse(caminho.exists())
    }

    @Test
    fun avisoSemLigacaoNaoPede() {
        avisar("v2")
        assertTrue(api.pedidos.isEmpty())
        assertNull(agenda.lista.value)
    }

    @Test
    fun `a 304 keeps the list and the request carried its version`() {
        ligar()
        guardar(V1)
        api.resposta = semMudanca()
        comecar()
        assertEquals(listOf(CHAVE to "v1"), api.pedidos)
        assertEquals(V1, agenda.lista.value)
        assertEquals(V1, noDisco())
        assertEquals(listOf("lista da empresa: sem mudança"), notas)
        // A lista da memória vale para a conferência seguinte, com a mesma versão.
        conferirAgora()
        assertEquals(listOf(CHAVE to "v1", CHAVE to "v1"), api.pedidos)
    }

    @Test
    fun `an empty version means no list and deletes the file`() {
        ligar()
        guardar(V1)
        api.resposta = nova(ListaGuardada("", 0, emptyList()))
        comecar()
        assertNull(agenda.lista.value)
        assertFalse(caminho.exists())
        // Sem lista, o pedido seguinte vai sem versão.
        conferirAgora()
        assertEquals(listOf(CHAVE to "v1", CHAVE to null), api.pedidos)
        assertEquals(List(2) { "lista da empresa: a empresa não tem lista" }, notas)
    }

    @Test
    fun `a 401 key removes the list and the link when the link is still the same`() {
        ligar()
        guardar(V1)
        api.resposta = Resposta.Recusa(401, "chave")
        comecar()
        assertNull(agenda.lista.value)
        assertFalse(caminho.exists())
        assertNull(ligacao.load())
        assertEquals(listOf("lista da empresa: apagada"), notas)
        // Uma ligação nova, feita durante o pedido, fica: só a lista da chave recusada sai.
        ligar()
        guardar(V1)
        api.durante = { ligar(OUTRA_CHAVE) }
        conferirAgora()
        assertNull(agenda.lista.value)
        assertFalse(caminho.exists())
        assertEquals(OUTRA_CHAVE, ligacao.load()?.chave)
    }

    @Test
    fun `network errors keep the list`() {
        ligar()
        guardar(V1)
        val falhas = listOf(Resposta.SemRede, Resposta.Recusa(500, ""), Resposta.Recusa(429, "limite", 30))
        for (falha in falhas) {
            api.resposta = falha
            conferirAgora()
            assertEquals("$falha", V1, agenda.lista.value)
            assertEquals("$falha", V1, noDisco())
        }
        assertEquals(List(3) { CHAVE to "v1" }, api.pedidos)
        assertNotNull(ligacao.load())
        val esperadas = listOf(
            "lista da empresa: sem resposta",
            "lista da empresa: recusada (500)",
            "lista da empresa: recusada (429)",
        )
        assertEquals(esperadas, notas)
    }

    @Test
    fun `a 404 from a chat server without the list keeps no list and asks again only on schedule`() {
        ligar()
        api.resposta = Resposta.Recusa(404, "naoEncontrado")
        comecar()
        assertEquals(1, api.pedidos.size)
        assertNull(agenda.lista.value)
        assertFalse(caminho.exists())
        minutos(59)
        assertEquals(1, api.pedidos.size)
        minutos(1)
        assertEquals(2, api.pedidos.size)
        assertNotNull(ligacao.load())
        // Com uma lista guardada, o 404 a deixa como está.
        guardar(V1)
        conferirAgora()
        assertEquals(V1, agenda.lista.value)
        assertEquals(V1, noDisco())
    }

    @Test
    fun `a body that is not the list keeps the list there was`() {
        val servidor = MockWebServer()
        servidor.start()
        try {
            val deVerdade = OkListaApi(clienteDoChat(), { servidor.url("/").toString().trimEnd('/') }, AGENTE)
            val comAApiDeVerdade = AgendaDaEmpresa(deVerdade, ligacao, arquivo, clock, NORMALIZAR) { notas += it }
            ligar()
            guardar(V1)
            val corpos = listOf(
                """{"versao":"v2","lidaEm":1793790900000,"contatos":[{"nome":"Helena Costa","numero":"11911112222"}""",
                """{"outra":1}""",
                muitosContatos(10_001),
            )
            for (corpo in corpos) {
                servidor.enqueue(MockResponse.Builder().code(200).body(corpo).build())
                comAApiDeVerdade.conferirAgora()
                clock.advance()
                assertEquals(V1, comAApiDeVerdade.lista.value)
                assertEquals(V1, noDisco())
                assertEquals("\"v1\"", servidor.takeRequest(5, TimeUnit.SECONDS)!!.headers["If-None-Match"])
            }
            assertEquals(List(3) { "lista da empresa: sem resposta" }, notas)
        } finally {
            servidor.close()
        }
    }

    @Test
    fun `without the link there is no request and no list`() {
        guardar(V1)   // o arquivo de uma ligação que saiu
        comecar()
        assertTrue(api.pedidos.isEmpty())
        assertNull(agenda.lista.value)
        assertFalse(caminho.exists())
        voltarAoApp()
        conferirAgora()
        minutos(120)
        assertTrue(api.pedidos.isEmpty())
    }

    @Test
    fun `a list stored for another link is not shown and its file is deleted`() {
        ligar()
        guardar(V1, chave = OUTRA_CHAVE)
        var naHoraDoPedido: ListaGuardada? = V1
        var arquivoNaHoraDoPedido = true
        api.durante = {
            naHoraDoPedido = agenda.lista.value
            arquivoNaHoraDoPedido = caminho.exists()
        }
        api.resposta = Resposta.SemRede
        comecar()
        assertNull(naHoraDoPedido)
        assertFalse(arquivoNaHoraDoPedido)
        assertEquals(listOf(CHAVE to null), api.pedidos)
        assertNull(agenda.lista.value)
        assertFalse(caminho.exists())
        // Nem a lista da memória, quando outra ligação é gravada por cima da que a recebeu.
        api.resposta = nova(V2)
        conferirAgora()
        assertEquals(V2, agenda.lista.value)
        ligar(OUTRA_CHAVE)
        naHoraDoPedido = V2
        api.resposta = Resposta.SemRede
        conferirAgora()
        assertNull(naHoraDoPedido)
        assertEquals(OUTRA_CHAVE to null, api.pedidos.last())
        assertNull(agenda.lista.value)
        assertFalse(caminho.exists())
    }

    @Test
    fun `the service checks every hour and stops with parar`() {
        ligar()
        comecar()
        minutos(60)
        minutos(60)
        assertEquals(listOf(0L, 60L, 120L), api.horas.map { (it - INICIO) / MINUTO })
        agenda.parar()
        minutos(600)
        assertEquals(3, api.pedidos.size)
    }

    @Test
    fun `back to the app checks only after 15 minutes`() {
        ligar()
        api.resposta = Resposta.SemRede   // a conferência que falhou também conta
        voltarAoApp()
        assertEquals(1, api.pedidos.size)
        minutos(14)
        voltarAoApp()
        assertEquals(1, api.pedidos.size)
        minutos(1)
        voltarAoApp()
        assertEquals(2, api.pedidos.size)
    }

    @Test
    fun `conferirAgora checks at once`() {
        ligar()
        conferirAgora()
        minutos(1)
        conferirAgora()
        assertEquals(listOf(0L, 1L), api.horas.map { (it - INICIO) / MINUTO })
    }

    @Test
    fun `a check in flight when the link leaves never brings the list back`() {
        ligar()
        guardar(V1)
        api.resposta = nova(V2)
        // A ligação sai durante o pedido, e a resposta 200 chega depois.
        api.durante = {
            ligacao.clear()
            agenda.apagar()
        }
        comecar()
        assertNull(agenda.lista.value)
        assertFalse(caminho.exists())
        // A ligação sai logo depois de a conferência a ler de novo, antes de a resposta ser guardada.
        ligar()
        guardar(V1)
        api.durante = {
            ligacao.depoisDeLer = {
                ligacao.clear()
                agenda.apagar()
            }
        }
        conferirAgora()
        assertNull(agenda.lista.value)
        assertFalse(caminho.exists())
        assertEquals(2, api.pedidos.size)
    }

    @Test
    fun `a check in flight when another link is saved over it never keeps the old link's list`() {
        // O ChatLinker.ligar grava a ligação nova por cima da antiga, sem o clear(). No app, esse save() com outra
        // chave já tira a lista (o LigacaoComALista chama o apagar()); a ligação falsa daqui não chama, e o teste
        // mostra que a leitura da ligação antes de guardar a resposta, sozinha, já segura a lista da ligação antiga.
        ligar()
        api.resposta = nova(V1)   // a lista da empresa da ligação antiga
        api.durante = { ligacao.save(ChatLink(OUTRA_CHAVE, "Beta", null)) }
        conferirAgora()
        assertNull(agenda.lista.value)
        assertFalse(caminho.exists())
        assertEquals(OUTRA_CHAVE, ligacao.load()?.chave)
        // A conferência seguinte, já com a ligação nova, pede sem versão.
        api.durante = {}
        api.resposta = Resposta.SemRede
        conferirAgora()
        assertEquals(listOf(CHAVE to null, OUTRA_CHAVE to null), api.pedidos)
    }

    @Test
    fun `a list of another link leaves before the request and does not come back on a failure`() {
        // A lista da ligação A, na memória e no disco.
        ligar()
        guardar(V1)
        conferirAgora()
        assertEquals(V1, agenda.lista.value)
        // A ligação B é gravada por cima da A, sem o clear() (como no ChatLinker.ligar).
        ligacao.save(ChatLink(OUTRA_CHAVE, "Beta", null))
        var naHoraDoPedido: ListaGuardada? = null
        var arquivoNaHoraDoPedido = false
        api.durante = {
            naHoraDoPedido = agenda.lista.value
            arquivoNaHoraDoPedido = caminho.exists()
        }
        for (falha in listOf(Resposta.SemRede, Resposta.Recusa(500, ""), Resposta.Recusa(404, "naoEncontrado"))) {
            naHoraDoPedido = V1
            arquivoNaHoraDoPedido = true
            api.resposta = falha
            conferirAgora()
            assertNull("$falha", naHoraDoPedido)
            assertFalse("$falha", arquivoNaHoraDoPedido)
            assertNull("$falha", agenda.lista.value)
            assertFalse("$falha", caminho.exists())
        }
        assertEquals(listOf(CHAVE to "v1") + List(3) { OUTRA_CHAVE to null }, api.pedidos)
    }

    @Test
    fun `a list of a link replaced during a check leaves when the answer comes, whatever it is`() {
        val respostas = listOf(
            Resposta.SemRede,
            Resposta.Recusa(500, ""),
            Resposta.Recusa(404, "naoEncontrado"),
            Resposta.Recusa(401, "chave"),
            semMudanca(),
            nova(V2),
        )
        for (resposta in respostas) {
            // A lista da ligação A, na memória e no disco.
            ligar()
            guardar(V1)
            api.durante = {}
            api.resposta = semMudanca()
            conferirAgora()
            assertEquals("$resposta", V1, agenda.lista.value)
            // A ligação B é gravada por cima da A durante o pedido, sem o clear(); a resposta chega depois.
            api.durante = { ligacao.save(ChatLink(OUTRA_CHAVE, "Beta", null)) }
            api.resposta = resposta
            conferirAgora()
            assertNull("$resposta", agenda.lista.value)
            assertFalse("$resposta", caminho.exists())
            assertEquals("$resposta", OUTRA_CHAVE, ligacao.load()?.chave)
        }
        // A conferência seguinte, com a ligação B, pede sem versão.
        api.durante = {}
        api.resposta = Resposta.SemRede
        conferirAgora()
        assertEquals(OUTRA_CHAVE to null, api.pedidos.last())
        assertNull(agenda.lista.value)
    }

    @Test
    fun `apagar empties the memory at once, from any thread`() {
        ligar()
        guardar(V1)
        comecar()
        assertEquals(V1, agenda.lista.value)
        val outra = Thread { agenda.apagar() }
        outra.start()
        outra.join()
        assertNull(agenda.lista.value)   // na hora, sem o relógio andar
        assertTrue(caminho.exists())     // o disco fica para a thread do relógio
        clock.advance()
        assertFalse(caminho.exists())
        assertEquals("lista da empresa: apagada", notas.last())
    }

    @Test
    fun `the notes never carry a name, a number or the key`() {
        ligar()
        val respostas = listOf(
            nova(V2),
            semMudanca(),
            Resposta.SemRede,
            Resposta.Recusa(404, "naoEncontrado"),
            nova(ListaGuardada("", 0, emptyList())),
            nova(V1),
            Resposta.Recusa(401, "chave"),
        )
        for (resposta in respostas) {
            api.resposta = resposta
            conferirAgora()
        }
        val esperadas = listOf(
            "lista da empresa: 3 contatos",
            "lista da empresa: sem mudança",
            "lista da empresa: sem resposta",
            "lista da empresa: recusada (404)",
            "lista da empresa: a empresa não tem lista",
            "lista da empresa: 2 contatos",
            "lista da empresa: apagada",
        )
        assertEquals(esperadas, notas)
        val dados = (V1.contatos + V2.contatos).flatMap { listOf(it.nome, it.numero, it.obs) }
        val segredos = dados.filter { it.isNotEmpty() }
        for (nota in notas) {
            for (segredo in segredos + CHAVE + donaDa(CHAVE)) assertFalse("$segredo em $nota", nota.contains(segredo))
        }
    }

    /** A API falsa: anota cada pedido (a chave e a versão) e a hora dele, e responde a [resposta]. */
    private class FakeApi(private val clock: Clock) : ListaApi {
        val pedidos = mutableListOf<Pair<String, String?>>()
        val horas = mutableListOf<Long>()
        var resposta: Resposta<ListaConferida> = semMudanca()

        // O que acontece enquanto o pedido está no servidor.
        var durante: () -> Unit = {}

        override fun buscar(chave: String, versao: String?): Resposta<ListaConferida> {
            pedidos += chave to versao
            horas += clock.nowMillis()
            durante()
            return resposta
        }
    }

    /**
     * A ligação gravada, na memória. O [depoisDeLer] roda uma vez, na leitura seguinte: depois de ela pegar a ligação e
     * antes de devolvê-la.
     */
    private class FakeLigacao : ChatStore {
        var ligacao: ChatLink? = null
        var depoisDeLer: (() -> Unit)? = null

        override fun load(): ChatLink? {
            val lida = ligacao
            depoisDeLer?.let {
                depoisDeLer = null
                it()
            }
            return lida
        }

        override fun save(link: ChatLink) {
            ligacao = link
        }

        override fun explicacaoVista(): Boolean = false

        override fun marcarExplicacaoVista() {}

        override fun desmarcarExplicacaoVista() {}

        override fun clear() {
            ligacao = null
        }
    }

    @Test
    fun `the names are built once per list`() {
        ligar()
        guardar(V1)
        api.resposta = semMudanca()
        comecar()
        val dosNomes = agenda.nomes
        assertNotNull(dosNomes)
        assertEquals("Helena Costa", dosNomes?.nomeDe("11911112222"))
        assertSame(dosNomes, agenda.nomes)
        conferirAgora()   // a mesma lista de novo (o 304): os mesmos nomes
        assertSame(dosNomes, agenda.nomes)
        api.resposta = nova(V2)
        conferirAgora()
        val novos = agenda.nomes
        assertNotSame(dosNomes, novos)
        assertEquals("Carla Dias", novos?.nomeDe("1134567890"))
        agenda.apagar()
        assertNull(agenda.nomes)
        assertNull(agenda.lista.value)
    }

    @Test
    fun `the names follow the list when the link leaves or changes owner`() {
        ligar()
        guardar(V1)
        api.resposta = Resposta.SemRede
        comecar()
        assertNotNull(agenda.nomes)
        ligar(OUTRA_CHAVE)   // outra ligação gravada por cima, sem o clear()
        conferirAgora()
        assertNull(agenda.lista.value)
        assertNull(agenda.nomes)
    }

    @Test
    fun `a 304 with the time of a newer read changes the time and keeps the same list and names`() {
        ligar()
        guardar(V1)
        api.resposta = semMudanca()   // um 304 sem a hora: fica a da lista
        comecar()
        val lista = agenda.lista.value
        val nomes = agenda.nomes
        assertEquals(V1.lidaEm, agenda.lidaEm.value)
        // O servidor leu a planilha de novo, e ela não mudou: o 304 traz a hora dessa leitura.
        val depois = V1.lidaEm + 15 * MINUTO
        api.resposta = semMudanca(depois)
        conferirAgora()
        assertEquals(depois, agenda.lidaEm.value)
        assertSame(lista, agenda.lista.value)
        assertSame(nomes, agenda.nomes)
        assertEquals(V1, noDisco())   // o arquivo fica como estava
        // Na conferência seguinte, a hora nova fica enquanto o servidor responde, e o pedido leva a mesma versão.
        var naHoraDoPedido: Long? = null
        api.durante = { naHoraDoPedido = agenda.lidaEm.value }
        api.resposta = semMudanca()
        conferirAgora()
        assertEquals(depois, naHoraDoPedido)
        assertEquals(depois, agenda.lidaEm.value)
        assertEquals(List(3) { CHAVE to "v1" }, api.pedidos)
        // Depois de reiniciar, vale a hora do arquivo (a da lista) até a primeira conferência.
        val reiniciada = AgendaDaEmpresa(api, ligacao, arquivo, clock, NORMALIZAR) {}
        api.durante = { naHoraDoPedido = reiniciada.lidaEm.value }
        api.resposta = semMudanca(depois + MINUTO)
        reiniciada.comecar()
        clock.advance()
        assertEquals(V1.lidaEm, naHoraDoPedido)
        assertEquals(depois + MINUTO, reiniciada.lidaEm.value)
        // Uma lista nova traz a hora dela, e sem lista não há hora.
        api.durante = {}
        api.resposta = nova(V2)
        conferirAgora()
        assertEquals(V2.lidaEm, agenda.lidaEm.value)
        agenda.apagar()
        assertNull(agenda.lidaEm.value)
    }

    @Test
    fun `whoever sees the list change already sees its names and its time`() {
        ligar()
        guardar(V1)
        comecar()
        // Quem acompanha a lista (como as telas) lê os nomes e a hora quando ela muda, na thread de quem a muda.
        val vistos = mutableListOf<String>()
        val escopo = CoroutineScope(Dispatchers.Unconfined)
        escopo.launch {
            agenda.lista.collect { lista ->
                vistos += "${lista?.versao} ${agenda.nomes?.nomeDe("1134567890")} ${agenda.lidaEm.value}"
            }
        }
        try {
            api.resposta = nova(V2)
            conferirAgora()
            agenda.apagar()
        } finally {
            escopo.cancel()
        }
        assertEquals(listOf("v1 null ${V1.lidaEm}", "v2 Carla Dias ${V2.lidaEm}", "null null null"), vistos)
    }

    private companion object {
        val NORMALIZAR = { numero: String -> numero.filter { it !in " -()" } }
        const val INICIO = 1_793_790_000_000L
        const val MINUTO = 60_000L
        const val AGENTE = "Starsonic Phone Android/0.2.3"
        const val CHAVE = "chave-de-teste-0123456789abcdefghijklmnopqrstuvwxy"
        const val OUTRA_CHAVE = "chave-de-teste-outra-0123456789abcdefghijklmnopq"
        val HELENA = ContatoDaEmpresa("Helena Costa", "11911112222", "Financeiro")
        val IGOR = ContatoDaEmpresa("Igor Mendes", "11933334444", "")
        val CARLA = ContatoDaEmpresa("Carla Dias", "(11) 3456-7890", "Recepção")
        val V1 = ListaGuardada("v1", 1_793_790_000_000, listOf(HELENA, IGOR))
        val V2 = ListaGuardada("v2", 1_793_790_900_000, listOf(HELENA, IGOR, CARLA))
        val NOMES = listOf("Helena Costa", "Igor Mendes", "Carla Dias", "Bruno Lima", "Ana Souza")

        // As respostas que deram certo: o 200 com a [lista] e o 304, com a hora do Lista-Lida-Em quando ela vem.
        fun nova(lista: ListaGuardada): Resposta<ListaConferida> = Resposta.Ok(ListaConferida.Nova(lista))

        fun semMudanca(lidaEm: Long? = null): Resposta<ListaConferida> =
            Resposta.Ok(ListaConferida.SemMudanca(lidaEm))

        // A lista com [n] contatos inventados (os nomes de sempre, e números diferentes).
        fun muitosContatos(n: Int): String {
            val itens = (0 until n).joinToString(",") { i ->
                """{"nome":"${NOMES[i % NOMES.size]}","numero":"119${i.toString().padStart(8, '0')}"}"""
            }
            return """{"versao":"v2","lidaEm":1793790900000,"contatos":[$itens]}"""
        }
    }
}
