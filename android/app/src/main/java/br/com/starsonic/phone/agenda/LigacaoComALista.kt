package br.com.starsonic.phone.agenda

import br.com.starsonic.phone.chat.ChatLink
import br.com.starsonic.phone.chat.ChatStore

/**
 * A ligação ao chat com a lista da empresa junto. Tudo passa para a de [dentro], e a lista sai ([listaSaiu]), sempre
 * depois da ligação, em dois casos: no [clear] (o celular tirado do chat, a ligação que não pôde ser gravada) e no
 * [save] de uma ligação com outra chave (o ChatLinker.ligar grava a nova por cima da antiga, sem o clear()). A lista
 * guardada vale só com a ligação que a recebeu, e nunca com a de outra empresa. A troca de pessoa (a mesma chave, com
 * outra pessoa) e o Sair da conta não a tiram.
 */
class LigacaoComALista(
    private val dentro: ChatStore,
    private val listaSaiu: () -> Unit,
) : ChatStore by dentro {
    /**
     * Grava a ligação na de [dentro] e, se a chave mudou (também de nenhuma ligação para uma), tira a lista. Com a
     * mesma chave, a lista fica. Se a gravação falha, a exceção passa, e a ligação e a lista de antes ficam.
     */
    override fun save(link: ChatLink) {
        val antes = dentro.load()?.chave
        dentro.save(link)
        if (antes != link.chave) listaSaiu()
    }

    /** Apaga a ligação, a chave e a marca da explicação e, depois delas, a lista da empresa. Não espera o disco. */
    override fun clear() {
        dentro.clear()
        listaSaiu()
    }
}
