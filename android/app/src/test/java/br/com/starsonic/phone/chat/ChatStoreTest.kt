package br.com.starsonic.phone.chat

import br.com.starsonic.phone.data.FakePreferences
import br.com.starsonic.phone.data.FakeSeal
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A ligação ao chat no SharedPreferences falso (na memória) com a cifra falsa. */
class ChatStoreTest {
    private val preferences = FakePreferences()
    private val store = PreferencesChatStore(preferences, FakeSeal())
    private val link = ChatLink("chave-secreta-de-teste", "ACME Comércio Ltda", "2001\nBruno Lima", 12L)

    @Test
    fun testChaveCifrada() {
        store.save(link)
        assertFalse("a chave não fica em claro: ${preferences.values.keys}",
            preferences.values.values.any { it.toString().contains("chave-secreta-de-teste") })
        assertEquals(link, store.load())
    }

    @Test
    fun testSemEntrouComoVoltaNulo() {
        store.save(link.copy(entrouComo = null))
        assertNull(store.load()?.entrouComo)
        store.save(link)
        store.save(link.copy(entrouComo = null))
        assertNull("o save sem entrouComo apaga o anterior", store.load()?.entrouComo)
    }

    @Test
    fun testPessoaGravadaELida() {
        store.save(link)
        assertEquals(12L, store.load()?.pessoa)
        store.save(link.copy(pessoa = 40_000_000_000L))
        assertEquals("um id maior que um Int", 40_000_000_000L, store.load()?.pessoa)
        store.save(link.copy(pessoa = null))
        assertNull("o save sem pessoa apaga a anterior", store.load()?.pessoa)
    }

    @Test
    fun testLigacaoDaVersaoAnteriorVoltaSemPessoa() {
        // A 0.2.1 gravava só a chave, a empresa e o entrou-como: sem a chave nova.
        store.save(link)
        preferences.edit().remove("pessoa").commit()
        val lida = store.load()
        assertEquals("2001\nBruno Lima", lida?.entrouComo)
        assertNull(lida?.pessoa)
    }

    @Test
    fun testToStringNaoTemChaveNemPessoa() {
        assertEquals("ChatLink(empresa=ACME Comércio Ltda)", link.toString())
    }

    @Test
    fun testClearEsquece() {
        store.save(link)
        store.clear()
        assertNull(store.load())
        assertTrue(preferences.values.isEmpty())
    }

    @Test
    fun testExplicacaoVistaFicaNoArquivoEClearApaga() {
        assertFalse(store.explicacaoVista())
        store.marcarExplicacaoVista()
        assertTrue(store.explicacaoVista())
        assertTrue("a marca fica no mesmo arquivo da ligação", preferences.values.isNotEmpty())
        store.save(link)
        assertTrue("gravar a ligação não apaga a marca", store.explicacaoVista())
        store.clear()
        assertFalse("a marca sai junto com a ligação", store.explicacaoVista())
        assertTrue(preferences.values.isEmpty())
    }

    @Test
    fun testDesmarcarTiraSoAMarca() {
        store.save(link)
        store.marcarExplicacaoVista()
        store.desmarcarExplicacaoVista()
        assertFalse(store.explicacaoVista())
        assertEquals("a ligação fica", link, store.load())
        store.desmarcarExplicacaoVista()   // sem a marca: nada muda
        assertFalse(store.explicacaoVista())
        assertEquals(link, store.load())
    }

    @Test
    fun testEntrouComoLidoSemACifra() {
        assertNull(store.entrouComo())
        store.save(link)
        assertEquals("2001\nBruno Lima", store.entrouComo())
        val semCifra = PreferencesChatStore(preferences, object : br.com.starsonic.phone.data.PasswordSeal {
            override fun encrypt(senha: String) = senha
            override fun decrypt(text: String): String? = throw IllegalStateException("a cifra não deve ser usada")
        })
        assertEquals("2001\nBruno Lima", semCifra.entrouComo())
        store.clear()
        assertNull(store.entrouComo())
    }

    @Test
    fun testChaveQueNaoAbreNaoLiga() {
        store.save(link)
        val outroCofre = PreferencesChatStore(preferences, object : br.com.starsonic.phone.data.PasswordSeal {
            override fun encrypt(senha: String) = senha
            override fun decrypt(text: String): String? = null
        })
        assertNull(outroCofre.load())
    }

    @Test
    fun testDiscoQueFalhaMantemAAnterior() {
        store.save(link)
        preferences.diskFails = true
        val falha = runCatching { store.save(link.copy(empresa = "Outra", entrouComo = null)) }
        assertTrue(falha.exceptionOrNull() is IOException)
        assertEquals(link, store.load())
    }

    @Test
    fun testToStringSemAChave() {
        assertFalse(link.toString().contains("chave-secreta-de-teste"))
    }
}
