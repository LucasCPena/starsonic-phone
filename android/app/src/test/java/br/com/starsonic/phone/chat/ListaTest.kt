package br.com.starsonic.phone.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ListaTest {
    private val ana = Pessoa(2, "2001", "Ana Souza", false)

    private fun msg(id: Long, conversa: Long, criadaEm: Long = id * 1000) =
        Mensagem(id, conversa, ana, TipoDaMensagem.TEXTO, "oi", null, null, null, criadaEm)

    private fun conversa(id: Long, atualizadaEm: Long, ultimaId: Long? = null, naoLidas: Int = 0) = Conversa(
        id, TipoDaConversa.DUPLA, ana, null, 2, false, ultimaId?.let { msg(it, id) }, naoLidas, atualizadaEm,
    )

    private val sempre: (Mensagem) -> Boolean = { true }
    private fun ev(e: Evento) = DaLista.DoEvento(e)

    @Test
    fun ordenarPorDataEDepoisPorIdMaior() {
        val lista = listOf(conversa(1, 100), conversa(3, 200), conversa(2, 200), conversa(4, 50))
        assertEquals(listOf(3L, 2L, 1L, 4L), ordenar(lista).map { it.id })
    }

    @Test
    fun mensagemDeConversaDesconhecidaPedeReler() {
        val lista = listOf(conversa(1, 100, 5))
        val r = aplicar(lista, ev(Evento.NovaMensagem(msg(9, 99))), sempre)
        assertTrue(r.reler)
        assertFalse(r.entrou)
        assertSame(lista, r.conversas)
    }

    @Test
    fun mensagemJaVistaNaoMudaNada() {
        val lista = listOf(conversa(1, 100, 5, naoLidas = 2))
        for (id in listOf(5L, 4L)) {
            val r = aplicar(lista, ev(Evento.NovaMensagem(msg(id, 1))), sempre)
            assertEquals(Aplicado(lista, reler = false, entrou = false), r)
        }
    }

    @Test
    fun mensagemNovaVaiParaPrimeiroEContaNaoLida() {
        val lista = listOf(conversa(1, 500, 5), conversa(2, 100, 3, naoLidas = 1))
        val m = msg(8, 2, criadaEm = 900)
        val r = aplicar(lista, ev(Evento.NovaMensagem(m)), sempre)
        assertTrue(r.entrou)
        assertFalse(r.reler)
        assertEquals(listOf(2L, 1L), r.conversas.map { it.id })
        val c = r.conversas.first()
        assertEquals(m, c.ultima)
        assertEquals(900L, c.atualizadaEm)
        assertEquals(2, c.naoLidas)
    }

    @Test
    fun mensagemQueNaoContaNaoSomaNaoLida() {
        val lista = listOf(conversa(1, 100, 5))
        val r = aplicar(lista, ev(Evento.NovaMensagem(msg(8, 1))), { false })
        assertEquals(0, r.conversas.single().naoLidas)
        assertTrue(r.entrou)
    }

    @Test
    fun mensagemEmConversaSemUltimaEntra() {
        val lista = listOf(conversa(1, 100, null))
        val r = aplicar(lista, ev(Evento.NovaMensagem(msg(1, 1))), sempre)
        assertTrue(r.entrou)
        assertEquals(1, r.conversas.single().naoLidas)
    }

    @Test
    fun lidaAteAUltimaZera() {
        val lista = listOf(conversa(1, 100, 5, naoLidas = 3))
        for (ate in listOf(5L, 9L)) {
            val r = aplicar(lista, ev(Evento.Lida(1, ate)), sempre)
            assertEquals(0, r.conversas.single().naoLidas)
            assertFalse(r.reler)
        }
    }

    @Test
    fun lidaAntesDaUltimaPedeReler() {
        val lista = listOf(conversa(1, 100, 5, naoLidas = 3))
        val r = aplicar(lista, ev(Evento.Lida(1, 4)), sempre)
        assertTrue(r.reler)
        assertSame(lista, r.conversas)
    }

    @Test
    fun lidaSemNaoLidasOuDeConversaDesconhecidaNaoFazNada() {
        val lista = listOf(conversa(1, 100, 5, naoLidas = 0))
        assertEquals(Aplicado(lista, reler = false, entrou = false), aplicar(lista, ev(Evento.Lida(1, 1)), sempre))
        assertEquals(Aplicado(lista, reler = false, entrou = false), aplicar(lista, ev(Evento.Lida(9, 1)), sempre))
    }

    @Test
    fun conversaTrocaOuPoe() {
        val lista = listOf(conversa(1, 100), conversa(2, 50))
        val nova = conversa(2, 300)
        assertEquals(listOf(nova, lista[0]), aplicar(lista, ev(Evento.ConversaMudou(nova)), sempre).conversas)
        val outra = conversa(3, 70)
        assertEquals(
            listOf(1L, 3L, 2L),
            aplicar(lista, ev(Evento.ConversaMudou(outra)), sempre).conversas.map { it.id },
        )
    }

    @Test
    fun conversaSaiuATira() {
        val lista = listOf(conversa(1, 100), conversa(2, 50))
        assertEquals(listOf(1L), aplicar(lista, ev(Evento.ConversaSaiu(2)), sempre).conversas.map { it.id })
    }

    @Test
    fun criadaSoPoeQuandoNaoTem() {
        val lista = listOf(conversa(1, 100))
        val repetida = aplicar(lista, DaLista.Criada(conversa(1, 999)), sempre)
        assertSame(lista, repetida.conversas)
        val nova = aplicar(lista, DaLista.Criada(conversa(2, 200)), sempre)
        assertEquals(listOf(2L, 1L), nova.conversas.map { it.id })
        assertFalse(nova.reler)
    }

    @Test
    fun computadorNovoEForaNaoMudamALista() {
        val lista = listOf(conversa(1, 100))
        for (e in listOf(Evento.ComputadorNovo("Balcão"), Evento.Fora)) {
            assertEquals(Aplicado(lista, reler = false, entrou = false), aplicar(lista, ev(e), sempre))
        }
    }
}
