package br.com.starsonic.phone.chat

import java.io.ByteArrayOutputStream
import java.util.Locale

// A foto sai sem o lugar onde foi tirada (spec 4.2): os dados de GPS saem dos bytes da foto, sem decodificar a imagem
// (nada da imagem muda), e nada fica depois do fim dela. São os bytes, e não o tipo que o app declara, que dizem o que
// é uma foto. E os pacotes de instalação, que o chat só deixa salvar.

/** Os bytes do começo de um arquivo que bastam ao [tipoDaFoto]. */
internal const val BYTES_DO_TIPO_DA_FOTO = 12

/**
 * O tipo da foto que os primeiros [bytes] de um arquivo mostram: "image/jpeg", "image/png", "image/webp" ou
 * "image/gif"; null para o resto. É ele, e não o tipo que o app declarou ("image/jpg", "application/octet-stream"…),
 * que decide se um anexo sobe como foto (sem o GPS, com a miniatura) e com que tipo; o que não é foto sobe com o tipo
 * declarado.
 */
fun tipoDaFoto(bytes: ByteArray): String? = when {
    comeca(bytes, ASSINATURA_JPEG) -> "image/jpeg"
    comeca(bytes, ASSINATURA_PNG) -> "image/png"
    comeca(bytes, RIFF) && comeca(bytes, WEBP, em = 8) -> "image/webp"
    comeca(bytes, GIF87A) || comeca(bytes, GIF89A) -> "image/gif"
    else -> null
}

/**
 * A foto [bytes] sem os dados do lugar onde foi tirada, e sem nada depois do fim da imagem. O formato vem dos bytes
 * ([tipoDaFoto]):
 * - **o JPEG:** os segmentos até o SOS. No APP1 do Exif, o IFD de GPS fica vazio: os valores de cada entrada (os que
 *   passam de 4 bytes, no offset deles) e as entradas são zerados, e a contagem vai a 0; o resto do Exif (a orientação)
 *   fica. Um Exif que não se lê inteiro (um offset para fora, um tipo que não existe no IFD de GPS) sai todo. O APP1 do
 *   XMP sai, o APP13 do Photoshop (o IPTC, com a cidade e o país, e os blocos de Exif e de XMP dele) também, e o índice
 *   MPF (das imagens que vêm depois do fim) também. Do SOS até o EOI da imagem, os bytes ficam
 *   iguais; o fim é achado pelos segmentos (nos dados da varredura, o 0xFF 0x00 e os RSTn são dados, e um segmento
 *   entre as varreduras é pulado pelo tamanho dele), e o que vem depois do EOI sai: o vídeo de uma foto com movimento,
 *   o mapa de ganho do Ultra HDR, qualquer resto. Os metadados entre as varreduras passam pela mesma regra. Antes da
 *   imagem, o lixo e os 0xFF antes de um marcador são pulados, como o decodificador os pula.
 * - **o PNG:** chunk por chunk. Saem o `eXIf` e os textos do XMP (`XML:com.adobe.xmp`) e os do Exif que o ImageMagick
 *   guarda ("Raw profile type …"). O que vem depois do IEND sai.
 * - **o WebP:** chunk por chunk do RIFF. Saem o `EXIF` e o `XMP `, as marcas deles no VP8X são zeradas, o que passa do
 *   tamanho do RIFF sai, e o tamanho é refeito.
 *
 * Um segmento ou chunk que passa do fim sai, com o que vem depois dele (o arquivo acabou no meio dele); no JPEG, a
 * imagem cortada no meio, sem o EOI, fica como está. Um GIF e os bytes que não são de uma foto saem como estão.
 */
fun semGps(bytes: ByteArray): ByteArray = when (tipoDaFoto(bytes)) {
    "image/jpeg" -> jpegSemGps(bytes)
    "image/png" -> pngSemGps(bytes)
    "image/webp" -> webpSemGps(bytes)
    else -> bytes
}

/**
 * O arquivo é um pacote de instalação do Android (spec 4.2), que o chat só deixa salvar: um nome que acaba em `.apk`,
 * `.apks` ou `.xapk` (sem caixa e sem as marcas de direção), ou o tipo dos pacotes do Android.
 */
fun ehPacote(nome: String, tipo: String): Boolean {
    val limpo = semDirecao(nome).lowercase(Locale.ROOT)
    return EXTENSOES_DE_PACOTE.any { limpo.endsWith(it) } || tipoSemParametros(tipo) == TIPO_DE_PACOTE
}

