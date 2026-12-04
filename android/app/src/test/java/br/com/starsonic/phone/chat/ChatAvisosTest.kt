package br.com.starsonic.phone.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatAvisosTest {
    private val ana = Pessoa(2, "2001", "Ana Souza", false)
    private val carla = Pessoa(4, "2003", "Carla Dias", false)

    private fun texto(autor: Pessoa?, t: String) =
        Mensagem(10, 7, autor, TipoDaMensagem.TEXTO, t, null, null, null, 0)

    private fun conversa(tipo: TipoDaConversa, nome: String? = null) = Conversa(
        7, tipo, if (tipo == TipoDaConversa.DUPLA) ana else null, nome, 2, false, null, 3, 0,
    )

    @Test
    fun tagDaConversa() {
        assertEquals("chat-7", tagDaConversa(7))
        assertEquals("chat-computador", TAG_DO_COMPUTADOR)
    }

    @Test
    fun linhasGuardamAsCincoMaisNovasComANovaPorUltimo() {
        assertEquals(listOf("a"), linhasDoAviso(emptyList(), "a"))
        assertEquals(listOf("a", "b", "c", "d", "e"), linhasDoAviso(listOf("a", "b", "c", "d"), "e"))
        assertEquals(listOf("b", "c", "d", "e", "f"), linhasDoAviso(listOf("a", "b", "c", "d", "e"), "f"))
        assertEquals(listOf("c", "d", "e", "f", "g"), linhasDoAviso(listOf("a", "b", "c", "d", "e", "f"), "g"))
    }

    @Test
    fun linhaDaDuplaEOTextoDoAviso() {
        val m = texto(ana, "Bom dia")
        assertEquals("Bom dia", linhaDoAviso(conversa(TipoDaConversa.DUPLA), m))
    }

    @Test
    fun linhaDoGrupoLevaOPrimeiroNome() {
        val m = texto(carla, "Cheguei")
        assertEquals("Carla: Cheguei", linhaDoAviso(conversa(TipoDaConversa.GRUPO, "Entregas zona sul"), m))
    }

    @Test
    fun tituloETextoDaMensagem() {
        val g = conversa(TipoDaConversa.GRUPO, "Entregas zona sul")
        val m = texto(carla, "Cheguei")
        assertEquals("Carla Dias no Entregas zona sul", tituloDoAviso(g, m))
        assertEquals("Cheguei", textoDoAviso(m))
    }

    @Test
    fun resumoUsaONomeDaConversaEAContagem() {
        val c = conversa(TipoDaConversa.DUPLA)
        assertEquals("Ana Souza", nomeDaConversa(c))
        assertEquals("1 mensagem não lida", mensagensNaoLidas(1))
        assertEquals("3 mensagens não lidas", mensagensNaoLidas(3))
    }

    @Test
    fun avisoPublico() {
        assertEquals("Chat", AVISO_PUBLICO_TITULO)
        assertEquals("Nova mensagem", AVISO_PUBLICO_TEXTO)
        assertEquals("Mensagens do chat", CANAL_DAS_MENSAGENS)
    }

    @Test
    fun tagsDoChatSoMantemAsDoChat() {
        val tags = listOf("chat-7", null, "conexao", "chat-12", "chat-computador", "ligacoes", "outro-chat-3", "chat")
        assertEquals(listOf("chat-7", "chat-12", "chat-computador"), tagsDoChat(tags))
        assertEquals(emptyList<String>(), tagsDoChat(listOf(null, "conexao")))
    }
}
