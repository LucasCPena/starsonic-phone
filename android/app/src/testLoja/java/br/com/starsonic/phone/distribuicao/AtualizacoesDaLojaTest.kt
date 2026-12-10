package br.com.starsonic.phone.distribuicao

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class AtualizacoesDaLojaTest {
    /** Anota cada chamada, na ordem; as de [lancam] lançam depois de anotadas. */
    private class LimpezaDeTeste(private val lancam: Set<String> = emptySet()) : LimpezaDoLink {
        val chamadas = mutableListOf<String>()

        private fun anotar(chamada: String) {
            chamadas += chamada
            if (chamada.substringBefore(':') in lancam) error("falhou: $chamada")
        }

        override fun cancelarTrabalho(nome: String) = anotar("trabalho:$nome")
        override fun apagarCanal(id: String) = anotar("canal:$id")
        override fun apagarPreferencias(nome: String) = anotar("preferencias:$nome")
        override fun apagarDoCache(arquivo: String) = anotar("cache:$arquivo")
    }

    private val naHora: (Runnable) -> Unit = { it.run() }

    @Test
    fun aLojaSeChamaVersaoDaLoja() = assertEquals("versão da loja", NOME_DA_DISTRIBUICAO)

    @Test
    fun comecarLimpaOQueOLinkDeixou() {
        val limpeza = LimpezaDeTeste()
        AtualizacoesDaLoja(limpeza, naHora).comecar()
        assertEquals(
            listOf("trabalho:atualizacao", "canal:atualizacao", "preferencias:atualizacao", "cache:update.apk"),
            limpeza.chamadas,
        )
    }

    @Test
    fun comecarSoLimpaPeloExecutor() {
        val limpeza = LimpezaDeTeste()
        val guardadas = mutableListOf<Runnable>()
        AtualizacoesDaLoja(limpeza) { guardadas += it }.comecar()
        assertEquals(emptyList<String>(), limpeza.chamadas)
        guardadas.single().run()
        assertEquals(4, limpeza.chamadas.size)
    }

    @Test
    fun umaLimpezaQueFalhaNaoParaAsOutras() {
        val limpeza = LimpezaDeTeste(lancam = setOf("trabalho", "preferencias"))
        AtualizacoesDaLoja(limpeza, naHora).comecar()
        assertEquals(
            listOf("trabalho:atualizacao", "canal:atualizacao", "preferencias:atualizacao", "cache:update.apk"),
            limpeza.chamadas,
        )
    }

    @Test
    fun aLojaNaoTemConfirmacoes() = runBlocking {
        val loja = AtualizacoesDaLoja(LimpezaDeTeste(), naHora)
        assertEquals(listOf(null), loja.confirmacoes(flowOf(true, false)).toList())
    }
}