private val EXTENSOES_DE_PACOTE = listOf(".apk", ".apks", ".xapk")
private const val TIPO_DE_PACOTE = "application/vnd.android.package-archive"

// --- O JPEG ---

// O SOI e o começo do primeiro marcador (a assinatura de um JPEG, como a do `file`).
private val ASSINATURA_JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
private const val SOI = 0xD8
private const val SOS = 0xDA
private const val EOI = 0xD9
private const val APP1 = 0xE1
private const val APP2 = 0xE2
private const val APP13 = 0xED
private val RST = 0xD0..0xD7
private val APPS = 0xE0..0xEF

// O APP1 do Exif começa com "Exif\0\0", e o TIFF vem depois; o do XMP, com o endereço dele (o estendido também); o
// APP2 do índice MPF, com "MPF\0".
private val EXIF = latin1("Exif\u0000")
private const val TIFF_NO_APP1 = 4 + 6
private val XMP = latin1("http://ns.adobe.com/xap/1.0/")
private val XMP_ESTENDIDO = latin1("http://ns.adobe.com/xmp/extension/")
private val MPF = latin1("MPF\u0000")

private fun jpegSemGps(b: ByteArray): ByteArray {
    val saida = ByteArrayOutputStream(b.size)
    saida.write(b, 0, 2)
    var p = 2
    // A primeira varredura (o SOS) já começou: o que não é um marcador é dado da imagem, e fica.
    var naImagem = false
    while (true) {
        if (naImagem) {
            val proximo = proximoMarcador(b, p)
            saida.write(b, p, proximo - p)
            p = proximo
            // Sem o EOI (a imagem cortada no meio), o resto já ficou.
            if (p >= b.size) break
        } else {
            // Antes da imagem, o lixo antes de um marcador e os 0xFF de preenchimento ficam de fora.
            while (p < b.size && u8(b, p) != 0xFF) p++
            while (p + 1 < b.size && u8(b, p + 1) == 0xFF) p++
            if (p + 1 >= b.size) break
        }
        val marcador = u8(b, p + 1)
        when {
            // O fim da imagem: o que vem depois dele sai.
            marcador == EOI -> {
                saida.write(b, p, 2)
                break
            }
            marcador == 0x00 -> p += 2
            marcador == 0x01 || marcador == SOI || marcador in RST -> {
                saida.write(b, p, 2)
                p += 2
            }
            else -> {
                val fim = fimDoSegmento(b, p)
                if (fim == null) {
                    // O segmento passa do fim: antes da imagem, não há nada depois dele; na imagem, ela foi cortada
                    // no meio, e o resto fica, menos um segmento de metadados.
                    if (naImagem && marcador !in APPS) saida.write(b, p, b.size - p)
                    break
                }
                when (marcador) {
                    // O APP13 do Photoshop (o IPTC, com a cidade e o país, e os blocos de Exif e de XMP) sai inteiro.
                    APP13 -> {}
                    APP1, APP2 -> segmentoSemLugar(b.copyOfRange(p, fim))?.let { saida.write(it) }
                    else -> saida.write(b, p, fim - p)
                }
                if (marcador == SOS) naImagem = true
                p = fim
            }
        }
    }
    return saida.toByteArray()
}

// Na imagem, a partir de [inicio]: onde começa o próximo marcador (o 0xFF dele), ou o fim. Nos dados da varredura, o
// 0xFF 0x00 e os RSTn são dados, e um 0xFF antes de outro 0xFF é enchimento.
private fun proximoMarcador(b: ByteArray, inicio: Int): Int {
    var q = inicio
    while (q + 1 < b.size) {
        if (u8(b, q) == 0xFF) {
            val depois = u8(b, q + 1)
            if (depois != 0x00 && depois != 0xFF && depois !in RST) return q
        }
        q++
    }
    return b.size
}

// O fim do segmento do marcador em [p], pelo tamanho dele; null se ele passa do fim.
private fun fimDoSegmento(b: ByteArray, p: Int): Int? {
    if (p + 4 > b.size) return null
    val fim = p + 2 + u16(b, p + 2, intel = false)
    return if (fim < p + 4 || fim > b.size) null else fim
}

