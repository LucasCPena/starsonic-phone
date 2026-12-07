package br.com.starsonic.phone.agenda

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import org.json.JSONException
import org.json.JSONObject

/** A dona é o SHA-256 da chave da ligação, em hexadecimal: a lista vale só com essa ligação. */
fun donaDa(chave: String): String {
    val resumo = MessageDigest.getInstance("SHA-256").digest(chave.toByteArray(Charsets.UTF_8))
    return buildString(resumo.size * 2) {
        for (byte in resumo) {
            val b = byte.toInt() and 0xFF
            append(HEX[b shr 4]).append(HEX[b and 15])
        }
    }
}

private const val HEX = "0123456789abcdef"

/**
 * O arquivo da lista da empresa ([arquivo]: o lista-da-empresa.json no armazenamento privado do app, fora do cache), em
 * JSON: `{"dona", "versao", "lidaEm", "contatos": [{"nome", "numero", "obs"}]}`. A dona ([donaDa]) amarra a lista à
 * ligação ao chat que a recebeu; a chave nunca vai ao arquivo. O arquivo só é procurado no primeiro uso: criar o
 * [ArquivoDaLista] não toca o disco. Lê e grava o disco: fora da thread principal, uma coisa de cada vez.
 */
class ArquivoDaLista(arquivo: () -> File) {
    private val caminho: File by lazy(arquivo)

    // O temporário da gravação, ao lado do arquivo.
    private val temporario: File
        get() = File(caminho.path + ".tmp")

    /** A lista gravada para a [dona], ou null. Com outra dona, ou com o arquivo ilegível, apaga o arquivo e dá null. */
    fun ler(dona: String): ListaGuardada? {
        if (!caminho.exists()) return null
        val lista = try {
            val json = JSONObject(caminho.readText(Charsets.UTF_8))
            if (json.opt(DONA) == dona) listaDe(json) else null
        } catch (e: IOException) {
            null
        } catch (e: JSONException) {
            null
        }
        if (lista == null) apagar()
        return lista
    }

    /**
     * Grava a [lista] da [dona] de uma vez: num temporário ao lado, no disco de verdade (fsync), que toma o lugar do
     * arquivo no fim. Uma gravação cortada no meio, ou o celular desligando logo depois, não estraga a lista de antes.
     * Lança IOException, e aí o arquivo de antes fica como estava, e o temporário sai.
     */
    fun gravar(dona: String, lista: ListaGuardada) {
        val texto = jsonDa(lista).put(DONA, dona).toString()
        val gravando = temporario
        try {
            caminho.parentFile?.mkdirs()
            FileOutputStream(gravando).use { saida ->
                saida.write(texto.toByteArray(Charsets.UTF_8))
                saida.fd.sync()
            }
            if (!gravando.renameTo(caminho)) throw IOException("a lista não foi gravada")
        } catch (e: IOException) {
            gravando.delete()
            throw e
        }
    }

    /** Tira a lista do disco: o arquivo e o temporário de uma gravação que não acabou (ele também tem a lista). */
    fun apagar() {
        caminho.delete()
        temporario.delete()
    }

    private companion object {
        const val DONA = "dona"
    }
}
