package br.com.starsonic.phone.chat

import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A pasta do chat no cache, separada por pessoa: os caminhos, a cópia com o limite, o nome na pasta e a limpeza. */
class PastaDoChatTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val proposta = Arquivo(ID, "Proposta ACME.pdf", "application/pdf", 1_258_291, false, false, false)

    @Test
    fun osCaminhos_daPessoa_doArquivo_daMiniatura_eDoEnvio() {
        val raiz = File(temp.root, "chat")
        val pasta = PastaDoChat(raiz)
        assertEquals(File(raiz, "12"), pasta.daPessoa(12))
        assertEquals(File(raiz, "12/$ID/Proposta ACME.pdf"), pasta.arquivo(12, proposta))
        assertEquals(File(raiz, "19/mini/$ID.jpg"), pasta.miniatura(19, ID))
        // O nome do arquivo vai como o nomeNaPasta o deixa.
        assertEquals("Propostafdp.exe", pasta.arquivo(12, proposta.copy(nome = "Proposta\u202Efdp.exe")).name)
        // A pasta do envio já vem criada (a câmera grava nela).
        val envio = pasta.envio(12)
        assertEquals(File(raiz, "12/envio"), envio)
        assertTrue(envio.isDirectory)
    }

    @Test
    fun doEnvio_soUmArquivoDiretoDaPastaDoEnvioDaPessoa() {
        val raiz = File(temp.root, "chat")
        val pasta = PastaDoChat(raiz)
        // A foto da câmera, como o FileProvider a entrega: content://<app>.arquivos/chat/12/envio/<nome>.
        assertEquals(
            File(raiz, "12/envio/IMG_20261203_101500.jpg"),
            pasta.doEnvio(12, listOf("chat", "12", "envio", "IMG_20261203_101500.jpg")),
        )
        val outros = listOf(
            listOf("chat", "13", "envio", "IMG_1.jpg"),
            listOf("chat", "12", "mini", "IMG_1.jpg"),
            listOf("chat", "12", ID, "IMG_1.jpg"),
            listOf("diagnostico", "12", "envio", "IMG_1.jpg"),
            listOf("chat", "12", "envio"),
            listOf("chat", "12", "envio", "pasta", "IMG_1.jpg"),
            listOf("chat", "12", "envio", ""),
            listOf("chat", "12", "envio", "."),
            listOf("chat", "12", "envio", ".."),
            listOf("chat", "12", "envio", "../../shared_prefs/conta.xml"),
            listOf("chat", "12", "envio", "a\\..\\b"),
            listOf("chat", "-12", "envio", "IMG_1.jpg"),
        )
        for (partes in outros) assertNull(partes.toString(), pasta.doEnvio(12, partes))
    }

    @Test
    fun umIdForaDoProtocolo_naoViraCaminho() {
        val pasta = PastaDoChat(temp.root)
        for (id in listOf("../../shared_prefs", "mini", "envio", "", ID.dropLast(1), "$ID/..")) {
            assertThrows(IllegalArgumentException::class.java) { pasta.arquivo(12, proposta.copy(id = id)) }
            assertThrows(IllegalArgumentException::class.java) { pasta.miniatura(12, id) }
        }
        assertTrue(ehIdDeArquivo(ID))
        assertTrue(ehIdDeArquivo(ID.uppercase()))
        assertFalse(ehIdDeArquivo("../../shared_prefs"))
    }

    @Test
    fun copiarEMedir_ate25MB_devolveOTamanho_eAcimaDisso_naoDeixaODestino() {
        val destino = File(temp.root, "anexo.tmp")
        assertEquals(MAX_ARQUIVO, copiarEMedir(Bytes(MAX_ARQUIVO), destino, MAX_ARQUIVO))
        assertEquals(MAX_ARQUIVO, destino.length())
        // O app que não diz o tamanho manda 1 byte a mais (Review Focus 5): nada fica.
        assertNull(copiarEMedir(Bytes(MAX_ARQUIVO + 1), destino, MAX_ARQUIVO))
        assertFalse(destino.exists())
        // Um fluxo sem fim não é lido até o fim, e nada fica.
        val semFim = Bytes(Long.MAX_VALUE)
        assertNull(copiarEMedir(semFim, destino, MAX_ARQUIVO))
        assertTrue(semFim.lidos < MAX_ARQUIVO + 64 * 1024)
        assertFalse(destino.exists())
    }

    @Test
    fun tamanhoDito_zeroOuMenosValeComoOQueOAppNaoDiz() {
        // Um app que erra (ou não sabe) diz 0 para um arquivo que não está vazio: ele é copiado e medido (null), e
        // nunca sobe vazio.
        assertEquals(1_258_291L, tamanhoDito(1_258_291))
        assertEquals(1L, tamanhoDito(1))
        assertEquals(MAX_ARQUIVO, tamanhoDito(MAX_ARQUIVO))
        assertNull(tamanhoDito(0))
        assertNull(tamanhoDito(-1))
        assertNull(tamanhoDito(Long.MIN_VALUE))
    }

    @Test
    fun copiarEMedir_umFluxoQueFalhaNoMeio_naoDeixaODestino() {
        val destino = File(temp.root, "anexo.tmp")
        val caiNoMeio = Bytes(1_000_000, falhaEm = 300_000)
        assertThrows(IOException::class.java) { copiarEMedir(caiNoMeio, destino, MAX_ARQUIVO) }
        assertFalse(destino.exists())
    }

    @Test
    fun nomeNaPasta_semAsMarcasDeDirecao_osProibidosEOsControles_eOVazioViraArquivo() {
        assertEquals("Propostafdp.exe", nomeNaPasta("Proposta\u202Efdp.exe"))
        assertEquals("abc.pdf", nomeNaPasta("a\u2066b\u200Fc.pdf"))
        assertEquals("abcdefghij.txt", nomeNaPasta("a/b\\c:d*e?f\"g<h>i|j.txt"))
        assertEquals("linha1linha2.txt", nomeNaPasta("linha1\nlinha2\u0000\u007F\u0085.txt"))
        assertEquals("Nota fiscal.pdf", nomeNaPasta("  Nota fiscal.pdf. "))
        assertEquals("Pedido 4471.xlsx", nomeNaPasta("Pedido 4471.xlsx"))
        for (vazio in listOf("", "\u202E", "/:*?", "..", ".", " . ")) assertEquals("arquivo", nomeNaPasta(vazio))
    }

    @Test
    fun nomeNaPasta_umNomeLongo_cabeNoLimiteDoAndroid_eFicaComAExtensao() {
        val emoji = "\uD83D\uDE00"   // 4 bytes em UTF-8
        val nome = nomeNaPasta(emoji.repeat(120) + ".pdf")
        assertTrue(nome.toByteArray(Charsets.UTF_8).size <= 200)
        assertTrue(nome.endsWith(".pdf"))
        val base = nome.removeSuffix(".pdf")
        assertTrue(base.isNotEmpty() && base.length % 2 == 0 && base == emoji.repeat(base.length / 2))
        // Sem extensão, o nome só é cortado.
        assertEquals(emoji.repeat(50), nomeNaPasta(emoji.repeat(120)))
    }

    @Test
    fun limparTudo_apagaAsPastasDeTodasAsPessoas_eNuncaLanca() {
        val raiz = File(temp.root, "chat")
        val pasta = PastaDoChat(raiz)
        for (pessoa in listOf(12L, 19L)) {
            pasta.arquivo(pessoa, proposta).apply { parentFile!!.mkdirs() }.writeText("PDF")
            pasta.miniatura(pessoa, ID).apply { parentFile!!.mkdirs() }.writeBytes(byteArrayOf(1))
            File(pasta.envio(pessoa), "IMG_20261203_101500.jpg").writeBytes(byteArrayOf(2))
        }
        pasta.limparTudo()
        assertFalse(pasta.daPessoa(12).exists())
        assertFalse(pasta.daPessoa(19).exists())
        // Sem a pasta, nada lança.
        pasta.limparTudo()
        PastaDoChat(File(temp.root, "nao-existe")).limparTudo()
    }

    // Um fluxo de [tamanho] bytes que não fica na memória; com [falhaEm], ele falha nesse ponto.
    private class Bytes(private val tamanho: Long, private val falhaEm: Long = Long.MAX_VALUE) : InputStream() {
        var lidos = 0L
            private set

        override fun read(): Int {
            val um = ByteArray(1)
            return if (read(um, 0, 1) < 0) -1 else um[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (lidos >= falhaEm) throw IOException("o fluxo caiu")
            if (lidos >= tamanho) return -1
            val n = minOf(len.toLong(), tamanho - lidos, falhaEm - lidos).toInt()
            for (i in 0 until n) b[off + i] = (lidos + i).toByte()
            lidos += n
            return n
        }
    }

    private companion object {
        const val ID = "9f1c0d2e3b4a59687766554433221100"
    }
}