// Um APP1 ou APP2 inteiro (do marcador ao fim), como ele fica: o Exif sem o GPS; o XMP e o índice MPF (das imagens que
// vêm depois do fim, que saem) fora (null); o resto como está.
private fun segmentoSemLugar(segmento: ByteArray): ByteArray? {
    val app1 = u8(segmento, 1) == APP1
    return when {
        app1 && comeca(segmento, EXIF, em = 4) -> exifSemGps(segmento)
        app1 && (comeca(segmento, XMP, em = 4) || comeca(segmento, XMP_ESTENDIDO, em = 4)) -> null
        !app1 && comeca(segmento, MPF, em = 4) -> null
        else -> segmento
    }
}

/** A tag do GPSInfo no IFD0: o offset do IFD de GPS. */
private const val GPS_INFO = 0x8825

/** Os bytes de um valor de cada tipo do TIFF (o índice é o tipo; 0, um tipo que não existe). */
private val BYTES_DO_TIPO = intArrayOf(0, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8, 4)

// O Exif do [segmento] (um APP1, que muda aqui mesmo) com o IFD de GPS vazio. null: ele não se lê inteiro.
private fun exifSemGps(segmento: ByteArray): ByteArray? {
    if (segmento.size < TIFF_NO_APP1 + 8) return null
    val intel = when (latin1(segmento, TIFF_NO_APP1, 2)) {
        "II" -> true
        "MM" -> false
        else -> return null
    }
    val tiff = Tiff(segmento, TIFF_NO_APP1, intel)
    if (tiff.curto(2) != 42) return null
    val ifd0 = tiff.longo(4)
    if (!tiff.cabe(ifd0, 2)) return null
    val entradas = tiff.curto(ifd0)
    if (!tiff.cabe(ifd0 + 2, entradas * 12L)) return null
    for (i in 0 until entradas) {
        val entrada = ifd0 + 2 + i * 12L
        if (tiff.curto(entrada) == GPS_INFO && !tiff.esvaziar(tiff.longo(entrada + 8))) return null
    }
    return segmento
}

/**
 * O TIFF de um Exif dentro de [b], a partir de [inicio] e até o fim: os offsets contam do [inicio], e os números (o
 * SHORT, [curto], e o LONG, [longo]) vêm na ordem do cabeçalho ([intel]: II, o byte menor primeiro).
 */
private class Tiff(private val b: ByteArray, private val inicio: Int, private val intel: Boolean) {
    private val tamanho = (b.size - inicio).toLong()

    /** Os [bytes] a partir do [offset] estão dentro do TIFF. */
    fun cabe(offset: Long, bytes: Long): Boolean = offset >= 0 && bytes >= 0 && offset + bytes <= tamanho

    fun curto(offset: Long): Int = u16(b, inicio + offset.toInt(), intel)

    fun longo(offset: Long): Long = u32(b, inicio + offset.toInt(), intel)

    /**
     * O IFD de GPS do [ifd] fica vazio: o valor de cada entrada que passa de 4 bytes (no offset dele) e as entradas são
     * zerados, e a contagem vai a 0 (o "próximo IFD", logo depois dela, fica 0). Tudo é conferido antes de zerar.
     * false: ele não se lê inteiro.
     */
    fun esvaziar(ifd: Long): Boolean {
        if (!cabe(ifd, 2)) return false
        val entradas = curto(ifd)
        if (!cabe(ifd + 2, entradas * 12L)) return false
        val valores = mutableListOf<Pair<Long, Long>>()
        for (i in 0 until entradas) {
            val entrada = ifd + 2 + i * 12L
            val porValor = BYTES_DO_TIPO.getOrElse(curto(entrada + 2)) { 0 }
            if (porValor == 0) return false
            val bytes = porValor * longo(entrada + 4)
            if (bytes <= 4) continue
            val offset = longo(entrada + 8)
            if (!cabe(offset, bytes)) return false
            valores += offset to bytes
        }
        for ((offset, bytes) in valores) zerar(offset, bytes)
        zerar(ifd, 2 + entradas * 12L)
        return true
    }

    private fun zerar(offset: Long, bytes: Long) = b.fill(0, inicio + offset.toInt(), inicio + (offset + bytes).toInt())
}

// --- O PNG ---

private val ASSINATURA_PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
private val TEXTOS_DO_PNG = setOf("tEXt", "zTXt", "iTXt")

