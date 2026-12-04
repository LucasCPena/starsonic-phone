package br.com.starsonic.phone.chat

// O estado do chat que as telas mostram ([ChatSessao.ui]) e os avisos que a sessão decide. O texto (`toString`) de
// cada um mostra só ids, tipos e quantidades: o nome de uma pessoa ou de um computador, o texto de uma mensagem e o
// nome de um arquivo nunca vão parar num log.

/** Em que pé o chat está: sem a ligação ao chat (a aba mostra o "Ligar ao chat"), entrando, ou com a lista. */
enum class SituacaoDoChat { SEM_LIGACAO, ENTRANDO, PRONTO }

/**
 * O que a aba Chat mostra. [conectado] false é a faixa "Sem conexão com o chat. Tentando de novo…". [eu] é o id da
 * pessoa da vez no servidor. [conversas] vêm na ordem da lista ([ordenar]), e [naoLidas] é a soma das delas (a
 * conversa aberta com o app na frente conta 0). [computadorNovo] é o nome do outro computador em que o chat da pessoa
 * entrou (a faixa da lista), até o ×.
 */
data class ChatUi(
    val situacao: SituacaoDoChat = SituacaoDoChat.SEM_LIGACAO,
    val conectado: Boolean = true,
    val eu: Long? = null,
    val conversas: List<Conversa> = emptyList(),
    val naoLidas: Int = 0,
    val aberta: ConversaAberta? = null,
    val computadorNovo: String? = null,
) {
    override fun toString(): String =
        "ChatUi(situacao=$situacao, conectado=$conectado, eu=$eu, conversas=${conversas.map { it.id }}, " +
            "naoLidas=$naoLidas, aberta=${aberta?.id}, computadorNovo=${computadorNovo != null})"
}

/**
 * A conversa aberta na tela: as [mensagens] da mais antiga para a mais nova, se [temMaisAntigas] no servidor, se uma
 * página está [carregando], e as minhas que ainda não foram ([pendentes]), que aparecem depois delas.
 */
data class ConversaAberta(
    val id: Long,
    val mensagens: List<Mensagem>,
    val temMaisAntigas: Boolean,
    val carregando: Boolean,
    val pendentes: List<Pendente>,
) {
    override fun toString(): String =
        "ConversaAberta(id=$id, mensagens=${mensagens.size}, temMaisAntigas=$temMaisAntigas, " +
            "carregando=$carregando, pendentes=${pendentes.size})"
}

/** Um arquivo ou uma foto que a pessoa escolheu para mandar. [tamanho] em bytes; -1 se o app que o deu não diz. */
data class AnexoEscolhido(val uri: String, val nome: String, val tipo: String, val tamanho: Long) {
    /** Sem o endereço e o nome (os dois podem ter o nome do arquivo). */
    override fun toString(): String = "AnexoEscolhido(tipo=$tipo, tamanho=$tamanho)"
}

/** O que aconteceu com uma mensagem minha que ainda não foi: ela está indo, ou falhou ("Não enviada"). */
enum class EstadoDoEnvio { ENVIANDO, NAO_ENVIADA }

/**
 * Uma mensagem minha que ainda não foi: o [texto] ou o [anexo], na [conversa], com o [idLocal] que garante que o envio
 * repetido não vira duas mensagens. [arquivo] é o id do arquivo que já subiu (o envio que falha depois do upload só
 * manda a mensagem de novo).
 */
data class Pendente(
    val idLocal: String,
    val conversa: Long,
    val texto: String?,
    val anexo: AnexoEscolhido?,
    val estado: EstadoDoEnvio,
    val arquivo: String? = null,
) {
    override fun toString(): String =
        "Pendente(idLocal=$idLocal, conversa=$conversa, estado=$estado, anexo=$anexo, arquivo=$arquivo)"
}

/**
 * Os avisos do chat no Android (as notificações). A sessão decide quando cada um sai: nunca no "Não perturbe" do app,
 * e sem som (o comSom false) durante uma ligação.
 */
interface AvisosDoChat {
    /** Uma mensagem nova de outra pessoa, na [conversa] já com ela. */
    fun mensagem(conversa: Conversa, mensagem: Mensagem, comSom: Boolean)

    /**
     * As não lidas da [conversa] ("N mensagens não lidas"): na volta de uma queda, com som, ou no começo (o app que
     * começou de novo), em silêncio.
     */
    fun resumo(conversa: Conversa, comSom: Boolean)

    /** O chat da pessoa entrou em outro [computador]. */
    fun computadorNovo(computador: String, comSom: Boolean)

    /** A [conversa] ficou sem não lidas (lida aqui ou em outro aparelho, ou fora da lista): o aviso dela sai. */
    fun lida(conversa: Long)

    /** Todos os avisos saem (a troca de pessoa, o Sair, o celular fora do chat). */
    fun limpar()

    companion object {
        /** Os avisos que não mostram nada. */
        val NENHUM: AvisosDoChat = object : AvisosDoChat {
            override fun mensagem(conversa: Conversa, mensagem: Mensagem, comSom: Boolean) = Unit

            override fun resumo(conversa: Conversa, comSom: Boolean) = Unit

            override fun computadorNovo(computador: String, comSom: Boolean) = Unit

            override fun lida(conversa: Long) = Unit

            override fun limpar() = Unit
        }
    }
}
