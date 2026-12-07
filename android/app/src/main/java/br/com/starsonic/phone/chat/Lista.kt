package br.com.starsonic.phone.chat

// As regras que mantêm a lista de conversas em dia: a tradução do `aplicar` e do `ordenar` de
// windows/ui/src/chat/cliente.ts.

/** O que entra na lista: um evento do canal, ou a conversa que a resposta de um pedido criou. */
sealed interface DaLista {
    data class DoEvento(val evento: Evento) : DaLista

    data class Criada(val conversa: Conversa) : DaLista
}

/**
 * O resultado do [aplicar]. [reler]: a lista não basta (uma conversa que ela não tem, uma leitura até antes da
 * última). [entrou]: a mensagem entrou agora, como a última da conversa.
 */
data class Aplicado(val conversas: List<Conversa>, val reler: Boolean, val entrou: Boolean)

/** A ordem da lista: a conversa atualizada mais nova primeiro; no empate, a de id maior (a ordem do servidor). */
fun ordenar(conversas: List<Conversa>): List<Conversa> =
    conversas.sortedWith(compareByDescending<Conversa> { it.atualizadaEm }.thenByDescending { it.id })

/**
 * Um evento na lista de conversas. Vale também por cima de uma lista que já o tem (a da releitura): a mensagem que a
 * conversa já tem (a última com o mesmo id ou um maior) não conta de novo.
 */
fun aplicar(conversas: List<Conversa>, e: DaLista, contaComoNaoLida: (Mensagem) -> Boolean): Aplicado {
    val igual = Aplicado(conversas, reler = false, entrou = false)
    when (e) {
        is DaLista.Criada ->
            // A resposta é de antes dos eventos que já chegaram: ela só põe a conversa que a lista ainda não tem.
            return if (conversas.any { it.id == e.conversa.id }) {
                igual
            } else {
                igual.copy(conversas = ordenar(conversas + e.conversa))
            }
        is DaLista.DoEvento -> when (val ev = e.evento) {
            is Evento.NovaMensagem -> {
                val m = ev.mensagem
                val c = conversas.find { it.id == m.conversa } ?: return igual.copy(reler = true)
                if (c.ultima != null && c.ultima.id >= m.id) return igual
                val nova = c.copy(
                    ultima = m,
                    atualizadaEm = m.criadaEm,
                    naoLidas = c.naoLidas + if (contaComoNaoLida(m)) 1 else 0,
                )
                return Aplicado(ordenar(conversas.map { if (it === c) nova else it }), reler = false, entrou = true)
            }
            is Evento.Lida -> {
                val c = conversas.find { it.id == ev.conversa }
                if (c == null || c.naoLidas == 0) return igual
                if (c.ultima != null && ev.ate >= c.ultima.id) {
                    return igual.copy(conversas = conversas.map { if (it === c) it.copy(naoLidas = 0) else it })
                }
                return igual.copy(reler = true)
            }
            is Evento.ConversaMudou ->
                return igual.copy(conversas = ordenar(conversas.filter { it.id != ev.conversa.id } + ev.conversa))
            is Evento.ConversaSaiu -> return igual.copy(conversas = conversas.filter { it.id != ev.conversa })
            is Evento.ComputadorNovo, is Evento.ListaDeContatos, Evento.Fora -> return igual
        }
    }
}
