package br.com.starsonic.phone.chat

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** O endereço do servidor do chat (`docs/chat-protocolo.md`, seção 1). */
const val ENDERECO_DO_CHAT = "https://chat.starcloud-starsonic.com.br:8443"

/** A ligação do aparelho ao chat: a chave (só vem na hora de ligar) e o nome da empresa. */
data class Ligacao(val chave: String, val empresa: String)

/** Um turno do expediente: as horas "08:00" e "18:00". */
data class Turno(val inicio: String, val fim: String)

/** O expediente da empresa: o fuso e os 7 dias, com o índice 0 no domingo (null é um dia sem expediente). */
data class Expediente(val fuso: String, val dias: List<Turno?>)

/**
 * O que o servidor diz deste aparelho (`GET /api/v1/localizacao`): [ligada] é a localização da empresa, [dentro]
 * diz se é expediente agora, [muda] é o instante (ms desde 1970) em que isso muda, e [manda] e [pausada] são as
 * marcas da pessoa da vez. Sem a localização ligada, [expediente] e [muda] são null.
 */
data class EstadoDoChat(
    val ligada: Boolean,
    val expediente: Expediente?,
    val dentro: Boolean,
    val muda: Long?,
    val manda: Boolean,
    val pausada: Boolean,
)

/** O que o celular manda: a posição, ou o aviso de que está sem localização. */
sealed interface Envio {
    /** A posição: [precisao] em metros e [idadeMs] há quanto tempo o celular a tirou. */
    data class Posicao(val lat: Double, val lon: Double, val precisao: Double, val idadeMs: Long) : Envio {
        /** Sem a posição (o texto pode ir parar num log). */
        override fun toString(): String = "Posicao(idadeMs=$idadeMs)"
    }

    data object SemLocalizacao : Envio
}

/** A resposta do servidor: deu certo, o servidor recusou, ou nem chegou resposta. */
sealed interface Resposta<out T> {
    data class Ok<T>(val valor: T) : Resposta<T>

    /**
     * O servidor respondeu com outro status; [erro] é o "erro" do corpo, ou "" sem ele, [esperarSegundos] é o
     * "esperarSegundos" do 429 (null sem ele), e [campo] é o "campo" do 400 `invalido` (null sem ele).
     */
    data class Recusa(
        val status: Int,
        val erro: String,
        val esperarSegundos: Int? = null,
        val campo: String? = null,
    ) : Resposta<Nothing>

    /** Falha de rede, de tempo ou de TLS. Não leva o texto da exceção, que pode trazer o endereço. */
    data object SemRede : Resposta<Nothing>
}

/**
 * A recusa de um [status] com o "erro", o "esperarSegundos" e o "campo" do corpo [texto]; "", null e null se o corpo
 * não é um JSON com eles. Só os valores do tipo certo valem, como no api.ts do PC (o org.json do Android converte um
 * número em texto).
 */
internal fun recusaDoCorpo(status: Int, texto: String): Resposta.Recusa =
    try {
        val json = JSONObject(texto)
        val erro = json.opt("erro") as? String ?: ""
        val esperar = (json.opt("esperarSegundos") as? Int)?.takeIf { it >= 0 }
        Resposta.Recusa(status, erro, esperar, json.opt("campo") as? String)
    } catch (e: JSONException) {
        Resposta.Recusa(status, "")
    }

/** As quatro operações do celular com o servidor do chat (`docs/chat-protocolo.md`, seções 5 e 13). */
interface ChatApi {
    /** `POST /api/v1/computadores`, com `"tipo": "celular"`: liga o aparelho à empresa do [codigo]. */
    fun ligar(codigo: String, aparelho: String): Resposta<Ligacao>

    /** `POST /api/v1/pessoas/eu`: o aparelho passa a agir como a pessoa deste [ramal]. Devolve o id dessa pessoa. */
    fun entrar(chave: String, ramal: String, nome: String): Resposta<Long>

    /** `GET /api/v1/localizacao`: as escolhas da empresa e o estado deste aparelho. */
    fun localizacao(chave: String): Resposta<EstadoDoChat>

    /** `PUT /api/v1/localizacao/posicao`: manda a posição, ou diz que está sem localização. */
    fun mandar(chave: String, envio: Envio): Resposta<Unit>
}

/**
 * O [ChatApi] de verdade (HttpURLConnection). O [base] é lido a cada pedido (o gancho de teste do emulador troca o
 * endereço); o [userAgent] é o do app. Corpo e resposta em JSON UTF-8, a resposta lida até 64 KiB. Os
 * redirecionamentos não são seguidos (a chave não vai para outro endereço): viram [Resposta.Recusa]. Nenhum erro leva
 * o endereço, a chave, o código da empresa ou o corpo do pedido, e nada vai a log.
 */
