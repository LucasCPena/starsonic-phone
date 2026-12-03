package br.com.starsonic.phone.chat

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A foto sem o lugar (spec 4.2): os dados de GPS saem dos bytes do JPEG, do PNG e do WebP, sem decodificar a imagem.
 * Os bytes de cada caso são montados aqui. E os pacotes de instalação, que só se salvam.
 */
class FotosTest {
    // --- O JPEG ---

    @Test
    fun jpeg_oIfdDeGpsFicaVazio_aOrientacaoFica_oXmpSai_eAImagemFicaIgual() {
        for (ordem in listOf(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)) {
            val original = jpeg(exif(tiff(ordem)), xmp(), DQT)
            val limpo = semGps(original, "image/jpeg")
            // Só o XMP saiu: o Exif fica no lugar, com o mesmo tamanho.
            assertEquals(original.size - xmp().size, limpo.size)
            assertEquals(-1, indiceDe(limpo, XMP_ID))
            val antes = indiceDe(original, EXIF_ID) + EXIF_ID.size
            val tiff = indiceDe(limpo, EXIF_ID) + EXIF_ID.size
            val b = ByteBuffer.wrap(limpo).order(ordem)
            // O IFD de GPS tem 0 entradas, e as entradas (com o "S") e os racionais ficaram zerados.
            assertEquals(0, b.getShort(tiff + IFD_GPS).toInt())
            for (i in IFD_GPS until TAMANHO_DO_TIFF) assertEquals("byte $i do TIFF", 0, limpo[tiff + i].toInt())
            // O cabeçalho e o IFD0 ficam iguais: a Orientation continua 6, e o GPSInfo aponta para o IFD vazio.
            assertArrayEquals(original.copyOfRange(antes, antes + IFD_GPS), limpo.copyOfRange(tiff, tiff + IFD_GPS))
            assertEquals(ORIENTATION, b.getShort(tiff + 10).toInt())
            assertEquals(6, b.getShort(tiff + 18).toInt())
            // Os outros segmentos ficam, e os dados da imagem, do SOS em diante, são iguais.
            assertTrue(indiceDe(limpo, DQT) > 0)
            assertArrayEquals(doSos(original), doSos(limpo))
        }
    }

    @Test
    fun jpeg_comUmOffsetParaForaNoExif_oApp1ExifSaiInteiro() {
        val quebrados = listOf(
            tiff(ByteOrder.LITTLE_ENDIAN, gps = 5_000),                       // o IFD de GPS
            tiff(ByteOrder.BIG_ENDIAN, racionais = TAMANHO_DO_TIFF - 8),     // os racionais passam do fim
            tiff(ByteOrder.LITTLE_ENDIAN, ifd0 = 70_000),                     // o IFD0
            tiff(ByteOrder.BIG_ENDIAN).copyOf(IFD_GPS + 10),                  // o TIFF cortado no IFD de GPS
        )
        for (t in quebrados) {
            val limpo = semGps(jpeg(exif(t), DQT), "image/jpeg")
            assertArrayEquals(SOI + DQT + IMAGEM, limpo)
        }
    }

    @Test
    fun jpeg_oPreenchimentoEOLixoAntesDeUmMarcador_naoEscondemOExif() {
        // Os 0xFF de preenchimento antes de um marcador valem no JPEG; o lixo, o decodificador pula.
        val original = SOI + byteArrayOf(0x12, 0x34, FF, FF) + exif(tiff(ByteOrder.BIG_ENDIAN)) + DQT + IMAGEM
        val limpo = semGps(original, "image/jpeg")
        val tiff = indiceDe(limpo, EXIF_ID) + EXIF_ID.size
        assertEquals(0, ByteBuffer.wrap(limpo).getShort(tiff + IFD_GPS).toInt())
        assertArrayEquals(doSos(original), doSos(limpo))
    }

    // --- O PNG ---

    @Test
    fun png_oExifEOXmpSaem_eOsOutrosChunksFicamIguais() {
        val ihdr = chunk("IHDR", ByteBuffer.allocate(13).putInt(2).putInt(2).put(8).put(2).array())
        val texto = chunk("tEXt", latin1("Software\u0000Starsonic"))
        val comentario = chunk("iTXt", latin1("Comment\u0000\u0000\u0000\u0000\u0000Bom dia"))
        val idat = chunk("IDAT", byteArrayOf(0x78, 0x9C.toByte(), 0x63, 0x60, 0x00, 0x00, 0x00, 0x02, 0x00, 0x01))
        val iend = chunk("IEND", ByteArray(0))
        val xmp = chunk("iTXt", latin1("XML:com.adobe.xmp\u0000\u0000\u0000\u0000\u0000<x:xmpmeta/>"))
        val original = PNG + ihdr + chunk("eXIf", tiff(ByteOrder.BIG_ENDIAN)) + texto + xmp + comentario + idat + iend
        assertArrayEquals(PNG + ihdr + texto + comentario + idat + iend, semGps(original, "image/png"))
    }

