package br.com.starsonic.phone.main

import br.com.starsonic.phone.chat.telas.ChatTela
import br.com.starsonic.phone.chat.telas.conversaAberta
import br.com.starsonic.phone.main.MainActivity.Screen

/**
 * O que fica depois do toque numa notificação: a tela do app ([screen]), a aba da principal ([tab]), a tela do chat
 * por cima dela ([chatScreen]; null: nenhuma) e se a sessão do chat fecha já a conversa que a tela do chat de antes
 * deixava aberta ([closeConversation]).
 */
internal data class ChatAfterTap(
    val screen: Screen,
    val tab: Int,
    val chatScreen: ChatTela?,
    val closeConversation: Boolean,
)

/**
 * O que o toque numa notificação faz com a tela [screen], a aba [tab] e a tela do chat [chatScreen] de agora. A
 * notificação é a [action] da intent; a [conversation] é o [MainActivity.EXTRA_CONVERSA], 0 sem ele.
 * - A de uma ligação perdida ([MainActivity.ACTION_RECENTS]) leva à aba Recentes, sem a tela do chat.
 * - A de uma conversa ([MainActivity.ACTION_CONVERSA]) leva à aba Chat, com a tela da conversa. Sem um id maior que 0,
 *   sem tela do chat (a lista).
 * - Com conta, as duas levam à principal: saem das telas de dentro (as Configurações, o Sobre, o Editar, as
 *   Permissões, a explicação e a ligação ao chat), como a tela recriada de antes do SINGLE_TOP.
 * - Na tela Entrar (sem conta), nada muda. As outras ações também não mudam nada.
 *
 * A conversa que a [chatScreen] deixava aberta na sessão ([conversaAberta]: a da conversa e a da foto grande dela)
 * fecha já quando a tela nova não deixa a mesma aberta. Com a activity parada (a tela apagada, o Início), a sessão a
 * manteve aberta, e o naFrente do onResume, que vem antes do próximo quadro (o fechar e o abrir das telas), a leria sem
 * ela aparecer: as não lidas e o aviso dela sairiam, e a leitura iria ao servidor. A mesma conversa não fecha: a tela
 * dela não a abriria de novo.
 */
internal fun chatAfterTap(
    screen: Screen,
    tab: Int,
    chatScreen: ChatTela?,
    action: String?,
    conversation: Long,
): ChatAfterTap {
    val unchanged = ChatAfterTap(screen, tab, chatScreen, closeConversation = false)
    if (screen == Screen.ENTRAR) return unchanged
    val (newTab, newChat) = when (action) {
        MainActivity.ACTION_RECENTS -> MainActivity.TAB_RECENTS to null
        MainActivity.ACTION_CONVERSA ->
            MainActivity.TAB_CHAT to (if (conversation > 0) ChatTela.Conversa(conversation) else null)
        else -> return unchanged
    }
    val open = chatScreen.conversaAberta()
    return ChatAfterTap(Screen.MAIN, newTab, newChat, open != null && open != newChat.conversaAberta())
}