private fun pngSemGps(b: ByteArray): ByteArray {
    val saida = ByteArrayOutputStream(b.size)
    saida.write(b, 0, ASSINATURA_PNG.size)
    var p = ASSINATURA_PNG.size
    // Cada chunk: o tamanho dos dados, o tipo, os dados e o CRC (os que ficam vão inteiros, com o CRC deles).
    while (p + 12 <= b.size) {
        val fim = p + 12 + u32(b, p, intel = false)
        if (fim > b.size) break
        val tipo = latin1(b, p + 4, 4)
        if (!pngComLugar(tipo, b, p + 8, fim.toInt() - 4)) saida.write(b, p, fim.toInt() - p)
        p = fim.toInt()
        if (tipo == "IEND") break
    }
    return saida.toByteArray()
}

// O chunk do PNG que pode ter o lugar: o Exif, e os textos do XMP e do Exif do ImageMagick (os dados de [inicio] a
// [fim] começam com a palavra-chave do texto, até o primeiro 0).
private fun pngComLugar(tipo: String, b: ByteArray, inicio: Int, fim: Int): Boolean {
    if (tipo == "eXIf") return true
    if (tipo !in TEXTOS_DO_PNG) return false
    var zero = inicio
    while (zero < fim && b[zero] != 0.toByte()) zero++
    val palavra = latin1(b, inicio, zero - inicio)
    return palavra == "XML:com.adobe.xmp" || palavra.startsWith("Raw profile type")
}

// --- O WebP ---

private val RIFF = latin1("RIFF")
private val WEBP = latin1("WEBP")

// --- O GIF (ele não tem GPS, e sai como está) ---

private val GIF87A = latin1("GIF87a")
private val GIF89A = latin1("GIF89a")

// As marcas do Exif e do XMP no VP8X (o primeiro byte dos dados dele).
private const val MARCA_EXIF = 0x08
private const val MARCA_XMP = 0x04

private fun webpSemGps(b: ByteArray): ByteArray {
    // O que passa do tamanho do RIFF não é do WebP, e sai.
    val fimDoRiff = minOf(b.size.toLong(), 8 + u32(b, 4, intel = true)).toInt()
    val saida = ByteArrayOutputStream(b.size)
    saida.write(b, 0, 12)
    var p = 12
    // Cada chunk: o tipo, o tamanho dos dados, os dados e um byte de enchimento depois de um tamanho ímpar.
    while (p + 8 <= fimDoRiff) {
        val tamanho = u32(b, p + 4, intel = true)
        val fimDosDados = p + 8 + tamanho
        if (fimDosDados > fimDoRiff) break
        val fim = minOf(fimDosDados + (tamanho and 1), fimDoRiff.toLong()).toInt()
        val tipo = latin1(b, p, 4)
        when {
            tipo.uppercase() == "EXIF" || tipo.uppercase() == "XMP " -> {}
            tipo == "VP8X" && tamanho > 0 -> {
                val chunk = b.copyOfRange(p, fim)
                chunk[8] = (u8(chunk, 8) and (MARCA_EXIF or MARCA_XMP).inv()).toByte()
                saida.write(chunk)
            }
            else -> saida.write(b, p, fim - p)
        }
        p = fim
    }
    val limpo = saida.toByteArray()
    val tamanhoDoRiff = limpo.size - 8
    for (i in 0 until 4) limpo[4 + i] = (tamanhoDoRiff shr (8 * i)).toByte()
    return limpo
}

// --- Os bytes ---

private fun latin1(texto: String): ByteArray = texto.toByteArray(Charsets.ISO_8859_1)

private fun latin1(b: ByteArray, inicio: Int, bytes: Int): String = String(b, inicio, bytes, Charsets.ISO_8859_1)

private fun comeca(b: ByteArray, prefixo: ByteArray, em: Int = 0): Boolean =
    b.size >= em + prefixo.size && prefixo.indices.all { b[em + it] == prefixo[it] }

private fun u8(b: ByteArray, i: Int): Int = b[i].toInt() and 0xFF

private fun u16(b: ByteArray, i: Int, intel: Boolean): Int =
    if (intel) u8(b, i) or (u8(b, i + 1) shl 8) else (u8(b, i) shl 8) or u8(b, i + 1)

private fun u32(b: ByteArray, i: Int, intel: Boolean): Long {
    val alto = u16(b, if (intel) i + 2 else i, intel).toLong()
    val baixo = u16(b, if (intel) i else i + 2, intel).toLong()
    return (alto shl 16) or baixo
}
