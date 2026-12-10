package br.com.starsonic.phone.chat

import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** O tamanho de um arquivo escolhido que o app de origem não diz: medido na escolha, sem ler mais que o preciso. */
class TamanhoDaEscolhaTest {
    // Um fluxo de [total] bytes que conta o que já foi lido.
    private class Fluxo(private val total: Long) : InputStream() {
        var lidos = 0L

        override fun read(): Int {
            if (lidos >= total) return -1
            lidos++
            return 0
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (lidos >= total) return -1
            val n = minOf(len.toLong(), total - lidos).toInt()
            lidos += n
            return n
        }
    }

    @Test
    fun oTamanhoDitoValeSemAbrir() {
        assertEquals(10L, tamanhoDaEscolha(10) { error("não abre") })
    }

    @Test
    fun semTamanhoAte25MBContinuaSemTamanho() {
        assertEquals(-1L, tamanhoDaEscolha(-1) { Fluxo(MAX_ARQUIVO) })
    }

    @Test
    fun semTamanhoAcimaDe25MBVemMedido() {
        assertEquals(MAX_ARQUIVO + 1, tamanhoDaEscolha(-1) { Fluxo(MAX_ARQUIVO + 1) })
    }

    @Test
    fun umArquivoEnormeSoELidoAte25MBMaisUm() {
        val fluxo = Fluxo(40L * 1024 * 1024)
        assertEquals(MAX_ARQUIVO + 1, tamanhoDaEscolha(-1) { fluxo })
        assertTrue("leu ${fluxo.lidos}", fluxo.lidos <= MAX_ARQUIVO + 1)
    }

    @Test
    fun umaFalhaNaLeituraDeixaSemTamanho() {
        assertEquals(-1L, tamanhoDaEscolha(-1) { throw IOException("falhou") })
    }
}
