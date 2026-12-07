package br.com.starsonic.phone.agenda

import br.com.starsonic.phone.chat.ChatLink
import br.com.starsonic.phone.chat.ChatStore
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** A ligação ao chat com a lista da empresa junto, sobre uma ligação na memória que anota cada passo. */
class LigacaoComAListaTest {
    private val passos = mutableListOf<String>()
    private val dentro = Anotada(passos)

    // A ligação gravada na de dentro a cada vez que a lista saiu.
    private val naHoraDaLista = mutableListOf<ChatLink?>()
    private val ligacao = LigacaoComALista(dentro) {
        passos += "listaSaiu"
        naHoraDaLista += dentro.ligacao
    }

    @Test
    fun `clear empties the inner store and then takes the list`() {
        dentro.ligacao = LINK
        ligacao.clear()
        assertEquals(listOf("clear", "listaSaiu"), passos)
        assertEquals(listOf<ChatLink?>(null), naHoraDaLista)   // a ligação já tinha saído
    }

    @Test
    fun `saving another key takes the list once, after the inner save`() {
        dentro.ligacao = LINK
        val nova = ChatLink(OUTRA_CHAVE, "Beta", null)
        ligacao.save(nova)
        assertEquals(nova, dentro.ligacao)
        assertEquals(listOf("load", "save", "listaSaiu"), passos)
        assertEquals(listOf<ChatLink?>(nova), naHoraDaLista)   // a nova já estava gravada
    }

    @Test
    fun `saving the same key with another person keeps the list`() {
        dentro.ligacao = LINK
        val outraPessoa = LINK.copy(entrouComo = "2002\nCarla Dias", pessoa = 13)
        ligacao.save(outraPessoa)
        assertEquals(outraPessoa, dentro.ligacao)
        assertEquals(listOf("load", "save"), passos)
    }

    @Test
    fun `saving a link where there was none takes the list, harmlessly`() {
        ligacao.save(LINK)
        assertEquals(LINK, dentro.ligacao)
        assertEquals(listOf("load", "save", "listaSaiu"), passos)
        assertEquals(listOf<ChatLink?>(LINK), naHoraDaLista)
    }

    @Test
    fun `a save that fails throws and keeps the list`() {
        dentro.ligacao = LINK
        dentro.falharAoGravar = true
        assertThrows(IOException::class.java) { ligacao.save(ChatLink(OUTRA_CHAVE, "Beta", null)) }
        assertEquals(LINK, dentro.ligacao)
        assertTrue(naHoraDaLista.isEmpty())
    }

    @Test
    fun `load and the explanation marks go straight through`() {
        dentro.ligacao = LINK
        assertEquals(LINK, ligacao.load())
        ligacao.marcarExplicacaoVista()
        assertTrue(ligacao.explicacaoVista())
        ligacao.desmarcarExplicacaoVista()
        assertFalse(ligacao.explicacaoVista())
        assertEquals(listOf("load", "marcar", "vista", "desmarcar", "vista"), passos)
    }

    /**
     * A ligação gravada, na memória: cada chamada vai para [passos]. Com [falharAoGravar], o save lança, como o do
     * Keystore que falha, e a ligação de antes fica.
     */
    private class Anotada(private val passos: MutableList<String>) : ChatStore {
        var ligacao: ChatLink? = null
        var falharAoGravar = false
        private var vista = false

        override fun load(): ChatLink? {
            passos += "load"
            return ligacao
        }

        override fun save(link: ChatLink) {
            passos += "save"
            if (falharAoGravar) throw IOException("a ligação ao chat não foi gravada")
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
        const val OUTRA_CHAVE = "chave-de-teste-outra-0123456789abcdefghijklmnopq"
    }
}
