package br.com.starsonic.phone.agenda

import br.com.starsonic.phone.chat.Resposta
import br.com.starsonic.phone.chat.recusaDoCorpo
import br.com.starsonic.phone.chat.textoDoCorpo
import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** A lista da empresa no servidor do chat (`docs/chat-protocolo.md`, seção 14). Bloqueia: fora da thread principal. */
interface ListaApi {
    /**
     * `GET /api/v1/empresa/contatos`, com a [chave] do aparelho e a [versao] da lista que o celular tem (null ou "":
     * nenhuma). Ok: a lista nova (o 200; a versão "" é a empresa sem lista) ou a lista sem mudança (o 304). Um corpo
     * que não é a lista vale como [Resposta.SemRede].
     */
    fun buscar(chave: String, versao: String?): Resposta<ListaConferida>
}

/** A conferência que deu certo ([ListaApi.buscar]). */
sealed interface ListaConferida {
    /** O 200: a [lista] do servidor, com o lidaEm dela; a versão "" é a empresa sem lista. */
    data class Nova(val lista: ListaGuardada) : ListaConferida

    /**
     * O 304: a lista do celular não mudou. [lidaEm] é a hora da última leitura boa dela no servidor (o cabeçalho
     * `Lista-Lida-Em`, em ms desde 1970), que muda a cada leitura, mesmo com a mesma lista; null sem o cabeçalho.
     */
    data class SemMudanca(val lidaEm: Long?) : ListaConferida
}

/**
 * O [ListaApi] de verdade (OkHttp), com o cliente do chat ([br.com.starsonic.phone.chat.clienteDoChat]). O [base] é
 * lido a cada pedido (o gancho de teste do emulador troca o endereço); o [userAgent] é o do app. A versão vai no
 * `If-None-Match`, entre aspas, como o `ETag` do servidor. O gzip fica com a OkHttp: ela o pede e descompacta. O 304
 * traz a hora da última leitura no `Lista-Lida-Em`.
 *
 * O corpo é lido até 16 MiB mais 1 KiB (o descompactado: o servidor aceita o JSON dos contatos até 16 MiB, e o corpo
 * tem a versão e o lidaEm em volta dele) e o de um erro até 64 KiB, pela mesma leitura do OkConversasApi
 * ([textoDoCorpo]). Um corpo maior, ou que não é a lista ([lerListaJson]: cortado, outro JSON, mais de 10.000
 * contatos), vale como [Resposta.SemRede]. Uma falha de conexão, de tempo ou de TLS, e um endereço que não vale,
 * também, sem o texto da exceção (ele pode ter o endereço). Nada vai a log.
 */
class OkListaApi(
    private val cliente: OkHttpClient,
    private val base: () -> String,
    private val userAgent: String,
) : ListaApi {
    override fun buscar(chave: String, versao: String?): Resposta<ListaConferida> =
        try {
            cliente.newCall(pedido(chave, versao)).execute().use(::ler)
        } catch (e: IOException) {
            Resposta.SemRede
        } catch (e: RuntimeException) {
            Resposta.SemRede
        }

    // O pedido, montado só na hora de fazer (o endereço é lido então): um endereço que não vale lança
    // IllegalArgumentException, que o [buscar] pega como falta de rede. Sem o Accept-Encoding: com ele, a OkHttp não
    // descompactaria o gzip.
    private fun pedido(chave: String, versao: String?): Request {
        val montando = Request.Builder()
            .url(base() + CAMINHO)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $chave")
        if (!versao.isNullOrEmpty()) montando.header("If-None-Match", "\"$versao\"")
        return montando.build()
    }

    // O 304 é a lista sem mudança, com a hora do Lista-Lida-Em; o 2xx, a lista do corpo; outro status, a recusa, com
    // o "erro" do corpo.
    private fun ler(resposta: Response): Resposta<ListaConferida> {
        if (resposta.code == 304) return Resposta.Ok(ListaConferida.SemMudanca(lidaEmDo(resposta)))
        if (!resposta.isSuccessful) return recusaDoCorpo(resposta.code, textoDoCorpo(resposta, LIMITE_DO_ERRO) ?: "")
        val lista = textoDoCorpo(resposta, LIMITE_DA_LISTA)?.let(::lerListaJson) ?: return Resposta.SemRede
        return Resposta.Ok(ListaConferida.Nova(lista))
    }

    // A hora do cabeçalho Lista-Lida-Em (ms desde 1970); null sem ele, ou com um valor que não é uma hora.
    private fun lidaEmDo(resposta: Response): Long? = resposta.header(LIDA_EM)?.toLongOrNull()?.takeIf { it > 0 }

    private companion object {
        const val CAMINHO = "/api/v1/empresa/contatos"
        const val LIDA_EM = "Lista-Lida-Em"
        const val LIMITE_DA_LISTA = 16L * 1024 * 1024 + 1024
        const val LIMITE_DO_ERRO = 64L * 1024
    }
}