class HttpChatApi(
    private val base: () -> String,
    private val userAgent: String,
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 15_000,
) : ChatApi {
    override fun ligar(codigo: String, aparelho: String): Resposta<Ligacao> {
        val corpo = JSONObject().put("codigo", codigo).put("computador", aparelho).put("tipo", "celular")
        return pedir("POST", "/api/v1/computadores", null, corpo.toString()) { json ->
            Ligacao(json.getString("chave"), json.getJSONObject("empresa").getString("nome"))
        }
    }

    override fun entrar(chave: String, ramal: String, nome: String): Resposta<Long> {
        val corpo = JSONObject().put("ramal", ramal).put("nome", nome)
        return pedir("POST", "/api/v1/pessoas/eu", chave, corpo.toString()) { json ->
            json.getJSONObject("pessoa").getLong("id")
        }
    }

    override fun localizacao(chave: String): Resposta<EstadoDoChat> =
        pedir("GET", "/api/v1/localizacao", chave, null) { json ->
            EstadoDoChat(
                ligada = json.getBoolean("ligada"),
                expediente = if (json.isNull("expediente")) null else expediente(json.getJSONObject("expediente")),
                dentro = json.getBoolean("dentro"),
                muda = if (json.isNull("muda")) null else json.getLong("muda"),
                manda = json.getBoolean("manda"),
                pausada = json.getBoolean("pausada"),
            )
        }

    override fun mandar(chave: String, envio: Envio): Resposta<Unit> {
        val corpo = when (envio) {
            is Envio.Posicao -> JSONObject()
                .put("lat", envio.lat)
                .put("lon", envio.lon)
                .put("precisao", envio.precisao)
                .put("idadeMs", envio.idadeMs)
            Envio.SemLocalizacao -> JSONObject().put("semLocalizacao", true)
        }
        return pedir("PUT", "/api/v1/localizacao/posicao", chave, corpo.toString()) { }
    }

    private fun expediente(json: JSONObject): Expediente {
        val dias = json.getJSONArray("dias")
        if (dias.length() != 7) throw JSONException("o expediente tem 7 dias")
        return Expediente(json.getString("fuso"), List(7) { dia -> turno(dias, dia) })
    }

    private fun turno(dias: JSONArray, dia: Int): Turno? {
        if (dias.isNull(dia)) return null
        val turno = dias.getJSONObject(dia)
        return Turno(turno.getString("inicio"), turno.getString("fim"))
    }

    // Um pedido: 2xx lido por [ler] vira Ok (um corpo que não dá para ler vira Recusa com o status e ""), outro status
    // vira Recusa, e qualquer falha de conexão vira SemRede. As exceções ficam aqui: o texto delas pode ter o endereço.
    private fun <T> pedir(
        metodo: String,
        caminho: String,
        chave: String?,
        corpo: String?,
        ler: (JSONObject) -> T,
    ): Resposta<T> {
        var conexao: HttpURLConnection? = null
        try {
            conexao = URI(base() + caminho).toURL().openConnection() as? HttpURLConnection ?: return Resposta.SemRede
            conexao.requestMethod = metodo
            conexao.connectTimeout = connectTimeoutMillis
            conexao.readTimeout = readTimeoutMillis
            conexao.instanceFollowRedirects = false
            conexao.useCaches = false
            conexao.setRequestProperty("User-Agent", userAgent)
            conexao.setRequestProperty("Accept", "application/json")
            if (chave != null) conexao.setRequestProperty("Authorization", "Bearer $chave")
            if (corpo != null) {
                // O corpo vai inteiro (ele é pequeno), e não em streaming: no streaming, o HttpURLConnection do Java
                // perde o corpo de um 401, e o "chave" do celular tirado do chat chegaria como um 401 sem código.
                val bytes = corpo.toByteArray(Charsets.UTF_8)
                conexao.doOutput = true
                conexao.setRequestProperty("Content-Type", "application/json")
                conexao.outputStream.use { it.write(bytes) }
            }
            val status = conexao.responseCode
            val fluxo = if (status < 400) conexao.inputStream else conexao.errorStream
            val entrada = fluxo ?: return semCorpo(status, ler)
            val texto = lerTexto(entrada)
            if (status !in 200..299) return recusaDoCorpo(status, texto)
            return semCorpo(status, ler, texto)
        } catch (e: IOException) {
            return Resposta.SemRede
        } catch (e: RuntimeException) {
            // Um endereço que não vale (URISyntaxException vira IllegalArgumentException) é falha de rede para o app.
            return Resposta.SemRede
        } finally {
            conexao?.disconnect()
        }
    }

    // O corpo de um 2xx: um 204 (ou o que não tem corpo) vale quando [ler] aceita {}, e só então; senão, Recusa.
    private fun <T> semCorpo(status: Int, ler: (JSONObject) -> T, texto: String? = null): Resposta<T> {
        if (status !in 200..299) return Resposta.Recusa(status, "")
        return try {
            Resposta.Ok(ler(JSONObject(if (texto.isNullOrBlank()) "{}" else texto)))
        } catch (e: JSONException) {
            Resposta.Recusa(status, "")
        }
    }


    // Lê até 64 KiB; um corpo maior vale como ilegível ("", que cai na Recusa sem erro ou no Ok que não lê).
    private fun lerTexto(entrada: InputStream): String =
        entrada.use { input ->
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val lidos = input.read(buffer)
                if (lidos < 0) break
                if (bytes.size() + lidos > LIMITE_DA_RESPOSTA) return@use ""
                bytes.write(buffer, 0, lidos)
            }
            String(bytes.toByteArray(), Charsets.UTF_8)
        }

    private companion object {
        const val LIMITE_DA_RESPOSTA = 64 * 1024
    }
}
