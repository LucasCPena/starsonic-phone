package br.com.starsonic.phone.agenda

import br.com.starsonic.phone.chat.ChatStore

/**
 * A ligação ao chat com a lista da empresa junto: tudo passa direto para a de [dentro], e o [clear] (o celular tirado
 * do chat, a ligação que não pôde ser gravada) também tira a lista ([listaSaiu]), depois da ligação. A lista vale só
 * com a ligação; a troca de pessoa e o Sair da conta não mexem em nenhuma das duas.
 */
class LigacaoComALista(
    private val dentro: ChatStore,
    private val listaSaiu: () -> Unit,
) : ChatStore by dentro {
    /** Apaga a ligação, a chave e a marca da explicação e, depois delas, a lista da empresa. Não espera o disco. */
    override fun clear() {
        dentro.clear()
        listaSaiu()
    }
}
