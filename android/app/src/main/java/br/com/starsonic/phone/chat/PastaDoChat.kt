package br.com.starsonic.phone.chat

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

// A pasta do chat no cache do app (spec 6.2 e 7): as miniaturas, os arquivos abertos, as fotos da câmera e os
// temporários do envio, separados por pessoa. Tudo some na troca de pessoa e no Sair.

/**
 * A pasta do chat ([raiz] é o cacheDir/chat), com uma pasta para cada pessoa (o id dela no chat):
 * - `<pessoa>/<id do arquivo>/<nome>`: os arquivos baixados, com o nome deles ([nomeNaPasta]), para o "Abrir com";
 * - `<pessoa>/mini/<id do arquivo>.jpg`: as miniaturas baixadas;
 * - `<pessoa>/envio/`: os temporários do envio e as fotos da câmera.
 *
 * Só o [envio] (que cria a pasta) e o [limparTudo] tocam o disco. Um id de arquivo que não é o do protocolo nunca vira
 * um caminho ([ehIdDeArquivo]): ele lança IllegalArgumentException, sem o id no texto.
 */
class PastaDoChat(private val raiz: File) {
    /** A pasta da [pessoa]. */
    fun daPessoa(pessoa: Long): File = File(raiz, pessoa.toString())

    /** O arquivo [a] baixado pela [pessoa]: `<pessoa>/<id>/<nome na pasta>`. */
    fun arquivo(pessoa: Long, a: Arquivo): File = File(File(daPessoa(pessoa), doProtocolo(a.id)), nomeNaPasta(a.nome))

    /** A miniatura do [arquivo] (o id dele) baixada pela [pessoa]: `<pessoa>/mini/<id>.jpg`. */
    fun miniatura(pessoa: Long, arquivo: String): File =
        File(File(daPessoa(pessoa), MINIATURAS), "${doProtocolo(arquivo)}.jpg")

    /** A pasta dos temporários do envio e das fotos da câmera da [pessoa], já criada (a câmera grava nela). */
    fun envio(pessoa: Long): File = File(daPessoa(pessoa), ENVIO).apply { mkdirs() }

    /**
     * O arquivo da pasta do envio da [pessoa] que as [partes] do caminho de uma URI do FileProvider do app apontam (ele
     * entrega a pasta do chat como "chat", res/xml/file_paths.xml): só um arquivo direto dela,
     * "chat/<pessoa>/envio/<nome>", como a foto da câmera. null para qualquer outro caminho (outra pessoa, outra pasta,
     * um nome vazio, "." ou "..", uma barra no nome). Não toca o disco.
     */
    fun doEnvio(pessoa: Long, partes: List<String>): File? {
        if (partes.size != 4 || partes[0] != NO_PROVEDOR || partes[1] != pessoa.toString() || partes[2] != ENVIO) {
            return null
        }
        val nome = partes[3]
        if (nome.isEmpty() || nome == "." || nome == ".." || nome.any { it == '/' || it == '\\' || it == '\u0000' }) {
            return null
        }
        return File(File(daPessoa(pessoa), ENVIO), nome)
    }

    /**
     * Apaga as pastas de todas as pessoas (a troca de pessoa e o Sair). Nunca lança: a sessão chama na thread do estado
     * dela, e uma falha aqui deixaria a troca de pessoa pela metade. Nada vai a log (os nomes dos arquivos).
     */
    fun limparTudo() {
        try {
            raiz.deleteRecursively()
        } catch (_: Exception) {
            // O que não saiu agora sai na próxima limpeza.
        }
    }

    private fun doProtocolo(id: String): String {
        require(ehIdDeArquivo(id)) { "o id do arquivo não é o do protocolo" }
        return id
    }

    private companion object {
        const val MINIATURAS = "mini"
        const val ENVIO = "envio"

        /** O nome da pasta do chat nas URIs do FileProvider do app (o `name` do cache-path, res/xml/file_paths.xml). */
        const val NO_PROVEDOR = "chat"
    }
}

/** O id de um arquivo do protocolo: 32 caracteres hexadecimais (`docs/chat-protocolo.md`, seção 1). */
private val ID_DE_ARQUIVO = Regex("[0-9a-fA-F]{32}")

/** O [id] é o de um arquivo do protocolo: só ele vira o nome de uma pasta ("..", "mini" ou "envio" nunca). */
internal fun ehIdDeArquivo(id: String): Boolean = ID_DE_ARQUIVO.matches(id)

