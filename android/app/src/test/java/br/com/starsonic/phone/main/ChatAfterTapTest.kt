package br.com.starsonic.phone.main

import android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
import android.content.Intent.FLAG_ACTIVITY_NEW_TASK
import android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
import br.com.starsonic.phone.chat.telas.ChatTela
import org.junit.Assert.assertEquals
import org.junit.Test

// O toque numa notificação com a tela do chat por cima da principal: a tela que fica e se a sessão fecha antes a
// conversa que a tela de antes deixava aberta (a revisão da Task 8, Important 1 e Minor 2), e as flags que levam o
// toque ao onNewIntent da tela principal aberta.
class ChatAfterTapTest {
    private val conversation12 = ChatTela.Conversa(12)
    private val photo12 = ChatTela.Foto(12, 345)

    // As telas que não deixam nenhuma conversa aberta na sessão.
    private val noneOpen = listOf(
        null,
        ChatTela.NovaConversa,
        ChatTela.NovoGrupo,
        ChatTela.PorPessoas(7),
        ChatTela.Membros(7),
    )

    @Test
    fun `a tap on the open conversation keeps it open`() {
        // A tela dela (também a da foto grande dela) não a abriria de novo: fechada, a sessão ficaria sem nenhuma
        // aberta com ela na tela.
        assertEquals(ChatAfterTap(conversation12, false), chatAfterTap(conversation12, CONVERSA, 12))
        assertEquals(ChatAfterTap(conversation12, false), chatAfterTap(photo12, CONVERSA, 12))
    }

    @Test
    fun `a tap on another conversation closes the open one first`() {
        // Antes do onResume: o naFrente leria a conversa de antes sem ela aparecer.
        assertEquals(ChatAfterTap(ChatTela.Conversa(13), true), chatAfterTap(conversation12, CONVERSA, 13))
        assertEquals(ChatAfterTap(ChatTela.Conversa(13), true), chatAfterTap(photo12, CONVERSA, 13))
        // Sem um id que valha, a lista: a aberta fecha também.
        assertEquals(ChatAfterTap(null, true), chatAfterTap(conversation12, CONVERSA, 0))
        assertEquals(ChatAfterTap(null, true), chatAfterTap(photo12, CONVERSA, -1))
    }

    @Test
    fun `a tap on a conversation with none open closes nothing`() {
        for (current in noneOpen) {
            assertEquals("$current", ChatAfterTap(ChatTela.Conversa(13), false), chatAfterTap(current, CONVERSA, 13))
            assertEquals("$current sem id", ChatAfterTap(null, false), chatAfterTap(current, CONVERSA, 0))
        }
    }

    @Test
    fun `a missed call takes the chat screen away`() {
        // Os Recentes aparecem na principal; a conversa que a tela deixava aberta fecha.
        assertEquals(ChatAfterTap(null, true), chatAfterTap(conversation12, RECENTS, 0))
        assertEquals(ChatAfterTap(null, true), chatAfterTap(photo12, RECENTS, 0))
        // Sem conversa aberta (também sem tela do chat), só a tela sai.
        for (current in noneOpen) assertEquals("$current", ChatAfterTap(null, false), chatAfterTap(current, RECENTS, 0))
    }

    @Test
    fun `the notification taps reach the open main screen`() {
        // O launchMode da MainActivity é o padrão: sem o SINGLE_TOP, o CLEAR_TOP fecharia a tela aberta e criaria
        // outra, e o onNewIntent (o chatAfterTap) não rodaria.
        for (flag in listOf(FLAG_ACTIVITY_NEW_TASK, FLAG_ACTIVITY_CLEAR_TOP, FLAG_ACTIVITY_SINGLE_TOP)) {
            assertEquals(Integer.toHexString(flag), flag, MainActivity.NOTIFICATION_FLAGS and flag)
        }
    }

    @Test
    fun `other intents change nothing`() {
        for (action in listOf(null, "android.intent.action.MAIN")) {
            for (current in noneOpen + listOf(conversation12, photo12)) {
                assertEquals("$current com $action", ChatAfterTap(current, false), chatAfterTap(current, action, 12))
            }
        }
    }

    private companion object {
        const val CONVERSA = MainActivity.ACTION_CONVERSA
        const val RECENTS = MainActivity.ACTION_RECENTS
    }
}
