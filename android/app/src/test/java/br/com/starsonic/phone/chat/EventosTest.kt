package br.com.starsonic.phone.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A leitura dos eventos do canal (protocolo, seção 7) e as esperas da reconexão. */
class EventosTest {
    private val ana = """{"id":12,"ramal":"2003","nome":"Ana Souza","saiu":false}"""
    private val mensagem = """{"id":123,"conversa":7,"autor":$ana,"tipo":"texto","texto":"Bom dia","idLocal":"abc-1",
        "criadaEm":1793790000000}"""
    private val conversa = """{"id":7,"tipo":"dupla","com":$ana,"ultima":null,"naoLidas":2,"atualizadaEm":5}"""

    @Test
    fun `the six events of the protocol become the right event`() {
        val nova = eventoDe("""{"tipo":"mensagem","mensagem":$mensagem}""") as Evento.NovaMensagem
        assertEquals(123L, nova.mensagem.id)
        assertEquals("Bom dia", nova.mensagem.texto)

        assertEquals(Evento.Lida(7, 123), eventoDe("""{"tipo":"lida","conversa":7,"ate":123}"""))

        val mudou = eventoDe("""{"tipo":"conversa","conversa":$conversa}""") as Evento.ConversaMudou
        assertEquals(7L, mudou.conversa.id)
        assertEquals(2, mudou.conversa.naoLidas)

        assertEquals(Evento.ConversaSaiu(7), eventoDe("""{"tipo":"conversaSaiu","conversa":7}"""))
        assertEquals(
            Evento.ComputadorNovo("RECEPCAO-02"),
            eventoDe("""{"tipo":"computadorNovo","computador":"RECEPCAO-02"}"""),
        )
        assertEquals(Evento.Fora, eventoDe("""{"tipo":"fora"}"""))
    }

    @Test
    fun `the contact list notice carries the version and nothing else`() {
        assertEquals(
            Evento.ListaDeContatos("ab12"),
            eventoDe("""{"tipo":"listaDeContatos","versao":"ab12"}"""),
        )
        assertEquals(Evento.ListaDeContatos(""), eventoDe("""{"tipo":"listaDeContatos","versao":""}"""))
        assertNull(eventoDe("""{"tipo":"listaDeContatos"}"""))
        assertNull(eventoDe("""{"tipo":"listaDeContatos","versao":7}"""))
    }

    @Test
    fun `other types, broken JSON and a missing type are not events`() {
        assertNull(eventoDe("""{"tipo":"reuniaoAgora","reuniao":"abc"}"""))
        assertNull(eventoDe("""{"tipo":"posicao"}"""))
        assertNull(eventoDe("""{"tipo":"motorista"}"""))
        assertNull(eventoDe("""{"mensagem":$mensagem}"""))
        assertNull(eventoDe("""{"tipo":"mensagem","mensagem":"""))
        assertNull(eventoDe("não é json"))
        assertNull(eventoDe(""))
        assertNull(eventoDe("[1,2]"))
        assertNull(eventoDe("""{"tipo":7}"""))
    }

    @Test
    fun `a known event that breaks the protocol is not an event`() {
        assertNull(eventoDe("""{"tipo":"lida","conversa":"7","ate":123}"""))
        assertNull(eventoDe("""{"tipo":"lida","conversa":7}"""))
        assertNull(eventoDe("""{"tipo":"conversaSaiu"}"""))
        assertNull(eventoDe("""{"tipo":"computadorNovo","computador":5}"""))
        assertNull(eventoDe("""{"tipo":"mensagem","mensagem":{"id":1}}"""))
        assertNull(eventoDe("""{"tipo":"conversa","conversa":{"id":7,"tipo":"dupla"}}"""))
    }

    @Test
    fun `the text of an event has only ids and types`() {
        val nova = eventoDe("""{"tipo":"mensagem","mensagem":$mensagem}""")
        val novo = eventoDe("""{"tipo":"computadorNovo","computador":"RECEPCAO-02"}""")
        val mudou = eventoDe("""{"tipo":"conversa","conversa":$conversa}""")
        for (e in listOf(nova, novo, mudou)) {
            val texto = e.toString()
            assertTrue(texto, !texto.contains("Bom dia") && !texto.contains("RECEPCAO") && !texto.contains("Ana"))
        }
    }

    @Test
    fun `the first attempt is at once and the second is half to one and a half seconds`() {
        for (x in listOf(0.0, 0.25, 0.5, 1.0)) assertEquals(0L, esperaDaVez(0, x))
        assertEquals(500L, esperaDaVez(1, 0.0))
        assertEquals(1500L, esperaDaVez(1, 1.0))
    }

    @Test
    fun `the waits follow the table times the random factor, up to 60 seconds`() {
        val tabela = longArrayOf(0, 1000, 2000, 5000, 10000, 30000, 60000)
        for (n in 0..100) {
            for (x in listOf(0.0, 0.5, 1.0)) {
                val base = tabela[minOf(n, tabela.size - 1)]
                val esperado = minOf((base * (0.5 + x)).toLong(), 60_000L)
                assertEquals("tentativa $n, fator $x", esperado, esperaDaVez(n, x))
                assertTrue(esperaDaVez(n, x) <= 60_000L)
            }
        }
        assertEquals(60_000L, esperaDaVez(6, 1.0))
        assertEquals(30_000L, esperaDaVez(6, 0.0))
        assertEquals(60_000L, esperaDaVez(100, 0.5))
    }

    @Test
    fun `the code of the computer that left the chat is 4001`() {
        assertEquals(4001, FECHOU_FORA)
    }
}
