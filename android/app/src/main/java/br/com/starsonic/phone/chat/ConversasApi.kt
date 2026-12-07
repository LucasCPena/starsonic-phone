package br.com.starsonic.phone.chat

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Buffer
import okio.BufferedSink
import okio.buffer
import okio.sink
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * As operações do chat sobre as conversas, as pessoas e os arquivos (`docs/chat-protocolo.md`, seções 5 e 6) e o
 * bilhete do canal dos eventos (seção 7). A [chave] é a do computador, no `Authorization: Bearer`. Tudo bloqueia: fora
 * da thread principal.
 */
interface ConversasApi {
    /** `GET /api/v1/pessoas`: os colegas. */
    fun pessoas(chave: String): Resposta<List<Pessoa>>

    /** `GET /api/v1/conversas`: as conversas da pessoa da vez, na ordem do servidor. */
    fun conversas(chave: String): Resposta<List<Conversa>>

    /** `POST /api/v1/conversas`, tipo dupla (200 se já existia, 201 se é nova). */
    fun criarDupla(chave: String, com: Long): Resposta<Conversa>

    /** `POST /api/v1/conversas`, tipo grupo. */
    fun criarGrupo(chave: String, nome: String, pessoas: List<Long>): Resposta<Conversa>

    /** `GET /api/v1/conversas/{id}/membros`. */
    fun membros(chave: String, conversa: Long): Resposta<List<Membro>>

    /** `POST /api/v1/conversas/{id}/membros`: põe pessoas no grupo. */
    fun porPessoas(chave: String, conversa: Long, pessoas: List<Long>): Resposta<Unit>

    /** `DELETE /api/v1/conversas/{id}/membros/{pessoa}`: tira a pessoa, ou sai (a própria pessoa da vez). */
    fun tirar(chave: String, conversa: Long, pessoa: Long): Resposta<Unit>

    /** `GET /api/v1/conversas/{id}/mensagens`: as mais novas, as anteriores a [antes] ou as seguintes a [depois]. */
    fun mensagens(
        chave: String,
        conversa: Long,
        antes: Long? = null,
        depois: Long? = null,
        limite: Int = 50,
    ): Resposta<Pagina>

    /** `POST /api/v1/conversas/{id}/mensagens`, com o texto. O mesmo [idLocal] responde a mesma mensagem. */
    fun enviarTexto(chave: String, conversa: Long, idLocal: String, texto: String): Resposta<Mensagem>

    /** `POST /api/v1/conversas/{id}/mensagens`, com o id de um arquivo já enviado. */
    fun enviarArquivo(chave: String, conversa: Long, idLocal: String, arquivo: String): Resposta<Mensagem>

    /** `POST /api/v1/conversas/{id}/lida`: a pessoa leu até a mensagem [ate]. */
    fun lida(chave: String, conversa: Long, ate: Long): Resposta<Unit>

    /**
     * `POST /api/v1/arquivos`, em streaming com o `Content-Length` igual a [tamanho]: o arquivo nunca vai inteiro
     * para a memória. O [abrir] é chamado a cada tentativa e o fluxo que ele devolve é fechado no fim. Um fluxo menor
     * ou maior que o [tamanho] é uma falha ([Resposta.SemRede]), antes de o corpo ficar completo: nada sobe cortado.
     */
    fun subirArquivo(
        chave: String,
        nome: String,
        tipo: String,
        tamanho: Long,
        abrir: () -> InputStream,
    ): Resposta<Arquivo>

    /** `PUT /api/v1/arquivos/{id}/miniatura`: o JPEG. */
    fun subirMiniatura(chave: String, arquivo: String, jpeg: ByteArray): Resposta<Unit>

    /**
     * `GET /api/v1/arquivos/{id}`: grava em [destino]. Um download que não termina não deixa [destino] nem o
     * `<destino>.parcial`.
     */
    fun baixarArquivo(chave: String, arquivo: String, destino: File): Resposta<Unit>

    /** `GET /api/v1/arquivos/{id}/miniatura`: grava em [destino], como o [baixarArquivo]. */
    fun baixarMiniatura(chave: String, arquivo: String, destino: File): Resposta<Unit>

