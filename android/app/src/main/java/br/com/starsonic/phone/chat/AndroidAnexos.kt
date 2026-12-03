package br.com.starsonic.phone.chat

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream

/** O arquivo tem até 25 MB, 26.214.400 bytes (`docs/chat-protocolo.md`, seção 6). */
internal const val MAX_ARQUIVO = 26_214_400L

/** Cada envio leva até 10 anexos (spec 4.1). */
internal const val MAX_ANEXOS = 10

/**
 * Um anexo pronto para subir: o [nome], o [tipo] e o [tamanho] do upload (o da foto já sem o GPS), o [abrir] de cada
 * tentativa (um fluxo novo, do começo do arquivo, que quem lê fecha), a [miniatura] JPEG de uma foto (null sem ela) e
 * o [descartar], que apaga o temporário dele e nunca lança.
 */
data class Preparado(
    val nome: String,
    val tipo: String,
    val tamanho: Long,
    val abrir: () -> InputStream,
    val miniatura: ByteArray?,
    val descartar: () -> Unit,
) {
    /** Sem o nome e sem a imagem (nada disso vai a um log). */
    override fun toString(): String = "Preparado(tipo=$tipo, tamanho=$tamanho, miniatura=${miniatura?.size})"
}

/** Os anexos que a pessoa escolhe com os apps do próprio Android: a galeria, a câmera e os arquivos (spec 4.2). */
interface Anexos {
    /**
     * O nome, o tipo e o tamanho do anexo do endereço [uri]: o tamanho é -1 se o app que o deu não diz. null: ele não
     * lê. Pergunta ao app: fora da thread principal.
     */
    fun descrever(uri: String): AnexoEscolhido?

    /**
     * O [anexo] pronto para subir, com os temporários na pasta do envio da [pessoa]. null: ele não lê, ou passa de
     * 25 MB. Lê o arquivo: fora da thread principal.
     */
    fun preparar(anexo: AnexoEscolhido, pessoa: Long): Preparado?
}

/**
 * Os [Anexos] do Android, pelo ContentResolver: os endereços são os que os apps dão (o seletor de fotos, o dos
 * arquivos e o FileProvider da câmera), e os temporários ficam na pasta do envio da pessoa ([PastaDoChat.envio]).
 * - **Uma foto** ([ehFoto]) é lida inteira, até 25 MB, e vai sem o GPS ([semGps]) para um temporário. A miniatura é um
 *   JPEG de até 480 px no lado maior e até 200 KiB, já de pé (girada pela orientação do Exif) e com fundo branco no
 *   lugar da transparência; a foto que não decodifica vai sem ela.
 * - **Outro arquivo** nunca fica inteiro na memória: com o tamanho que o app diz, cada tentativa lê de novo do app;
 *   sem ele, uma cópia vai para um temporário, medida no caminho (acima de 25 MB, nada fica).
 *
 * Nada vai a log: nem o nome, nem a imagem.
 */
class AndroidAnexos(context: Context, private val pasta: PastaDoChat) : Anexos {
    private val resolver: ContentResolver = context.applicationContext.contentResolver

    override fun descrever(uri: String): AnexoEscolhido? = try {
        val endereco = Uri.parse(uri)
        var nome: String? = null
        var tamanho = -1L
        resolver.query(endereco, COLUNAS, null, null, null)?.use { linha ->
            if (linha.moveToFirst()) {
                val n = linha.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (n >= 0 && !linha.isNull(n)) nome = linha.getString(n)
                val t = linha.getColumnIndex(OpenableColumns.SIZE)
                if (t >= 0 && !linha.isNull(t)) tamanho = tamanhoDa(linha, t)
            }
        }
        val tipo = resolver.getType(endereco)
        AnexoEscolhido(
            uri,
            nome?.takeIf { it.isNotBlank() } ?: SEM_NOME,
            tipo?.takeIf { it.isNotBlank() } ?: SEM_TIPO,
            tamanho,
        )
    } catch (_: Exception) {
        null
    }

    // O tamanho que o app diz; um que não é um número, ou é negativo, é o que não diz (-1).
    private fun tamanhoDa(linha: Cursor, coluna: Int): Long = try {
        linha.getLong(coluna).takeIf { it >= 0 } ?: -1L
    } catch (_: Exception) {
        -1L
    }

    override fun preparar(anexo: AnexoEscolhido, pessoa: Long): Preparado? {
        if (anexo.tamanho > MAX_ARQUIVO) return null
        val endereco = Uri.parse(anexo.uri)
        return if (ehFoto(anexo.tipo)) {
            prepararAFoto(anexo, endereco, pessoa)
        } else {
            prepararOArquivo(anexo, endereco, pessoa)
        }
    }

    // A foto: lida inteira (até 25 MB), sem o GPS, num temporário, com a miniatura. A grande demais para a memória vale
    // como a que não lê.
    private fun prepararAFoto(anexo: AnexoEscolhido, endereco: Uri, pessoa: Long): Preparado? {
        val temporario = File.createTempFile(PREFIXO, SUFIXO, pasta.envio(pessoa))
        try {
            abrir(endereco).use { copiarEMedir(it, temporario, MAX_ARQUIVO) } ?: return null
            val foto = semGpsNoArquivo(temporario, anexo.tipo)
            val miniatura = miniaturaDe(foto)
            return Preparado(anexo.nome, anexo.tipo, foto.size.toLong(), { FileInputStream(temporario) }, miniatura) {
                apagar(temporario)
            }
        } catch (e: Exception) {
            apagar(temporario)
            throw e
        } catch (_: OutOfMemoryError) {
            apagar(temporario)
            return null
        }
    }

