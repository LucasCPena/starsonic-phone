package br.com.starsonic.phone.agenda

import br.com.starsonic.phone.contacts.Contact
import br.com.starsonic.phone.contacts.FakeContactsSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A agenda do celular com a lista da empresa por baixo: o nome do celular primeiro, o da empresa quando falta. */
class AgendaComAEmpresaTest {
    private val celular = FakeContactsSource(Contact("Ana Souza", listOf("11911112222")))
    private var nomes: NomesDaEmpresa? = nomesDaEmpresa(
        ContatoDaEmpresa("Helena Costa", "11911112222", ""),
        ContatoDaEmpresa("Igor Mendes", "11933334444", ""),
    )
    private val agenda = AgendaComAEmpresa(celular) { nomes }

    private fun nomesDaEmpresa(vararg contatos: ContatoDaEmpresa) =
        NomesDaEmpresa(ListaGuardada("v1", 1_793_790_000_000, contatos.toList())) { it.filter(Char::isDigit) }

    @Test
    fun `the phone contact comes first`() {
        assertEquals("Ana Souza", agenda.lookup("11911112222"))
    }

    @Test
    fun `without a phone contact the company name answers`() {
        assertEquals("Igor Mendes", agenda.lookup("11933334444"))
        assertNull(agenda.lookup("11900000000"))
    }

    @Test
    fun `without the contacts permission the company name still answers`() {
        celular.granted = false
        assertEquals("Helena Costa", agenda.lookup("11911112222"))
    }

    @Test
    fun `search and available are the phone's only`() {
        assertEquals(listOf("Ana Souza"), agenda.search("").map { it.name })
        assertTrue(agenda.search("Igor").isEmpty())
        assertTrue(agenda.available())
        celular.granted = false
        assertFalse(agenda.available())
        assertTrue(agenda.search("").isEmpty())
    }

    @Test
    fun `without a list the lookup is the phone's`() {
        nomes = null
        assertEquals("Ana Souza", agenda.lookup("11911112222"))
        assertNull(agenda.lookup("11933334444"))
    }

    @Test
    fun `the lookup follows the list of the moment`() {
        nomes = nomesDaEmpresa(ContatoDaEmpresa("Carla Dias", "11955556666", ""))
        assertNull(agenda.lookup("11933334444"))
        assertEquals("Carla Dias", agenda.lookup("11955556666"))
    }
}