    @Test
    fun png_oExifDoImageMagickNumTexto_tambemSai() {
        // O ImageMagick guarda o Exif (com o GPS) num texto "Raw profile type exif", em hexadecimal.
        val ihdr = chunk("IHDR", ByteBuffer.allocate(13).putInt(2).putInt(2).put(8).put(2).array())
        val iend = chunk("IEND", ByteArray(0))
        val original = PNG + ihdr + chunk("zTXt", latin1("Raw profile type exif\u0000\u0000x\u009C")) +
            chunk("tEXt", latin1("XML:com.adobe.xmp\u0000<x:xmpmeta/>")) + iend
        assertArrayEquals(PNG + ihdr + iend, semGps(original, "image/png"))
    }

    // --- O WebP ---

    @Test
    fun webp_oExifEOXmpSaem_asMarcasDoVp8xZeram_eOTamanhoDoRiffFicaCerto() {
        val iccp = riff("ICCP", ByteArray(5) { 7 })
        val vp8 = riff("VP8 ", ByteArray(11) { it.toByte() })
        val original = webp(
            vp8x(ICC or EXIF or XMP),
            iccp,
            vp8,
            riff("EXIF", tiff(ByteOrder.LITTLE_ENDIAN)),
            riff("XMP ", latin1("<x:xmpmeta><exif:GPSLatitude>23,32S</exif:GPSLatitude></x:xmpmeta>")),
        )
        assertArrayEquals(webp(vp8x(ICC), iccp, vp8), semGps(original, "image/webp"))
    }

    // --- O resto ---

    @Test
    fun oGifEUmArquivoQueNaoEFoto_saemIguais() {
        val gif = latin1("GIF89a") + byteArrayOf(2, 0, 2, 0, 0, 0, 0, 0x3B)
        assertArrayEquals(gif, semGps(gif, "image/gif"))
        val pdf = latin1("%PDF-1.4\n1 0 obj << >> endobj\n%%EOF")
        assertArrayEquals(pdf, semGps(pdf, "application/pdf"))
        // Um arquivo que não é foto sai como está, mesmo com os bytes de um JPEG (spec 4.2).
        val jpegComoPdf = jpeg(exif(tiff(ByteOrder.BIG_ENDIAN)), DQT)
        assertArrayEquals(jpegComoPdf, semGps(jpegComoPdf, "application/pdf"))
    }

    @Test
    fun ehPacote_oApkOApksEOXapk_semCaixaESemAsMarcasDeDirecao_ouOTipoDoAndroid() {
        assertTrue(ehPacote("App.APK", "application/octet-stream"))
        assertTrue(ehPacote("loja.xapk", "application/octet-stream"))
        assertTrue(ehPacote("Jogo.Apks", "application/zip"))
        assertTrue(ehPacote("Proposta\u202Efdp.apk", "application/pdf"))
        assertTrue(ehPacote("Atualizacao.ap\u202Ek", "application/octet-stream"))
        assertTrue(ehPacote("instalador", "Application/Vnd.Android.Package-Archive; x=1"))
        assertFalse(ehPacote("Proposta.pdf", "application/pdf"))
        assertFalse(ehPacote("apk.pdf", "application/pdf"))
    }