    /** `POST /api/v1/eventos/bilhete`: o bilhete de uma conexão do canal dos eventos. */
    fun bilhete(chave: String): Resposta<String>
}

/**
 * O cliente HTTP do chat, um por processo: a conexão leva até 15 s e a leitura e a escrita até 30 s; os
 * redirecionamentos nunca são seguidos (a chave não vai para outro endereço); e o ping a cada 60 s é do canal dos
 * eventos.
 */
fun clienteDoChat(): OkHttpClient =
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .pingInterval(60, TimeUnit.SECONDS)
        .build()

/**
 * O corpo da [resposta] como texto UTF-8, ou null se ele passa de [limite] bytes: com um tamanho maior no cabeçalho,
 * ele nem é lido, e a leitura para logo depois do limite. Com o gzip, a OkHttp entrega o corpo já descompactado e sem o
 * tamanho, e o limite conta o que ela descompacta. O das conversas ([OkConversasApi]) e o da lista da empresa
 * ([br.com.starsonic.phone.agenda.OkListaApi]).
 */
internal fun textoDoCorpo(resposta: Response, limite: Long): String? {
    val corpo = resposta.body
    if (corpo.contentLength() > limite) return null
    val origem = corpo.source()
    val lido = Buffer()
    while (lido.size <= limite) {
        if (origem.read(lido, BLOCO_DA_LEITURA) < 0) return lido.readUtf8()
    }
    return null
}

// O corpo é lido em blocos de 8 KiB.
private const val BLOCO_DA_LEITURA = 8L * 1024

/**
 * O [ConversasApi] de verdade (OkHttp). O [base] é lido a cada pedido (o gancho de teste do emulador troca o
 * endereço); o [userAgent] é o do app. A resposta JSON é lida até 2 MiB e o corpo de um erro até 64 KiB; acima disso,
 * valem como ilegíveis. Uma falha de conexão, de tempo ou de TLS, e um endereço que não vale, viram
 * [Resposta.SemRede], sem o texto da exceção (ele pode ter o endereço). Nenhum erro leva o endereço, a chave, o texto
 * de uma mensagem ou o nome de um arquivo, e nada vai a log.
 */
