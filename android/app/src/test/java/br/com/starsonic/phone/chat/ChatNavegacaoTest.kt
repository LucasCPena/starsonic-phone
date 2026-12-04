package br.com.starsonic.phone.chat

import br.com.starsonic.phone.chat.telas.ChatTela
import br.com.starsonic.phone.chat.telas.anterior
import br.com.starsonic.phone.chat.telas.chatTelaDe
import br.com.starsonic.phone.chat.telas.paraTexto
import br.com.starsonic.phone.chat.telas.valeCom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatNavegacaoTest {
    private val telas = listOf(
        ChatTela.Conversa(12),
        ChatTela.NovaConversa,
        ChatTela.NovoGrupo,
        ChatTela.PorPessoas(7),
        ChatTela.Membros(7),
        ChatTela.Foto(12, 345),
    )

    private val ana = Pessoa(2, "2001", "Ana Souza", false)
    private val dupla = Conversa(12, TipoDaConversa.DUPLA, ana, null, 2, false, null, 0, 0)
    private val grupo = Conversa(7, TipoDaConversa.GRUPO, null, "Entregas zona sul", 5, true, null, 0, 0)
    private val pronto = ChatUi(situacao = SituacaoDoChat.PRONTO, conversas = listOf(dupla, grupo))

    @Test
    fun cadaTelaVaiEVoltaPeloTexto() {
        for (tela in telas) assertEquals(tela, chatTelaDe(tela.paraTexto()))
        assertEquals("um texto para cada tela", telas.size, telas.map { it.paraTexto() }.toSet().size)
    }

    @Test
    fun osIdsGrandesVaoEVoltam() {
        val tela = ChatTela.Foto(Long.MAX_VALUE, Long.MAX_VALUE - 1)
        assertEquals(tela, chatTelaDe(tela.paraTexto()))
    }

    @Test
    fun umTextoQueNaoValeDaNull() {
        assertNull(chatTelaDe(null))
        val conversa = ChatTela.Conversa(12).paraTexto()
        val foto = ChatTela.Foto(12, 345).paraTexto()
        val invalidos = listOf(
            "",
            " ",
            "tela",
            " $conversa",
            "$conversa ",
            "${conversa}x",
            "$conversa:7",
            conversa.replace("12", ""),
            conversa.replace("12", "x"),
            conversa.replace("12", "-12"),
            conversa.replace("12", "+12"),
            conversa.replace("12", "0"),
            conversa.replace("12", "99999999999999999999"),
            foto.replace("345", ""),
            ChatTela.NovaConversa.paraTexto() + "1",
            ChatTela.Membros(7).paraTexto().replace("7", "7.5"),
        )
        for (texto in invalidos) assertNull("\"$texto\"", chatTelaDe(texto))
    }

    @Test
    fun oVoltarLevaALista() {
        // Da conversa, da nova conversa e do novo grupo, a lista; dos membros e da foto, a conversa; do pôr pessoas,
        // os membros (o voltar do PC).
        assertNull(ChatTela.Conversa(12).anterior())
        assertNull(ChatTela.NovaConversa.anterior())
        assertNull(ChatTela.NovoGrupo.anterior())
        assertEquals(ChatTela.Conversa(7), ChatTela.Membros(7).anterior())
        assertEquals(ChatTela.Membros(7), ChatTela.PorPessoas(7).anterior())
        assertEquals(ChatTela.Conversa(12), ChatTela.Foto(12, 345).anterior())
    }

    @Test
    fun aTelaDeUmaConversaQueSaiuDaListaNaoVale() {
        for (tela in telas) assertTrue("$tela", tela.valeCom(pronto))
        // A conversa saiu da lista (o conversaSaiu, o grupo de que a pessoa saiu): as telas dela não valem mais.
        val semElas = pronto.copy(conversas = emptyList())
        assertFalse(ChatTela.Conversa(12).valeCom(semElas))
        assertFalse(ChatTela.Foto(12, 345).valeCom(semElas))
        assertFalse(ChatTela.Membros(7).valeCom(semElas))
        assertFalse(ChatTela.PorPessoas(7).valeCom(semElas))
        assertTrue(ChatTela.NovaConversa.valeCom(semElas))
        assertTrue(ChatTela.NovoGrupo.valeCom(semElas))
        // Os membros e o pôr pessoas são de um grupo.
        assertFalse(ChatTela.Membros(12).valeCom(pronto))
        assertFalse(ChatTela.PorPessoas(12).valeCom(pronto))
        // Antes de a lista chegar (o app que acabou de abrir pelo aviso), todas esperam por ela.
        for (ui in listOf(ChatUi(), ChatUi(situacao = SituacaoDoChat.ENTRANDO))) {
            for (tela in telas) assertTrue("$tela com ${ui.situacao}", tela.valeCom(ui))
        }
    }
}
