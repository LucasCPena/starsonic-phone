package br.com.starsonic.phone.chat

import br.com.starsonic.phone.chat.Resposta.Ok
import br.com.starsonic.phone.chat.Resposta.Recusa
import br.com.starsonic.phone.chat.Resposta.SemRede
import br.com.starsonic.phone.data.Account
import br.com.starsonic.phone.data.AccountStore
import br.com.starsonic.phone.data.FakePreferences
import br.com.starsonic.phone.data.FakeSeal
import br.com.starsonic.phone.data.PreferencesAccountStore
import br.com.starsonic.phone.engine.Transport
import br.com.starsonic.phone.login.LoginViewModel
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A ligação do celular ao chat, com o [ChatApi] falso: o servidor de verdade nunca é chamado. */
class ChatLinkerTest {
    private class FakeApi : ChatApi {
        val chamadas = mutableListOf<String>()
        var aoLigar: Resposta<Ligacao> = Ok(Ligacao("chave-secreta-de-teste", "ACME Comércio Ltda"))
        var aoEntrar: Resposta<Long> = Ok(PESSOA)
        var codigoRecebido: String? = null
        var aparelhoRecebido: String? = null
        var aoLigarFaz: () -> Unit = {}

        @Volatile var entrarEsperaPor: CountDownLatch? = null
        val entrarComecou = CountDownLatch(1)

        override fun ligar(codigo: String, aparelho: String): Resposta<Ligacao> {
            chamadas += "ligar"
            codigoRecebido = codigo
            aparelhoRecebido = aparelho
            aoLigarFaz()
            return aoLigar
        }

        override fun entrar(chave: String, ramal: String, nome: String): Resposta<Long> {
            synchronized(chamadas) { chamadas += "entrar:$ramal:$nome" }
            entrarComecou.countDown()
            entrarEsperaPor?.await(10, TimeUnit.SECONDS)
            return aoEntrar
        }

        override fun localizacao(chave: String): Resposta<EstadoDoChat> = error("não usado")

        override fun mandar(chave: String, envio: Envio): Resposta<Unit> = error("não usado")
    }

    private val api = FakeApi()
    private val chatPrefs = FakePreferences()
    private val store = PreferencesChatStore(chatPrefs, FakeSeal())
    private val contaPrefs = FakePreferences()
    private val contas = PreferencesAccountStore(contaPrefs, FakeSeal())
    private val contasQueFalham = object : AccountStore by contas {
        var falha = false

        override fun save(account: Account) {
            if (falha) throw IOException("disco de teste")
            contas.save(account)
        }
    }
    private val linker = ChatLinker(api, store, contasQueFalham) { "Pixel de teste" }
    private val semNome = Account("sip.exemplo.com.br", Transport.UDP, "2001", "senha-de-teste")
    private val comNome = semNome.copy(nome = "Bruno Lima")

