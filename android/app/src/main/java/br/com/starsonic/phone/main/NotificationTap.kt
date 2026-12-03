package br.com.starsonic.phone.main

import br.com.starsonic.phone.chat.telas.ChatTela
import br.com.starsonic.phone.chat.telas.conversaAberta

/**
 * O toque numa notificação e a tela do chat por cima da principal: a tela que fica ([screen]; null: nenhuma, a
 * principal com as abas) e se a sessão do chat fecha já a conversa que a tela de antes deixava aberta
 * ([closeConversation]).
 */
internal data class ChatAfterTap(val screen: ChatTela?, val closeConversation: Boolean)

/**
 * O que o toque numa notificação faz com a tela do chat [current]. A notificação é a [action] da intent; a
 * [conversation] é o [MainActivity.EXTRA_CONVERSA], 0 sem ele.
 * - A de uma conversa ([MainActivity.ACTION_CONVERSA]) põe a tela dela. Sem um id maior que 0, nenhuma tela (a lista).
 * - A de uma ligação perdida ([MainActivity.ACTION_RECENTS]) tira a tela do chat: os Recentes aparecem na principal.
 * - As outras não mudam nada.
 *
 * A conversa que a [current] deixava aberta na sessão ([conversaAberta]: a da conversa e a da foto grande dela) fecha
 * já quando a tela nova não deixa a mesma aberta. Com a activity parada (a tela apagada, o Início), a sessão a manteve
 * aberta, e o naFrente do onResume, que vem antes do próximo quadro (o fechar e o abrir das telas), a leria sem ela
 * aparecer: as não lidas e o aviso dela sairiam, e a leitura iria ao servidor. A mesma conversa não fecha: a tela dela
 * não a abriria de novo.
 */
internal fun chatAfterTap(current: ChatTela?, action: String?, conversation: Long): ChatAfterTap {
    val screen = when (action) {
        MainActivity.ACTION_CONVERSA -> if (conversation > 0) ChatTela.Conversa(conversation) else null
        MainActivity.ACTION_RECENTS -> null
        else -> current
    }
    val open = current.conversaAberta()
    return ChatAfterTap(screen, open != null && open != screen.conversaAberta())
}