class OkConversasApi(
    private val cliente: OkHttpClient,
    private val base: () -> String,
    private val userAgent: String,
) : ConversasApi {
    override fun pessoas(chave: String): Resposta<List<Pessoa>> =
        pedirJson(pedido("GET", "/api/v1/pessoas", chave), ::pessoasDe)

    override fun conversas(chave: String): Resposta<List<Conversa>> =
        pedirJson(pedido("GET", "/api/v1/conversas", chave), ::conversasDe)

    override fun criarDupla(chave: String, com: Long): Resposta<Conversa> {
        val corpo = JSONObject().put("tipo", "dupla").put("com", com)
        return pedirJson(pedido("POST", "/api/v1/conversas", chave, json(corpo)), ::conversaCriada)
    }

    override fun criarGrupo(chave: String, nome: String, pessoas: List<Long>): Resposta<Conversa> {
        val corpo = JSONObject().put("tipo", "grupo").put("nome", nome).put("pessoas", ids(pessoas))
        return pedirJson(pedido("POST", "/api/v1/conversas", chave, json(corpo)), ::conversaCriada)
    }

    override fun membros(chave: String, conversa: Long): Resposta<List<Membro>> =
        pedirJson(pedido("GET", "/api/v1/conversas/$conversa/membros", chave), ::membrosDe)

    override fun porPessoas(chave: String, conversa: Long, pessoas: List<Long>): Resposta<Unit> {
        val corpo = JSONObject().put("pessoas", ids(pessoas))
        return pedirSemCorpo(pedido("POST", "/api/v1/conversas/$conversa/membros", chave, json(corpo)))
    }

    override fun tirar(chave: String, conversa: Long, pessoa: Long): Resposta<Unit> =
        pedirSemCorpo(pedido("DELETE", "/api/v1/conversas/$conversa/membros/$pessoa", chave))

    override fun mensagens(chave: String, conversa: Long, antes: Long?, depois: Long?, limite: Int): Resposta<Pagina> {
        val busca = buildString {
            if (antes != null) append("antes=").append(antes).append('&')
            if (depois != null) append("depois=").append(depois).append('&')
            append("limite=").append(limite)
        }
        return pedirJson(pedido("GET", "/api/v1/conversas/$conversa/mensagens?$busca", chave), ::paginaDe)
    }

    override fun enviarTexto(chave: String, conversa: Long, idLocal: String, texto: String): Resposta<Mensagem> =
        enviar(chave, conversa, JSONObject().put("idLocal", idLocal).put("texto", texto))

    override fun enviarArquivo(chave: String, conversa: Long, idLocal: String, arquivo: String): Resposta<Mensagem> =
        enviar(chave, conversa, JSONObject().put("idLocal", idLocal).put("arquivo", arquivo))

    override fun lida(chave: String, conversa: Long, ate: Long): Resposta<Unit> =
        pedirSemCorpo(pedido("POST", "/api/v1/conversas/$conversa/lida", chave, json(JSONObject().put("ate", ate))))

    override fun subirArquivo(
        chave: String,
        nome: String,
        tipo: String,
        tamanho: Long,
        abrir: () -> InputStream,
    ): Resposta<Arquivo> {
        val corpo = object : RequestBody() {
            override fun contentType() = tipo.toMediaTypeOrNull() ?: OCTET_STREAM

            override fun contentLength() = tamanho

            // O fluxo é aberto a cada escrita (um pedido repetido volta ao começo do arquivo) e lido em blocos de
            // 8 KiB: o arquivo nunca está inteiro na memória. Um arquivo que acaba antes do [tamanho] é uma falha. O
            // que tem mais que ele também: o último pedaço só vai depois de conferir que o arquivo acaba nele, então o
            // corpo nunca fica completo e o servidor nunca guarda um arquivo cortado.
            override fun writeTo(sink: BufferedSink) {
                abrir().use { entrada ->
                    val bloco = ByteArray(BLOCO)
                    var falta = tamanho
                    if (falta == 0L) conferirOFim(entrada)
                    while (falta > 0) {
                        val lidos = entrada.read(bloco, 0, minOf(bloco.size.toLong(), falta).toInt())
                        if (lidos < 0) throw EOFException("o arquivo acabou antes do tamanho")
                        falta -= lidos
                        if (falta == 0L) conferirOFim(entrada)
                        sink.write(bloco, 0, lidos)
                    }
                }
            }

            private fun conferirOFim(entrada: InputStream) {
                if (entrada.read() >= 0) throw IOException("o arquivo passa do tamanho")
            }
        }
        val pedido = pedido("POST", "/api/v1/arquivos", chave, corpo, nomeDoArquivo = nome)
        return pedirJson(pedido) { arquivoDe(it.getJSONObject("arquivo")) }
    }

    override fun subirMiniatura(chave: String, arquivo: String, jpeg: ByteArray): Resposta<Unit> =
        pedirSemCorpo(pedido("PUT", "/api/v1/arquivos/$arquivo/miniatura", chave, jpeg.toRequestBody(JPEG)))

    override fun baixarArquivo(chave: String, arquivo: String, destino: File): Resposta<Unit> =
        baixar(pedido("GET", "/api/v1/arquivos/$arquivo", chave), destino)

    override fun baixarMiniatura(chave: String, arquivo: String, destino: File): Resposta<Unit> =
        baixar(pedido("GET", "/api/v1/arquivos/$arquivo/miniatura", chave), destino)

    override fun bilhete(chave: String): Resposta<String> =
        pedirJson(pedido("POST", "/api/v1/eventos/bilhete", chave, ByteArray(0).toRequestBody(null))) {
            it.getString("bilhete")
        }

    private fun enviar(chave: String, conversa: Long, corpo: JSONObject): Resposta<Mensagem> =
        pedirJson(pedido("POST", "/api/v1/conversas/$conversa/mensagens", chave, json(corpo))) {
            mensagemDe(it.getJSONObject("mensagem"))
        }

    private fun conversaCriada(json: JSONObject): Conversa = conversaDe(json.getJSONObject("conversa"))

    private fun json(corpo: JSONObject): RequestBody = corpo.toString().toRequestBody(JSON_UTF8)

    private fun ids(pessoas: List<Long>): JSONArray = JSONArray().also { vetor -> pessoas.forEach { vetor.put(it) } }

    // O pedido com a chave e o User-Agent, montado só na hora de fazer (o endereço é lido então): um endereço que não
    // vale lança IllegalArgumentException, que o [executar] pega como falta de rede.
    private fun pedido(
        metodo: String,
        caminho: String,
        chave: String,
        corpo: RequestBody? = null,
        nomeDoArquivo: String? = null,
    ): () -> Request = {
        val montando = Request.Builder()
            .url(base() + caminho)
            .method(metodo, corpo)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $chave")
        if (nomeDoArquivo != null) montando.header("X-Arquivo-Nome", nomeNoCabecalho(nomeDoArquivo))
        montando.build()
    }

    // 2xx lido por [ler] vira Ok (um corpo que não dá para ler vira Recusa com o status e ""); outro status vira
    // Recusa.
    private fun <T> pedirJson(pedido: () -> Request, ler: (JSONObject) -> T): Resposta<T> =
        executar(pedido) { resposta ->
            if (!resposta.isSuccessful) return@executar recusa(resposta)
            val texto = textoDoCorpo(resposta, LIMITE_DA_RESPOSTA) ?: return@executar Resposta.Recusa(resposta.code, "")
            try {
                Resposta.Ok(ler(JSONObject(texto.ifBlank { "{}" })))
            } catch (e: JSONException) {
                Resposta.Recusa(resposta.code, "")
            }
        }

    // 2xx vira Ok(Unit), sem ler o corpo (um 204 não tem); outro status vira Recusa.
    private fun pedirSemCorpo(pedido: () -> Request): Resposta<Unit> =
        executar(pedido) { resposta -> if (resposta.isSuccessful) Resposta.Ok(Unit) else recusa(resposta) }

    // O download grava em <destino>.parcial e só no fim troca pelo destino: uma falha em qualquer ponto apaga o
    // parcial e deixa o destino como estava. Uma falha ao gravar também vira SemRede.
    private fun baixar(pedido: () -> Request, destino: File): Resposta<Unit> {
        val parcial = File(destino.path + ".parcial")
        try {
            return executar(pedido) { resposta ->
                if (!resposta.isSuccessful) return@executar recusa(resposta)
                resposta.body.source().use { origem -> parcial.sink().buffer().use { it.writeAll(origem) } }
                if (!parcial.renameTo(destino)) throw IOException("o arquivo não foi gravado")
                Resposta.Ok(Unit)
            }
        } finally {
            parcial.delete()
        }
    }

    // Faz o pedido e entrega a resposta a [tratar]. A resposta é sempre fechada. Qualquer IOException ou
    // RuntimeException vira SemRede: o texto delas pode ter o endereço.
    private fun <T> executar(pedido: () -> Request, tratar: (Response) -> Resposta<T>): Resposta<T> =
        try {
            cliente.newCall(pedido()).execute().use(tratar)
        } catch (e: IOException) {
            Resposta.SemRede
        } catch (e: RuntimeException) {
            Resposta.SemRede
        }

    private fun recusa(resposta: Response): Resposta.Recusa =
        recusaDoCorpo(resposta.code, textoDoCorpo(resposta, LIMITE_DO_ERRO) ?: "")

    // O nome em UTF-8 com percent-encoding: só as letras, os números e "-", ".", "_" e "~" ficam como são.
    private fun nomeNoCabecalho(nome: String): String = buildString {
        for (byte in nome.toByteArray(Charsets.UTF_8)) {
            val c = byte.toInt() and 0xFF
            val livre = c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code ||
                c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code
            if (livre) append(c.toChar()) else append('%').append(HEX[c shr 4]).append(HEX[c and 15])
        }
    }

    private companion object {
        const val BLOCO = 8 * 1024
        const val LIMITE_DA_RESPOSTA = 2L * 1024 * 1024
        const val LIMITE_DO_ERRO = 64L * 1024
        const val HEX = "0123456789ABCDEF"
        val JSON_UTF8 = "application/json; charset=utf-8".toMediaType()
        val JPEG = "image/jpeg".toMediaType()
        val OCTET_STREAM = "application/octet-stream".toMediaType()
    }
}
