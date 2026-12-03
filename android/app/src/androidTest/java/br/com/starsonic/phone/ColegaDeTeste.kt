package br.com.starsonic.phone

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * O PC da Ana Souza no chat de teste do [ChatFlowTest]: um computador da empresa de teste, só pela API do chat
 * (docs/chat-protocolo.md, seções 3 a 6), com o HttpURLConnection, falando com o [chat] (o servidor de verdade no modo
 * de teste, no computador do CI, que o emulador vê em 10.0.2.2:8091). O JSON é lido aqui mesmo, com o org.json do
 * Android, e não com os leitores do app: o que o PC vê não depende do código que o teste confere.
 *
 * A chave do PC fica só aqui, e cada pedido depois do [ligar] a leva. Nem ela nem o código da empresa vão para o texto
 * de uma falha, que diz só o pedido, o status e o código do erro do chat.
 */
class ColegaDeTeste(private val chat: String) {
    private var chave: String? = null

    /** Liga o PC à empresa do [codigo] como um computador ("PC-ANA"); a chave dele fica guardada. */
    fun ligar(codigo: String) {
        val corpo = JSONObject().put("codigo", codigo).put("computador", COMPUTADOR).put("tipo", "computador")
        chave = json("POST", "/api/v1/computadores", corpo, 201).getString("chave")
    }

    /** Entra no PC como a pessoa do [ramal], com o [nome]; o id dela. */
    fun entrar(ramal: String, nome: String): Long =
        json("POST", "/api/v1/pessoas/eu", JSONObject().put("ramal", ramal).put("nome", nome), 200)
            .getJSONObject("pessoa").getLong("id")

    /** Os colegas que o PC vê (as pessoas da empresa que estão no chat, menos a Ana), como o servidor os manda. */
    fun pessoas(): List<JSONObject> = json("GET", "/api/v1/pessoas", null, 200).getJSONArray("pessoas").objetos()

    /** A conversa a dois com a pessoa [com] (a que já existe, ou uma nova); o id dela. */
    fun criarDupla(com: Long): Long =
        json("POST", "/api/v1/conversas", JSONObject().put("tipo", "dupla").put("com", com), 200, 201)
            .getJSONObject("conversa").getLong("id")

    /** O grupo [nome], com as [pessoas] (a Ana cuida dele); o id dele. */
    fun criarGrupo(nome: String, pessoas: List<Long>): Long {
        val corpo = JSONObject().put("tipo", "grupo").put("nome", nome).put("pessoas", JSONArray(pessoas))
        return json("POST", "/api/v1/conversas", corpo, 201).getJSONObject("conversa").getLong("id")
    }

    /** Manda o [texto] na [conversa], com um idLocal novo; o id da mensagem. */
    fun enviar(conversa: Long, texto: String): Long {
        val corpo = JSONObject().put("idLocal", UUID.randomUUID().toString()).put("texto", texto)
        return json("POST", "/api/v1/conversas/$conversa/mensagens", corpo, 201).getJSONObject("mensagem").getLong("id")
    }

    /** As mensagens que a Ana vê na [conversa], da mais antiga para a mais nova (as páginas de 50, até o começo). */
    fun mensagens(conversa: Long): List<JSONObject> {
        val todas = mutableListOf<JSONObject>()
        var antes: Long? = null
        while (true) {
            val rota = "/api/v1/conversas/$conversa/mensagens?limite=$PAGINA" + (antes?.let { "&antes=$it" } ?: "")
            val pagina = json("GET", rota, null, 200)
            val lote = pagina.getJSONArray("mensagens").objetos()
            todas.addAll(0, lote)
            if (!pagina.optBoolean("temMais") || lote.isEmpty()) return todas.sortedBy { it.getLong("id") }
            antes = lote.first().getLong("id")
        }
    }

    /** Os bytes do [arquivo] (o id dele), como o PC os baixa. */
    fun baixar(arquivo: String): ByteArray = pedir("GET", "/api/v1/arquivos/$arquivo", null, setOf(200))

    private fun json(metodo: String, rota: String, corpo: JSONObject?, vararg esperados: Int): JSONObject {
        val bytes = pedir(metodo, rota, corpo, esperados.toSet())
        return try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (e: JSONException) {
            throw AssertionError("O chat de teste respondeu $metodo ${semQuery(rota)} sem um JSON que se lê")
        }
    }

    // Um pedido ao chat, com a chave do PC (depois do ligar): os bytes da resposta com um dos [esperados]. Outro status
    // falha com o pedido, o status e o código do erro do chat; sem resposta, com o motivo da rede.
    private fun pedir(metodo: String, rota: String, corpo: JSONObject?, esperados: Set<Int>): ByteArray {
        val conexao = URI(chat + rota).toURL().openConnection() as HttpURLConnection
        try {
            conexao.requestMethod = metodo
            conexao.connectTimeout = TEMPO_MS
            conexao.readTimeout = TEMPO_MS
            conexao.useCaches = false
            conexao.instanceFollowRedirects = false
            chave?.let { conexao.setRequestProperty("Authorization", "Bearer $it") }
            if (corpo != null) {
                val bytes = corpo.toString().toByteArray(Charsets.UTF_8)
                conexao.doOutput = true
                conexao.setFixedLengthStreamingMode(bytes.size)
                conexao.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conexao.outputStream.use { it.write(bytes) }
            }
            val status = conexao.responseCode
            val fluxo = if (status < 400) conexao.inputStream else conexao.errorStream
            val resposta = fluxo?.use { it.readBytes() } ?: ByteArray(0)
            if (status !in esperados) {
                throw AssertionError("O chat de teste respondeu $status a $metodo ${semQuery(rota)}${erroDe(resposta)}")
            }
            return resposta
        } catch (e: IOException) {
            throw AssertionError("O chat de teste não respondeu a $metodo ${semQuery(rota)} em $chat: $e", e)
        } finally {
            conexao.disconnect()
        }
    }

    // O código do erro do chat (e o campo dele), sem o resto do corpo.
    private fun erroDe(resposta: ByteArray): String = try {
        val json = JSONObject(String(resposta, Charsets.UTF_8))
        val campo = json.optString("campo").takeIf { it.isNotEmpty() }?.let { ", campo $it" }.orEmpty()
        " (${json.optString("erro")}$campo)"
    } catch (e: JSONException) {
        ""
    }

    private fun semQuery(rota: String): String = rota.substringBefore('?')

    private fun JSONArray.objetos(): List<JSONObject> = (0 until length()).map(::getJSONObject)

    private companion object {
        const val COMPUTADOR = "PC-ANA"
        const val PAGINA = 50
        const val TEMPO_MS = 10_000
    }
}