    private companion object {
        const val FF = 0xFF.toByte()
        val SOI = byteArrayOf(FF, 0xD8.toByte())
        val EXIF_ID = latin1("Exif\u0000\u0000")
        val XMP_ID = latin1("http://ns.adobe.com/xap/1.0/")

        // O TIFF do Exif: o IFD0 no 8 (2 entradas), o IFD de GPS no 38 (2 entradas) e os racionais no 68.
        const val IFD_GPS = 38
        const val RACIONAIS = 68
        const val TAMANHO_DO_TIFF = 92
        const val ORIENTATION = 0x0112

        /** Um segmento quantizador qualquer, que fica. */
        val DQT = segmento(0xDB, ByteArray(65) { it.toByte() })

        /** O SOS, os dados da imagem (com um 0xFF 0x00 e um RST0) e o EOI. */
        val IMAGEM = segmento(0xDA, byteArrayOf(1, 1, 0, 0, 0x3F, 0)) +
            byteArrayOf(0x12, FF, 0, 0x34, FF, 0xD0.toByte(), 0x56, FF, 0xD9.toByte())

        val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

        // As marcas do VP8X.
        const val ICC = 0x20
        const val EXIF = 0x08
        const val XMP = 0x04

        fun latin1(texto: String): ByteArray = texto.toByteArray(Charsets.ISO_8859_1)

        /**
         * O TIFF de um Exif, na [ordem] (II ou MM): o IFD0 com a Orientation = 6 e o GPSInfo, e o IFD de GPS com a
         * GPSLatitudeRef = "S" e a GPSLatitude em racionais (23/1, 32/1, 1234/100). Os offsets [ifd0], [gps] e
         * [racionais] são os que vão escritos (um que passa do fim quebra o Exif); as partes ficam sempre no mesmo
         * lugar.
         */
        fun tiff(ordem: ByteOrder, ifd0: Int = 8, gps: Int = IFD_GPS, racionais: Int = RACIONAIS): ByteArray {
            val b = ByteBuffer.allocate(TAMANHO_DO_TIFF).order(ordem)
            b.put(latin1(if (ordem == ByteOrder.LITTLE_ENDIAN) "II" else "MM")).putShort(42).putInt(ifd0)
            b.putShort(2)
            entrada(b, ORIENTATION, 3, 1) { it.putShort(6) }
            entrada(b, 0x8825, 4, 1) { it.putInt(gps) }
            b.putInt(0)
            b.putShort(2)
            entrada(b, 0x0001, 2, 2) { it.put('S'.code.toByte()) }
            entrada(b, 0x0002, 5, 3) { it.putInt(racionais) }
            b.putInt(0)
            for ((n, d) in listOf(23 to 1, 32 to 1, 1234 to 100)) b.putInt(n).putInt(d)
            check(b.position() == TAMANHO_DO_TIFF)
            return b.array()
        }

        // Uma entrada de IFD: a tag, o tipo, a contagem e os 4 bytes do valor (ou do offset dele).
        fun entrada(b: ByteBuffer, tag: Int, tipo: Int, contagem: Int, valor: (ByteBuffer) -> Unit) {
            b.putShort(tag.toShort()).putShort(tipo.toShort()).putInt(contagem)
            val fim = b.position() + 4
            valor(b)
            while (b.position() < fim) b.put(0)
        }

        fun segmento(marcador: Int, dados: ByteArray): ByteArray {
            val tamanho = dados.size + 2
            return byteArrayOf(FF, marcador.toByte(), (tamanho shr 8).toByte(), tamanho.toByte()) + dados
        }

        fun exif(tiff: ByteArray) = segmento(0xE1, EXIF_ID + tiff)

        fun xmp() = segmento(0xE1, XMP_ID + byteArrayOf(0) + latin1("<x:xmpmeta><exif:GPSLatitude>23,32S</x:xmpmeta>"))

        fun jpeg(vararg segmentos: ByteArray): ByteArray = segmentos.fold(SOI) { a, s -> a + s } + IMAGEM

        fun indiceDe(bytes: ByteArray, procura: ByteArray): Int = (0..bytes.size - procura.size)
            .firstOrNull { i -> procura.indices.all { bytes[i + it] == procura[it] } } ?: -1

        // Do SOS até o fim: os dados da imagem.
        fun doSos(bytes: ByteArray): ByteArray =
            bytes.copyOfRange(indiceDe(bytes, byteArrayOf(FF, 0xDA.toByte())), bytes.size)

        fun chunk(tipo: String, dados: ByteArray): ByteArray {
            val t = latin1(tipo)
            val crc = CRC32().apply {
                update(t)
                update(dados)
            }
            val b = ByteBuffer.allocate(12 + dados.size)
            return b.putInt(dados.size).put(t).put(dados).putInt(crc.value.toInt()).array()
        }

        // Um chunk do RIFF, com o byte de enchimento de um tamanho ímpar.
        fun riff(tipo: String, dados: ByteArray): ByteArray {
            val tamanho = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(dados.size).array()
            return latin1(tipo) + tamanho + dados + ByteArray(dados.size % 2)
        }

        fun vp8x(marcas: Int) = riff("VP8X", byteArrayOf(marcas.toByte(), 0, 0, 0, 1, 0, 0, 1, 0, 0))

        fun webp(vararg chunks: ByteArray): ByteArray {
            val corpo = chunks.fold(latin1("WEBP")) { a, c -> a + c }
            val tamanho = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(corpo.size).array()
            return latin1("RIFF") + tamanho + corpo
        }
    }
}
