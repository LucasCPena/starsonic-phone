package br.com.starsonic.phone.chat

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

// A leitura dos objetos do protocolo (seção 4). O que não segue o protocolo (um campo que falta, um valor de outro
// tipo, um tipo ou uma ação que não existe) lança JSONException. O org.json do Android converte um número em texto
// e o contrário, e aqui não: cada campo tem de vir do tipo dele.

private fun JSONObject.texto(chave: String): String = get(chave) as? String ?: throw JSONException("$chave não é texto")

private fun JSONObject.inteiro(chave: String): Long = when (val v = get(chave)) {
    is Int -> v.toLong()
    is Long -> v
    else -> throw JSONException("$chave não é inteiro")
}

private fun JSONObject.logico(chave: String): Boolean =
    get(chave) as? Boolean ?: throw JSONException("$chave não é verdadeiro ou falso")

private fun JSONObject.objeto(chave: String): JSONObject =
    get(chave) as? JSONObject ?: throw JSONException("$chave não é um objeto")

// Um objeto que pode ser null (a chave tem de existir).
private fun JSONObject.objetoOuNulo(chave: String): JSONObject? =
    if (get(chave) === JSONObject.NULL) null else objeto(chave)

private fun JSONObject.textoOuNulo(chave: String): String? = if (get(chave) === JSONObject.NULL) null else texto(chave)

private fun <T> JSONObject.lista(chave: String, ler: (JSONObject) -> T): List<T> {
    val vetor = get(chave) as? JSONArray ?: throw JSONException("$chave não é uma lista")
    return List(vetor.length()) { i ->
        ler(vetor.get(i) as? JSONObject ?: throw JSONException("$chave[$i] não é um objeto"))
    }
}

internal fun pessoaDe(json: JSONObject): Pessoa =
    Pessoa(json.inteiro("id"), json.texto("ramal"), json.texto("nome"), json.logico("saiu"))

internal fun arquivoDe(json: JSONObject): Arquivo = Arquivo(
    json.texto("id"),
    json.texto("nome"),
    json.texto("tipo"),
    json.inteiro("tamanho"),
    json.logico("foto"),
    json.logico("miniatura"),
    json.logico("expirado"),
)

private fun avisoDe(json: JSONObject): AvisoDeGrupo {
    val acao = when (json.texto("acao")) {
        "criou" -> AcaoDoAviso.CRIOU
        "pos" -> AcaoDoAviso.POS
        "tirou" -> AcaoDoAviso.TIROU
        "saiu" -> AcaoDoAviso.SAIU
        else -> throw JSONException("a ação do aviso não existe")
    }
    return AvisoDeGrupo(acao, pessoaDe(json.objeto("quem")), json.objetoOuNulo("alvo")?.let(::pessoaDe))
}

internal fun mensagemDe(json: JSONObject): Mensagem {
    val tipo = when (json.texto("tipo")) {
        "texto" -> TipoDaMensagem.TEXTO
        "arquivo" -> TipoDaMensagem.ARQUIVO
        "aviso" -> TipoDaMensagem.AVISO
        else -> throw JSONException("o tipo da mensagem não existe")
    }
    return Mensagem(
        id = json.inteiro("id"),
        conversa = json.inteiro("conversa"),
        autor = json.objetoOuNulo("autor")?.let(::pessoaDe),
        tipo = tipo,
        texto = if (tipo == TipoDaMensagem.TEXTO) json.texto("texto") else null,
        arquivo = if (tipo == TipoDaMensagem.ARQUIVO) arquivoDe(json.objeto("arquivo")) else null,
        aviso = if (tipo == TipoDaMensagem.AVISO) avisoDe(json.objeto("aviso")) else null,
        idLocal = json.textoOuNulo("idLocal"),
        criadaEm = json.inteiro("criadaEm"),
    )
}

internal fun conversaDe(json: JSONObject): Conversa {
    val dupla = when (json.texto("tipo")) {
        "dupla" -> true
        "grupo" -> false
        else -> throw JSONException("o tipo da conversa não existe")
    }
    return Conversa(
        id = json.inteiro("id"),
        tipo = if (dupla) TipoDaConversa.DUPLA else TipoDaConversa.GRUPO,
        com = if (dupla) pessoaDe(json.objeto("com")) else null,
        nome = if (dupla) null else json.texto("nome"),
        pessoas = if (dupla) 2 else json.inteiro("pessoas").toInt(),
        cuida = if (dupla) false else json.logico("cuida"),
        ultima = json.objetoOuNulo("ultima")?.let(::mensagemDe),
        naoLidas = json.inteiro("naoLidas").toInt(),
        atualizadaEm = json.inteiro("atualizadaEm"),
    )
}

internal fun membroDe(json: JSONObject): Membro =
    Membro(pessoaDe(json.objeto("pessoa")), json.logico("cuida"), json.logico("criou"))

internal fun pessoasDe(json: JSONObject): List<Pessoa> = json.lista("pessoas", ::pessoaDe)

internal fun conversasDe(json: JSONObject): List<Conversa> = json.lista("conversas", ::conversaDe)

internal fun membrosDe(json: JSONObject): List<Membro> = json.lista("membros", ::membroDe)

internal fun paginaDe(json: JSONObject): Pagina =
    Pagina(json.lista("mensagens", ::mensagemDe), json.logico("temMais"))