    @Test
    fun testLigarGuardaEEntra() {
        contas.save(comNome)
        val r = linker.ligar("  STAR-TEST-0001 ", null)
        assertEquals(ResultadoDaLigacao.Ligado("ACME Comércio Ltda"), r)
        assertEquals("STAR-TEST-0001", api.codigoRecebido)
        assertEquals("Pixel de teste", api.aparelhoRecebido)
        assertEquals(listOf("ligar", "entrar:2001:Bruno Lima"), api.chamadas)
        assertEquals(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", "2001\nBruno Lima", PESSOA), store.load())
    }

    @Test
    fun testEntradaGuardaAPessoaQueOServidorDevolveENaoUmaAntiga() {
        contas.save(comNome)
        store.save(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", "2001\nBruno Lima", PESSOA))
        // O servidor devolve outra pessoa (a anterior saiu do chat e o mesmo ramal virou uma pessoa nova).
        api.aoEntrar = Ok(77L)
        assertEquals(Entrada.Entrou, linker.entrarDeNovo())
        assertEquals(77L, store.load()?.pessoa)
        assertEquals(Entrada.JaEstava, linker.entrarSePreciso())
    }

    @Test
    fun testSemAPessoaEntraDeNovoMesmoComOMesmoRamalENome() {
        contas.save(comNome)
        // A ligação da 0.2.1: entrou como a conta, mas ninguém guardou o id da pessoa.
        store.save(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", "2001\nBruno Lima"))
        assertEquals(Entrada.Entrou, linker.entrarSePreciso())
        assertEquals(listOf("entrar:2001:Bruno Lima"), api.chamadas)
        assertEquals(PESSOA, store.load()?.pessoa)
        assertEquals(Entrada.JaEstava, linker.entrarSePreciso())
        assertEquals(1, api.chamadas.size)
    }

    @Test
    fun testComOMesmoRamalENomeEAPessoaJaEstava() {
        contas.save(comNome)
        store.save(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", "2001\nBruno Lima", PESSOA))
        assertEquals(Entrada.JaEstava, linker.entrarSePreciso())
        assertTrue(api.chamadas.isEmpty())
    }

    @Test
    fun testCodigoNuncaGuardado() {
        contas.save(comNome)
        linker.ligar("STAR-TEST-0001", null)
        val tudo = (chatPrefs.values.values + contaPrefs.values.values).map { it.toString() }
        assertFalse(tudo.any { it.contains("STAR-TEST-0001") })
    }

    @Test
    fun testCodigoErrado() {
        contas.save(comNome)
        api.aoLigar = Recusa(404, "codigo")
        assertEquals(ResultadoDaLigacao.Erro(ChatLinker.CODIGO_ERRADO), linker.ligar("X", null))
        assertNull(store.load())
        assertEquals(listOf("ligar"), api.chamadas)
    }

    @Test
    fun testTentativasDemais() {
        contas.save(comNome)
        api.aoLigar = Recusa(429, "tentativas")
        assertEquals(ResultadoDaLigacao.Erro(ChatLinker.TENTATIVAS), linker.ligar("X", null))
        assertNull(store.load())
    }

    @Test
    fun testSemRedeAoLigar() {
        contas.save(comNome)
        api.aoLigar = SemRede
        assertEquals(ResultadoDaLigacao.Erro(ChatLinker.SEM_REDE), linker.ligar("X", null))
        assertNull(store.load())
    }

    @Test
    fun testOutraFalhaAoLigarNaoLiga() {
        contas.save(comNome)
        for (recusa in listOf(Recusa(500, ""), Recusa(200, ""), Recusa(302, ""), Recusa(404, "outra"))) {
            api.aoLigar = recusa
            assertEquals(ResultadoDaLigacao.Erro(ChatLinker.NAO_LIGOU), linker.ligar("X", null))
        }
        assertNull(store.load())
    }

    @Test
    fun testContaSemNomePedeONome() {
        contas.save(semNome)
        assertEquals(ResultadoDaLigacao.Erro(ChatLinker.FALTA_O_NOME), linker.ligar("X", ""))
        assertEquals(ResultadoDaLigacao.Erro(ChatLinker.FALTA_O_NOME), linker.ligar("X", "   "))
        assertEquals(ResultadoDaLigacao.Erro(ChatLinker.FALTA_O_NOME), linker.ligar("X", null))
        assertTrue(api.chamadas.isEmpty())
        assertNull(store.load())
    }

    @Test
    fun testNomeQueFaltavaVaiParaAConta() {
        contas.save(semNome)
        val r = linker.ligar("X", "  Bruno Lima ")
        assertTrue(r is ResultadoDaLigacao.Ligado)
        assertEquals("Bruno Lima", contas.load()?.nome)
        assertEquals(listOf("ligar", "entrar:2001:Bruno Lima"), api.chamadas)
    }

    @Test
    fun testNomeQueFaltavaComOitentaEUmPontosDeCodigo() {
        contas.save(semNome)
        val longo = "😀".repeat(81)   // 81 pontos de código, 162 chars
        assertEquals(ResultadoDaLigacao.Erro(LoginViewModel.NOME_LONGO), linker.ligar("X", longo))
        assertEquals(ResultadoDaLigacao.Erro(LoginViewModel.NOME_LONGO), linker.ligar("X", "Bruno\nLima"))
        assertTrue(api.chamadas.isEmpty())
        assertNull(store.load())
        assertEquals("", contas.load()?.nome)
        val oitenta = "😀".repeat(80)
        assertTrue(linker.ligar("X", oitenta) is ResultadoDaLigacao.Ligado)
    }

    @Test
    fun testSemContaNaoLigaNemEntra() {
        assertEquals(ResultadoDaLigacao.Erro(ChatLinker.NAO_LIGOU), linker.ligar("X", "Bruno Lima"))
        assertEquals(Entrada.SemLigacao, linker.entrarSePreciso())
        assertTrue(api.chamadas.isEmpty())
    }

    @Test
    fun testEntrarFalhaDepoisDeLigarMantemALigacao() {
        contas.save(comNome)
        for (falha in listOf(SemRede, Recusa(500, ""), Recusa(429, "tentativas"))) {
            store.clear()
            api.aoEntrar = falha
            assertEquals(ResultadoDaLigacao.Ligado("ACME Comércio Ltda"), linker.ligar("X", null))
            assertEquals(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", null), store.load())
        }
        api.aoEntrar = Ok(PESSOA)
        assertEquals(Entrada.Entrou, linker.entrarSePreciso())
        assertEquals("2001\nBruno Lima", store.load()?.entrouComo)
    }

    @Test
    fun testEntrarRecusaChaveDepoisDeLigarEsquece() {
        contas.save(comNome)
        api.aoEntrar = Recusa(401, "chave")
        assertEquals(ResultadoDaLigacao.Erro(ChatLinker.NAO_LIGOU), linker.ligar("X", null))
        assertNull(store.load())
    }

    @Test
    fun testContaMudouEntraDeNovo() {
        contas.save(comNome)
        store.save(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", "2001\nBruno Lima", PESSOA))
        assertEquals(Entrada.JaEstava, linker.entrarSePreciso())
        assertTrue(api.chamadas.isEmpty())
        contas.save(comNome.copy(ramal = "2003"))
        assertEquals(Entrada.Entrou, linker.entrarSePreciso())
        assertEquals(Entrada.JaEstava, linker.entrarSePreciso())
        assertEquals(listOf("entrar:2003:Bruno Lima"), api.chamadas)
        assertEquals("2003\nBruno Lima", store.load()?.entrouComo)
    }

    @Test
    fun testOutroRamalTiraAMarcaDaExplicacao() {
        contas.save(comNome)
        store.save(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", "2001\nBruno Lima", PESSOA))
        store.marcarExplicacaoVista()
        // O mesmo ramal entra de novo (o nome mudou, ou o servidor esqueceu a pessoa): a marca fica.
        contas.save(comNome.copy(nome = "Bruno L. Lima"))
        assertEquals(Entrada.Entrou, linker.entrarSePreciso())
        assertTrue(store.explicacaoVista())
        assertEquals(Entrada.Entrou, linker.entrarDeNovo())
        assertTrue(store.explicacaoVista())
        // Uma entrada como outro ramal que falha não muda nada.
        contas.save(comNome.copy(ramal = "2003"))
        api.aoEntrar = SemRede
        assertEquals(Entrada.SemRede, linker.entrarSePreciso())
        assertTrue(store.explicacaoVista())
        // Outro ramal entrou: o celular passou para outra pessoa, e a explicação é de novo para ela.
        api.aoEntrar = Ok(PESSOA)
        assertEquals(Entrada.Entrou, linker.entrarSePreciso())
        assertFalse(store.explicacaoVista())
        assertEquals("2003\nBruno Lima", store.load()?.entrouComo)
        // Ela vê a explicação, e entrar de novo como ela não tira a marca.
        store.marcarExplicacaoVista()
        assertEquals(Entrada.Entrou, linker.entrarDeNovo())
        assertTrue(store.explicacaoVista())
        assertEquals(Entrada.JaEstava, linker.entrarSePreciso())
        assertTrue(store.explicacaoVista())
    }

    @Test
    fun testEntrouComoORamalDaConta() {
        assertFalse(linker.entrouComoORamalDaConta())                    // sem conta nem ligação
        contas.save(comNome)
        store.save(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", null))
        assertFalse(linker.entrouComoORamalDaConta())                    // ligado, ainda sem entrar
        assertEquals(Entrada.Entrou, linker.entrarSePreciso())
        assertTrue(linker.entrouComoORamalDaConta())
        contas.save(comNome.copy(nome = "Bruno L. Lima"))                // o mesmo ramal com outro nome: a mesma pessoa
        assertTrue(linker.entrouComoORamalDaConta())
        contas.save(comNome.copy(ramal = "2003"))                        // o Editar para outro ramal, antes da entrada
        assertFalse(linker.entrouComoORamalDaConta())
        assertEquals(listOf("entrar:2001:Bruno Lima"), api.chamadas)     // a pergunta só lê: não entra
    }

    @Test
    fun testEntrouComoORamalDaContaNaoEsperaAEntrada() {
        contas.save(comNome)
        store.save(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", "2001\nBruno Lima", PESSOA))
        contas.save(comNome.copy(ramal = "2003"))
        val solta = CountDownLatch(1)
        api.entrarEsperaPor = solta
        val entrada = Thread { linker.entrarSePreciso() }
        entrada.start()
        assertTrue(api.entrarComecou.await(10, TimeUnit.SECONDS))
        // A entrada como o 2003 está na rede, com a trava: a pergunta responde já, com o que está gravado.
        val antes = System.nanoTime()
        assertFalse(linker.entrouComoORamalDaConta())
        assertTrue("a pergunta esperou a entrada", System.nanoTime() - antes < TimeUnit.SECONDS.toNanos(5))
        solta.countDown()
        entrada.join(10_000)
        assertTrue(linker.entrouComoORamalDaConta())
    }

    @Test
    fun testEntrarDeNovoMesmoJaTendoEntrado() {
        contas.save(comNome)
        val entrou = ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", "2001\nBruno Lima", PESSOA)
        store.save(entrou)
        assertEquals(Entrada.JaEstava, linker.entrarSePreciso())
        assertTrue(api.chamadas.isEmpty())
        // O servidor esqueceu a pessoa (409 pessoa): entra de novo, mesmo com a ligação dizendo que já entrou.
        assertEquals(Entrada.Entrou, linker.entrarDeNovo())
        assertEquals(listOf("entrar:2001:Bruno Lima"), api.chamadas)
        assertEquals(entrou, store.load())
        // Uma falha deixa a ligação como estava; só a chave recusada a esquece.
        api.aoEntrar = SemRede
        assertEquals(Entrada.SemRede, linker.entrarDeNovo())
        assertEquals(entrou, store.load())
        api.aoEntrar = Recusa(401, "chave")
        assertEquals(Entrada.Tirado, linker.entrarDeNovo())
        assertNull(store.load())
        assertEquals(Entrada.SemLigacao, linker.entrarDeNovo())
        assertEquals(3, api.chamadas.size)
    }

    @Test
    fun testCelularTiradoEsqueceALigacao() {
        contas.save(comNome)
        store.save(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", null))
        api.aoEntrar = Recusa(401, "chave")
        assertEquals(Entrada.Tirado, linker.entrarSePreciso())
        assertNull(store.load())
    }

    @Test
    fun testEntrarSePrecisoComFalhaNaoMudaOStore() {
        contas.save(comNome)
        val antes = ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", null)
        store.save(antes)
        val falhas = listOf(
            SemRede, Recusa(500, ""), Recusa(400, "pedido"), Recusa(429, "tentativas"), Recusa(200, ""),
            Recusa(302, ""), Recusa(401, "outra"),
        )
        for (falha in falhas) {
            api.aoEntrar = falha
            assertEquals("$falha", Entrada.SemRede, linker.entrarSePreciso())
            assertEquals(antes, store.load())
        }
    }

    @Test
    fun testSemLigacaoNaoChamaNada() {
        contas.save(comNome)
        assertEquals(Entrada.SemLigacao, linker.entrarSePreciso())
        assertTrue(api.chamadas.isEmpty())
    }

    @Test
    fun testSemNomeEntraComORamal() {
        assertEquals("2001", nomeNoChat(semNome))
        assertEquals("Bruno Lima", nomeNoChat(semNome.copy(nome = "  Bruno Lima  ")))
        val noventa = "😀".repeat(90)
        assertEquals("😀".repeat(80), nomeNoChat(semNome.copy(nome = noventa)))
        contas.save(semNome)
        store.save(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", null))
        assertEquals(Entrada.Entrou, linker.entrarSePreciso())
        assertEquals(listOf("entrar:2001:2001"), api.chamadas)
    }

    @Test
    fun testDuasEntradasNaoSeSobrepoem() {
        contas.save(comNome)
        store.save(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", null))
        val solta = CountDownLatch(1)
        api.entrarEsperaPor = solta
        var primeira: Entrada? = null
        var segunda: Entrada? = null
        val t1 = Thread { primeira = linker.entrarSePreciso() }
        t1.start()
        assertTrue(api.entrarComecou.await(10, TimeUnit.SECONDS))
        val t2 = Thread { segunda = linker.entrarSePreciso() }
        t2.start()
        Thread.sleep(300)   // a segunda tem tempo de passar, se a trava não a segurasse
        assertEquals("a segunda não chama a api enquanto a primeira não volta", 1, api.chamadas.size)
        solta.countDown()
        t1.join(10_000)
        t2.join(10_000)
        assertEquals(Entrada.Entrou, primeira)
        assertEquals(Entrada.JaEstava, segunda)
        assertEquals(1, api.chamadas.size)
    }

    @Test
    fun testNomeDoAparelho() {
        assertEquals("Pixel de Bruno", nomeDoAparelho("  Pixel de Bruno ", "Google", "Pixel 8"))
        assertEquals("Google Pixel 8", nomeDoAparelho(null, "Google", "Pixel 8"))
        assertEquals("Google Pixel 8", nomeDoAparelho("  \n ", "Google", "Pixel 8"))
        assertEquals("AB", nomeDoAparelho("A\u0000\nB", "x", "y"))
        assertEquals("Celular", nomeDoAparelho(null, "", " "))
        assertEquals("Celular", nomeDoAparelho("\u0001", "\n", ""))
        val longo = nomeDoAparelho("😀".repeat(70), "x", "y")
        assertEquals(64, longo.codePointCount(0, longo.length))
    }

    @Test
    fun testContaTrocadaNoMeioLigaSemEntrar() {
        contas.save(comNome)
        val nova = comNome.copy(ramal = "2003")
        api.aoLigarFaz = { contas.save(nova) }
        assertEquals(ResultadoDaLigacao.Ligado("ACME Comércio Ltda"), linker.ligar("X", null))
        assertEquals(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", null), store.load())
        assertEquals(listOf("ligar"), api.chamadas)
        assertEquals(nova, contas.load())
        assertEquals(Entrada.Entrou, linker.entrarSePreciso())
        assertEquals(listOf("ligar", "entrar:2003:Bruno Lima"), api.chamadas)
    }

    @Test
    fun testContaQueSaiuNoMeioLigaSemEntrar() {
        contas.save(comNome)
        api.aoLigarFaz = { contas.clear() }
        assertEquals(ResultadoDaLigacao.Ligado("ACME Comércio Ltda"), linker.ligar("X", null))
        assertEquals(ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", null), store.load())
        assertEquals(listOf("ligar"), api.chamadas)
        assertEquals(Entrada.SemLigacao, linker.entrarSePreciso())
    }

    @Test
    fun testNomeEditadoNoMeioEntraComOReleido() {
        contas.save(comNome)
        api.aoLigarFaz = { contas.save(comNome.copy(nome = "Bruno L. Lima")) }
        assertTrue(linker.ligar("X", null) is ResultadoDaLigacao.Ligado)
        assertEquals(listOf("ligar", "entrar:2001:Bruno L. Lima"), api.chamadas)
        assertEquals("2001\nBruno L. Lima", store.load()?.entrouComo)
    }

    @Test
    fun testFalhaAoGravarONomeNaoChamaNada() {
        contas.save(semNome)
        contasQueFalham.falha = true
        assertEquals(ResultadoDaLigacao.Erro(ChatLinker.NAO_LIGOU), linker.ligar("X", "Bruno Lima"))
        assertTrue(api.chamadas.isEmpty())
        assertNull(store.load())
    }

    @Test
    fun testFalhaAoGravarALigacaoNaoDeixaNada() {
        contas.save(comNome)
        chatPrefs.diskFails = true
        assertEquals(ResultadoDaLigacao.Erro(ChatLinker.NAO_LIGOU), linker.ligar("X", null))
        assertNull(store.load())
        assertTrue(chatPrefs.values.isEmpty())
        assertEquals(listOf("ligar"), api.chamadas)
    }

    private companion object {
        const val PESSOA = 12L
    }
}
