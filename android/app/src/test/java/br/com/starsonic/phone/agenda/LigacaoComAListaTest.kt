package br.com.starsonic.phone.agenda

import br.com.starsonic.phone.chat.ChatLink
import br.com.starsonic.phone.chat.ChatStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A ligação ao chat com a lista da empresa junto, sobre uma ligação na memória que anota cada passo. */
class LigacaoComAListaTest {
    private val passos = mutableListOf<String>()
    private val dentro = Anotada(passos)
    private val ligacao = LigacaoComALista(dentro) {
        assertNull("a ligação sai antes da lista", dentro.ligacao)
        passos += "listaSaiu"
    }

    @Test
    fun `clear empties the inner store and then takes the list`() {
        dentro.ligacao = LINK
        ligacao.clear()
        assertEquals(listOf("clear", "listaSaiu"), passos)
    }

    @Test
    fun `load, save and the explanation marks go straight through`() {
        ligacao.save(LINK)
        assertEquals(LINK, ligacao.load())
        ligacao.marcarExplicacaoVista()
        assertTrue(ligacao.explicacaoVista())
        ligacao.desmarcarExplicacaoVista()
        assertFalse(ligacao.explicacaoVista())
        assertEquals(listOf("save", "load", "marcar", "vista", "desmarcar", "vista"), passos)
    }

    /** A ligação gravada, na memória: cada chamada vai para [passos]. */
    private class Anotada(private val passos: MutableList<String>) : ChatStore {
        var ligacao: ChatLink? = null
        private var vista = false

        override fun load(): ChatLink? {
            passos += "load"
            return ligacao
        }

        override fun save(link: ChatLink) {
            passos += "save"
            ligacao = link
        }

        override fun explicacaoVista(): Boolean {
            passos += "vista"
            return vista
        }

        override fun marcarExplicacaoVista() {
            passos += "marcar"
            vista = true
        }

        override fun desmarcarExplicacaoVista() {
            passos += "desmarcar"
            vista = false
        }

        override fun clear() {
            passos += "clear"
            ligacao = null
            vista = false
        }
    }

    private companion object {
        val LINK = ChatLink("chave-de-teste-0123456789abcdefghijklmnopqrstuvwxy", "ACME", "2001\nBruno Lima", 12)
    }
}
