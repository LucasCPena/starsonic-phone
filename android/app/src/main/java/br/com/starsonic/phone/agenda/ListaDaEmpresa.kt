package br.com.starsonic.phone.agenda

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Um contato da lista da empresa: uma linha da planilha, com o número como foi escrito nela. */
data class ContatoDaEmpresa(val nome: String, val numero: String, val obs: String) {
    /** Sem o nome, o número e a observação (o texto pode ir parar num log). */
    override fun toString(): String = "ContatoDaEmpresa"
}

/**
 * A lista da empresa como o servidor do chat a entrega (`docs/chat-protocolo.md`, seção 14): a [versao] (muda quando a
 * lista muda; "" é a empresa sem lista), o [lidaEm] (a última leitura boa da planilha, em ms desde 1970) e os
 * [contatos], na ordem da planilha.
 */
data class ListaGuardada(val versao: String, val lidaEm: Long, val contatos: List<ContatoDaEmpresa>) {
    /** Só a versão e quantos contatos (o texto pode ir parar num log). */
    override fun toString(): String = "ListaGuardada(versao=$versao, contatos=${contatos.size})"
}

// Quantos contatos a lista pode ter: o máximo da planilha no servidor.
private const val MAX_CONTATOS = 10_000

/**
 * A lista no [texto] (o JSON do servidor), ou null se ele não é a lista: um JSON cortado, outro JSON, um campo de outro
 * tipo ou mais de 10.000 contatos. Um contato sem o nome ou sem o número fica de fora, e o resto vale; o "obs" que
 * falta é "".
 */
fun lerListaJson(texto: String): ListaGuardada? =
    try {
        listaDe(JSONObject(texto))
    } catch (e: JSONException) {
        null
    }

// A lista no [json] (o do servidor, ou o do arquivo, que tem também a dona), como no [lerListaJson]. Cada campo tem de
// vir do tipo dele: o org.json do Android converte um número em texto e o contrário, e aqui não. Os campos que a lista
// não conhece ficam de lado.
internal fun listaDe(json: JSONObject): ListaGuardada? {
    val versao = json.opt(VERSAO) as? String ?: return null
    val lidaEm = inteiro(json.opt(LIDA_EM)) ?: return null
    val itens = json.opt(CONTATOS) as? JSONArray ?: return null
    if (itens.length() > MAX_CONTATOS) return null
    val contatos = ArrayList<ContatoDaEmpresa>(itens.length())
    for (i in 0 until itens.length()) {
        val item = itens.opt(i) as? JSONObject ?: continue
        val nome = item.opt(NOME) as? String
        val numero = item.opt(NUMERO) as? String
        if (nome.isNullOrEmpty() || numero.isNullOrEmpty()) continue
        contatos += ContatoDaEmpresa(nome, numero, item.opt(OBS) as? String ?: "")
    }
    return ListaGuardada(versao, lidaEm, contatos)
}

// O [valor] inteiro (o org.json lê um número pequeno como Int e um grande como Long), ou null se ele não é um.
private fun inteiro(valor: Any?): Long? =
    when (valor) {
        is Int -> valor.toLong()
        is Long -> valor
        else -> null
    }

// A [lista] no JSON que o [listaDe] lê, com o "obs" sempre (vazio também).
internal fun jsonDa(lista: ListaGuardada): JSONObject {
    val contatos = JSONArray()
    for (contato in lista.contatos) {
        contatos.put(JSONObject().put(NOME, contato.nome).put(NUMERO, contato.numero).put(OBS, contato.obs))
    }
    return JSONObject().put(VERSAO, lista.versao).put(LIDA_EM, lista.lidaEm).put(CONTATOS, contatos)
}

private const val VERSAO = "versao"
private const val LIDA_EM = "lidaEm"
private const val CONTATOS = "contatos"
private const val NOME = "nome"
private const val NUMERO = "numero"
private const val OBS = "obs"
