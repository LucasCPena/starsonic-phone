package br.com.starsonic.phone.chat

// As ações das telas do chat (os colegas, a nova conversa, o novo grupo e os membros), que a sessão faz
// ([ChatSessao.colegas] e as outras): o resultado delas e o texto da falha, o `textoDaFalha` de
// windows/ui/src/chat/usarChat.ts.

/** O resultado de uma ação de uma tela. */
sealed interface Resultado<out T> {
    data class Ok<T>(val valor: T) : Resultado<T>

    /** A ação não deu certo: [texto] é o toast da tela; com null, a tela não mostra nada. */
    data class Falha(val texto: String?) : Resultado<Nothing>
}

/** O servidor não reconhece mais a chave (o 401 "chave"): o celular saiu do chat. */
internal fun ehChave(r: Resposta<*>): Boolean = r is Resposta.Recusa && r.status == 401 && r.erro == "chave"

/** O 429 sem o "esperarSegundos" espera 1 minuto. */
private const val ESPERA_SEM_O_SERVIDOR_DIZER = 60

/**
 * O toast de uma ação que não deu certo: sem rede ou com um 5xx, "Sem conexão com o chat. Tente de novo."; com o 429,
 * "Muitas tentativas…", com a espera que o servidor pede; com o grupo cheio, "O grupo já tem 200 pessoas.". Os outros
 * (o 401, que a sessão trata, o 403, o 404, um 400…) não têm toast: null.
 */
internal fun textoDaFalha(r: Resposta<*>): String? = when (r) {
    is Resposta.Ok -> null
    Resposta.SemRede -> SEM_CONEXAO_TENTE
    is Resposta.Recusa -> when {
        r.status >= 500 -> SEM_CONEXAO_TENTE
        r.status == 429 -> muitasTentativas(r.esperarSegundos ?: ESPERA_SEM_O_SERVIDOR_DIZER)
        r.status == 409 && r.erro == "grupoCheio" -> O_GRUPO_JA_TEM_200
        else -> null
    }
}
