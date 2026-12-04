package br.com.starsonic.phone.main

import android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
import android.content.Intent.FLAG_ACTIVITY_NEW_TASK
import android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
import br.com.starsonic.phone.chat.telas.ChatTela
import br.com.starsonic.phone.main.MainActivity.Screen
import org.junit.Assert.assertEquals
import org.junit.Test

// O toque numa notificação: a tela do app, a aba da principal, a tela do chat por cima dela e se a sessão fecha antes a
// conversa que a tela de antes deixava aberta (a revisão da Task 8, Important 1 e Minor 2, e a regra do coordenador:
// com conta, a principal; na tela Entrar, nada), e as flags que levam o toque ao onNewIntent da tela aberta.
class ChatAfterTapTest {
    private val conversation12 = ChatTela.Conversa(12)
    private val photo12 = ChatTela.Foto(12, 345)

    // As telas do chat que não deixam nenhuma conversa aberta na sessão.
    private val noneOpen = listOf(
        null,
        ChatTela.NovaConversa,
        ChatTela.NovoGrupo,
        ChatTela.PorPessoas(7),
        ChatTela.Membros(7),
    )

    // As telas com conta: a principal e as de dentro (as Configurações, o Sobre, o Editar, as Permissões, a explicação
    // e a ligação ao chat).
    private val signedIn = Screen.entries - Screen.ENTRAR

    @Test
    fun `a tap on the open conversation keeps it open`() {
        // A tela dela (também a da foto grande dela) não a abriria de novo: fechada, a sessão ficaria sem nenhuma
        // aberta com ela na tela.
        assertEquals(onMain(CHAT_TAB, conversation12), onMainTap(conversation12, CONVERSA, 12))
        assertEquals(onMain(CHAT_TAB, conversation12), onMainTap(photo12, CONVERSA, 12))
    }

    @Test
    fun `a tap on another conversation closes the open one first`() {
        // Antes do onResume: o naFrente leria a conversa de antes sem ela aparecer.
        assertEquals(onMain(CHAT_TAB, ChatTela.Conversa(13), close = true), onMainTap(conversation12, CONVERSA, 13))
        assertEquals(onMain(CHAT_TAB, ChatTela.Conversa(13), close = true), onMainTap(photo12, CONVERSA, 13))
        // Sem um id que valha, a lista: a aberta fecha também.
        assertEquals(onMain(CHAT_TAB, null, close = true), onMainTap(conversation12, CONVERSA, 0))
        assertEquals(onMain(CHAT_TAB, null, close = true), onMainTap(photo12, CONVERSA, -1))
    }

    @Test
    fun `a tap on a conversation with none open closes nothing`() {
        for (current in noneOpen) {
            assertEquals("$current", onMain(CHAT_TAB, ChatTela.Conversa(13)), onMainTap(current, CONVERSA, 13))
            assertEquals("$current sem id", onMain(CHAT_TAB, null), onMainTap(current, CONVERSA, 0))
        }
    }

    @Test
    fun `a missed call takes the chat screen away`() {
        // Os Recentes aparecem na principal; a conversa que a tela deixava aberta fecha.
        assertEquals(onMain(RECENTS_TAB, null, close = true), onMainTap(conversation12, RECENTS, 0))
        assertEquals(onMain(RECENTS_TAB, null, close = true), onMainTap(photo12, RECENTS, 0))
        // Sem conversa aberta (também sem tela do chat), só a tela sai.
        for (current in noneOpen) assertEquals("$current", onMain(RECENTS_TAB, null), onMainTap(current, RECENTS, 0))
    }

    @Test
    fun `a missed call from Settings lands on MAIN with Recents and no chat screen`() {
        assertEquals(onMain(RECENTS_TAB, null), chatAfterTap(Screen.SETTINGS, KEYPAD_TAB, null, RECENTS, 0))
        // A tela do chat que esperava atrás das Configurações sai também.
        assertEquals(
            onMain(RECENTS_TAB, null, close = true),
            chatAfterTap(Screen.SETTINGS, CHAT_TAB, conversation12, RECENTS, 0),
        )
    }

    @Test
    fun `a chat tap from About lands on MAIN with the Chat tab and that conversation`() {
        assertEquals(
            onMain(CHAT_TAB, ChatTela.Conversa(13)),
            chatAfterTap(Screen.ABOUT, KEYPAD_TAB, null, CONVERSA, 13),
        )
    }

    @Test
    fun `a tap on any signed-in screen lands on MAIN`() {
        // Como a tela recriada de antes do SINGLE_TOP: as telas de dentro saem, e a aba e a conversa são as do toque.
        for (screen in signedIn) {
            assertEquals("$screen", onMain(RECENTS_TAB, null), chatAfterTap(screen, CONTACTS_TAB, null, RECENTS, 0))
            assertEquals(
                "$screen",
                onMain(CHAT_TAB, ChatTela.Conversa(13)),
                chatAfterTap(screen, CONTACTS_TAB, null, CONVERSA, 13),
            )
        }
    }

    @Test
    fun `a tap on ENTRAR changes nothing`() {
        // Sem conta, nem a aba nem a tela do chat mudam, e nada fecha.
        for (action in listOf(RECENTS, CONVERSA)) {
            for (current in noneOpen + listOf(conversation12, photo12)) {
                assertEquals(
                    "$current com $action",
                    ChatAfterTap(Screen.ENTRAR, CONTACTS_TAB, current, closeConversation = false),
                    chatAfterTap(Screen.ENTRAR, CONTACTS_TAB, current, action, 13),
                )
            }
        }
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
            for (screen in Screen.entries) {
                for (current in noneOpen + listOf(conversation12, photo12)) {
                    assertEquals(
                        "$screen, $current com $action",
                        ChatAfterTap(screen, CONTACTS_TAB, current, closeConversation = false),
                        chatAfterTap(screen, CONTACTS_TAB, current, action, 12),
                    )
                }
            }
        }
    }

    // O toque com a principal aberta, na aba Teclado, com a tela do chat [current] por cima.
    private fun onMainTap(current: ChatTela?, action: String?, conversation: Long): ChatAfterTap =
        chatAfterTap(Screen.MAIN, KEYPAD_TAB, current, action, conversation)

    // A principal na aba [tab], com a tela do chat [chat]; [close]: a sessão fecha antes a conversa de antes.
    private fun onMain(tab: Int, chat: ChatTela?, close: Boolean = false) = ChatAfterTap(Screen.MAIN, tab, chat, close)

    private companion object {
        const val CONVERSA = MainActivity.ACTION_CONVERSA
        const val RECENTS = MainActivity.ACTION_RECENTS
        const val KEYPAD_TAB = MainActivity.TAB_KEYPAD
        const val RECENTS_TAB = MainActivity.TAB_RECENTS
        const val CONTACTS_TAB = MainActivity.TAB_CONTACTS
        const val CHAT_TAB = MainActivity.TAB_CHAT
    }
}