    // A foto do [arquivo] sem o GPS, gravada nele mesmo: os bytes dela, já limpos (os lidos saem da memória aqui).
    private fun semGpsNoArquivo(arquivo: File, tipo: String): ByteArray {
        val lidos = arquivo.readBytes()
        val limpos = semGps(lidos, tipo)
        if (limpos !== lidos) arquivo.writeBytes(limpos)
        return limpos
    }

    // Outro arquivo: com o tamanho que o app diz, cada tentativa lê de novo do app (e ele tem de abrir agora); sem o
    // tamanho, uma cópia medida num temporário.
    private fun prepararOArquivo(anexo: AnexoEscolhido, endereco: Uri, pessoa: Long): Preparado? {
        if (anexo.tamanho >= 0) {
            abrir(endereco).close()
            return Preparado(anexo.nome, anexo.tipo, anexo.tamanho, { abrir(endereco) }, null) {}
        }
        val temporario = File.createTempFile(PREFIXO, SUFIXO, pasta.envio(pessoa))
        val tamanho = try {
            abrir(endereco).use { copiarEMedir(it, temporario, MAX_ARQUIVO) }
        } catch (e: Exception) {
            apagar(temporario)
            throw e
        } ?: return null
        return Preparado(anexo.nome, anexo.tipo, tamanho, { FileInputStream(temporario) }, null) { apagar(temporario) }
    }

    private fun abrir(endereco: Uri): InputStream =
        resolver.openInputStream(endereco) ?: throw IOException("o app não deu o arquivo")

    /**
     * A miniatura da [foto] (spec 4.1): um JPEG de até 480 px no lado maior e até 200 KiB. null: a foto não decodifica
     * (ou não cabe na memória), e vai sem ela.
     */
    private fun miniaturaDe(foto: ByteArray): ByteArray? = try {
        decodificar(foto)?.let(::comprimir)
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    // O JPEG da [imagem] na qualidade 85, que desce de 10 em 10 até 40, até caber em 200 KiB; com 40 ainda grande, a
    // imagem diminui para 0,75 e tenta de novo.
    private fun comprimir(imagem: Bitmap): ByteArray? {
        var atual = imagem
        try {
            while (true) {
                for (qualidade in QUALIDADES) {
                    val jpeg = ByteArrayOutputStream()
                    atual.compress(Bitmap.CompressFormat.JPEG, qualidade, jpeg)
                    if (jpeg.size() <= MAX_MINIATURA) return jpeg.toByteArray()
                }
                val largura = (atual.width * REDUCAO).toInt()
                val altura = (atual.height * REDUCAO).toInt()
                if (largura < 1 || altura < 1) return null
                val menor = Bitmap.createScaledBitmap(atual, largura, altura, true)
                if (atual !== imagem) atual.recycle()
                atual = menor
            }
        } finally {
            if (atual !== imagem) atual.recycle()
            imagem.recycle()
        }
    }

    // A foto decodificada com o inSampleSize (o lado maior entre 480 e 960 px, ou o da foto), já de pé, em até 480 px,
    // e sem transparência. null: ela não decodifica.
    private fun decodificar(foto: ByteArray): Bitmap? {
        val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(foto, 0, foto.size, medidas)
        if (medidas.outWidth <= 0 || medidas.outHeight <= 0) return null
        val lado = maxOf(medidas.outWidth, medidas.outHeight)
        var amostra = 1
        while (lado / (amostra * 2) >= LADO_DA_MINIATURA) amostra *= 2
        val opcoes = BitmapFactory.Options().apply { inSampleSize = amostra }
        val lida = BitmapFactory.decodeByteArray(foto, 0, foto.size, opcoes) ?: return null
        val escala = minOf(1f, LADO_DA_MINIATURA.toFloat() / maxOf(lida.width, lida.height))
        val transformacao = Matrix().apply {
            setScale(escala, escala)
            deixarDePe(this, orientacaoDe(foto))
        }
        val dePe = Bitmap.createBitmap(lida, 0, 0, lida.width, lida.height, transformacao, true)
        if (dePe !== lida) lida.recycle()
        if (!dePe.hasAlpha()) return dePe
        // O JPEG não tem transparência: ela vira branco, e não preto.
        val branca = Bitmap.createBitmap(dePe.width, dePe.height, Bitmap.Config.ARGB_8888)
        Canvas(branca).apply {
            drawColor(Color.WHITE)
            drawBitmap(dePe, 0f, 0f, null)
        }
        dePe.recycle()
        return branca
    }

    // A orientação do Exif da foto (a do JPEG fica nele; o PNG e o WebP saem sem o Exif, e a miniatura segue a foto).
    private fun orientacaoDe(foto: ByteArray): Int = try {
        ExifInterface(ByteArrayInputStream(foto))
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }

    // O giro e o espelho de cada orientação do Exif, depois da escala.
    private fun deixarDePe(m: Matrix, orientacao: Int) {
        when (orientacao) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                m.postRotate(90f)
                m.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                m.postRotate(-90f)
                m.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(-90f)
        }
    }

    private fun apagar(arquivo: File) {
        try {
            arquivo.delete()
        } catch (_: Exception) {
            // Um temporário que fica sai com a pasta, na troca de pessoa ou no Sair.
        }
    }

    private companion object {
        val COLUNAS = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        const val SEM_NOME = "arquivo"
        const val SEM_TIPO = "application/octet-stream"
        const val PREFIXO = "anexo-"
        const val SUFIXO = ".tmp"
        const val LADO_DA_MINIATURA = 480
        const val MAX_MINIATURA = 204_800
        val QUALIDADES = intArrayOf(85, 75, 65, 55, 45, 40)
        const val REDUCAO = 0.75f
    }
}