/**
 * O nome na pasta cabe em 200 bytes de UTF-8: o Android aceita 255, e o download grava antes o "<nome>.parcial". Os
 * 120 caracteres que o servidor deixa podem passar disso (um emoji tem 4 bytes).
 */
private const val MAX_BYTES_DO_NOME = 200

/** Os caracteres que nunca vão num nome (os do servidor, e as barras). */
private const val PROIBIDOS = "/\\:*?\"<>|"

/**
 * O [nome] de um arquivo na pasta do chat: sem as marcas de direção ([semDirecao]), sem `/ \ : * ? " < > |`, sem os
 * caracteres de controle e sem os pontos e espaços das pontas, como o servidor guarda um nome ("." e ".." nunca saem da
 * pasta). Um nome de mais de 200 bytes em UTF-8 fica com o começo que cabe e a extensão. Um nome que fica vazio vira
 * "arquivo".
 */
fun nomeNaPasta(nome: String): String {
    val limpo = semPontas(semDirecao(nome).filterNot { it in PROIBIDOS || Character.isISOControl(it) })
    return semPontas(cortado(limpo)).ifEmpty { "arquivo" }
}

private fun semPontas(nome: String): String = nome.trim { it == '.' || it == ' ' }

private fun bytesEmUtf8(texto: String): Int = texto.toByteArray(Charsets.UTF_8).size

private fun bytesEmUtf8(pontoDeCodigo: Int): Int = when {
    pontoDeCodigo < 0x80 -> 1
    pontoDeCodigo < 0x800 -> 2
    pontoDeCodigo < 0x10000 -> 3
    else -> 4
}

// O nome em até 200 bytes de UTF-8: o começo que cabe, ponto de código por ponto de código, e a extensão (a do último
// ponto, se ela tem menos da metade disso).
private fun cortado(nome: String): String {
    if (bytesEmUtf8(nome) <= MAX_BYTES_DO_NOME) return nome
    val ponto = nome.lastIndexOf('.')
    val depoisDoPonto = if (ponto > 0) nome.substring(ponto) else ""
    val extensao = if (bytesEmUtf8(depoisDoPonto) < MAX_BYTES_DO_NOME / 2) depoisDoPonto else ""
    var restam = MAX_BYTES_DO_NOME - bytesEmUtf8(extensao)
    val comeco = StringBuilder()
    var i = 0
    val fimDaBase = nome.length - extensao.length
    while (i < fimDaBase) {
        val pontoDeCodigo = nome.codePointAt(i)
        restam -= bytesEmUtf8(pontoDeCodigo)
        if (restam < 0) break
        comeco.appendCodePoint(pontoDeCodigo)
        i += Character.charCount(pontoDeCodigo)
    }
    return comeco.toString() + extensao
}

/**
 * O [tamanho] que o app diz de um anexo, se ele vale para o upload; null: o anexo é copiado e medido ([copiarEMedir]).
 * Um tamanho de 0 ou menos vale como o que o app não diz: um app que erra (ou não sabe) diz 0 para um arquivo que não
 * está vazio, e ele subiria vazio, sem erro nenhum; a cópia de um arquivo vazio de verdade não custa nada.
 */
fun tamanhoDito(tamanho: Long): Long? = tamanho.takeIf { it > 0 }

/** Os blocos da cópia: o arquivo nunca fica inteiro na memória. */
private const val BLOCO = 8 * 1024

/**
 * Copia a [entrada] para o [destino] e devolve quantos bytes ela tinha (o app que não diz o tamanho). Passou do
 * [limite]: a leitura para, o [destino] sai, e volta null. Uma falha no meio também tira o [destino], e passa adiante.
 * A [entrada] não é fechada aqui.
 */
fun copiarEMedir(entrada: InputStream, destino: File, limite: Long): Long? {
    var total = 0L
    try {
        FileOutputStream(destino).use { saida ->
            val bloco = ByteArray(BLOCO)
            while (true) {
                val lidos = entrada.read(bloco)
                if (lidos < 0) break
                total += lidos
                if (total > limite) break
                saida.write(bloco, 0, lidos)
            }
        }
    } catch (e: Exception) {
        destino.delete()
        throw e
    }
    if (total <= limite) return total
    destino.delete()
    return null
}
