package br.com.starsonic.phone.chat

// Os objetos do protocolo do chat (`docs/chat-protocolo.md`, seção 4). O texto (`toString`) de cada um mostra só ids e
// tipos: o nome de uma pessoa, o texto de uma mensagem e o nome de um arquivo nunca vão parar num log.

/** Uma pessoa da empresa. [saiu] é quem foi tirada do chat (o app mostra o nome com "(saiu)"). */
data class Pessoa(val id: Long, val ramal: String, val nome: String, val saiu: Boolean) {
    override fun toString(): String = "Pessoa(id=$id)"
}

/** Um arquivo enviado. [id] são 32 caracteres hexadecimais; [tamanho] em bytes. */
data class Arquivo(
    val id: String,
    val nome: String,
    val tipo: String,
    val tamanho: Long,
    val foto: Boolean,
    val miniatura: Boolean,
    val expirado: Boolean,
) {
    override fun toString(): String = "Arquivo(id=$id)"
}

/** O tipo de uma mensagem. */
enum class TipoDaMensagem { TEXTO, ARQUIVO, AVISO }

/** O que um aviso de grupo diz que aconteceu. */
enum class AcaoDoAviso { CRIOU, POS, TIROU, SAIU }

/** O aviso de uma mensagem do tipo aviso: [quem] fez, e [alvo] sofreu (null no CRIOU e no SAIU). */
data class AvisoDeGrupo(val acao: AcaoDoAviso, val quem: Pessoa, val alvo: Pessoa?) {
    override fun toString(): String = "AvisoDeGrupo(acao=$acao, quem=${quem.id}, alvo=${alvo?.id})"
}

/**
 * Uma mensagem. O [texto] só existe no tipo TEXTO, o [arquivo] no ARQUIVO e o [aviso] no AVISO; o [autor] é null no
 * aviso do sistema. [criadaEm] são milissegundos desde 1970.
 */
data class Mensagem(
    val id: Long,
    val conversa: Long,
    val autor: Pessoa?,
    val tipo: TipoDaMensagem,
    val texto: String?,
    val arquivo: Arquivo?,
    val aviso: AvisoDeGrupo?,
    val idLocal: String?,
    val criadaEm: Long,
) {
    override fun toString(): String = "Mensagem(id=$id, conversa=$conversa, tipo=$tipo)"
}

/** O tipo de uma conversa. */
enum class TipoDaConversa { DUPLA, GRUPO }

/**
 * Uma conversa. Na dupla, [com] é a outra pessoa e [pessoas] vale 2; no grupo, [nome] é o nome, e [cuida] diz se a
 * pessoa da vez cuida dele.
 */
data class Conversa(
    val id: Long,
    val tipo: TipoDaConversa,
    val com: Pessoa?,
    val nome: String?,
    val pessoas: Int,
    val cuida: Boolean,
    val ultima: Mensagem?,
    val naoLidas: Int,
    val atualizadaEm: Long,
) {
    override fun toString(): String = "Conversa(id=$id, tipo=$tipo)"
}

/** Um membro de um grupo. */
data class Membro(val pessoa: Pessoa, val cuida: Boolean, val criou: Boolean) {
    override fun toString(): String = "Membro(pessoa=${pessoa.id}, cuida=$cuida, criou=$criou)"
}

/** Uma página de mensagens, da mais antiga para a mais nova. */
data class Pagina(val mensagens: List<Mensagem>, val temMais: Boolean) {
    override fun toString(): String = "Pagina(mensagens=${mensagens.size}, temMais=$temMais)"
}
