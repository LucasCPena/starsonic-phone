package br.com.starsonic.phone.location

import br.com.starsonic.phone.chat.EstadoDoChat
import br.com.starsonic.phone.chat.Resposta
import br.com.starsonic.phone.chat.Resposta.Recusa
import br.com.starsonic.phone.location.Reacao.Descarta
import br.com.starsonic.phone.location.Reacao.Espera
import br.com.starsonic.phone.location.Reacao.Para
import br.com.starsonic.phone.location.Reacao.Reentra
import br.com.starsonic.phone.location.Reacao.Segue
import br.com.starsonic.phone.location.Reacao.Tirado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** As regras do envio da posição: só funções puras, sem relógio e sem Android. */
class EnviosTest {
    private val tudo =
        EstadoDoChat(ligada = true, expediente = null, dentro = true, muda = null, manda = true, pausada = false)
    private val lat = -23.5505
    private val lon = -46.6333

    // Um deslocamento para o norte de [metros] metros, em graus de latitude.
    private fun norte(metros: Double) = lat + Math.toDegrees(metros / 6_371_000.0)

    @Test
    fun testLocalizaSoComTudo() {
        assertTrue(localiza(tudo, true))
        assertFalse(localiza(tudo, false))
        assertFalse(localiza(tudo.copy(ligada = false), true))
        assertFalse(localiza(tudo.copy(dentro = false), true))
        assertFalse(localiza(tudo.copy(manda = false), true))
        assertFalse(localiza(tudo.copy(pausada = true), true))
        assertFalse(localiza(null, true))
        assertFalse(localiza(null, false))
    }

    @Test
    fun testPrimeiraVaiSempre() {
        assertTrue(deveMandar(null, lat, lon, 1_000L))
    }

    @Test
    fun testCinquentaMetros() {
        val ultimo = Mandado(em = 1_000_000L, lat = lat, lon = lon)
        assertFalse(deveMandar(ultimo, norte(49.0), lon, 1_030_000L))
        assertTrue(deveMandar(ultimo, norte(51.0), lon, 1_030_000L))
    }

    @Test
    fun testDoisMinutos() {
        val ultimo = Mandado(em = 1_000_000L, lat = lat, lon = lon)
        assertFalse(deveMandar(ultimo, lat, lon, 1_000_000L + 119_999L))
        assertTrue(deveMandar(ultimo, lat, lon, 1_000_000L + 120_000L))
    }

    @Test
    fun testRelogioQueVoltouManda() {
        val ultimo = Mandado(em = 1_000_000L, lat = lat, lon = lon)
        assertTrue(deveMandar(ultimo, lat, lon, 999_999L))
        assertTrue(deveMandar(ultimo, lat, lon, 0L))
        // No mesmo instante o relógio não voltou: parado, ainda não manda.
        assertFalse(deveMandar(ultimo, lat, lon, 1_000_000L))
    }

    @Test
    fun testDistancia() {
        val d = distanciaEmMetros(-23.5505, -46.6333, -23.5505, -46.6328)
        assertEquals(51.0, d, 1.0)
        assertEquals(0.0, distanciaEmMetros(lat, lon, lat, lon), 0.0)
    }

    @Test
    fun testProximaConsulta() {
        val agora = 10_000_000L
        assertEquals(agora + 600_000L + 5_000L, proximaConsulta(agora, agora + 600_000L))
        assertEquals(agora + 3_600_000L, proximaConsulta(agora, agora + 3 * 3_600_000L))
        assertEquals(agora + 3_600_000L, proximaConsulta(agora, null))
        // Um muda que já passou (ou é agora) não vale: sem isso a consulta viria no passado.
        assertEquals(agora + 3_600_000L, proximaConsulta(agora, agora))
        assertEquals(agora + 3_600_000L, proximaConsulta(agora, agora - 1L))
    }

    @Test
    fun testRecusas() {
        assertEquals(Para, reacaoA(Recusa(409, "desligada")))
        assertEquals(Para, reacaoA(Recusa(409, "naoManda")))
        assertEquals(Para, reacaoA(Recusa(409, "pausada")))
        assertEquals(Para, reacaoA(Recusa(409, "foraDoExpediente")))
        assertEquals(Reentra, reacaoA(Recusa(409, "pessoa")))
        assertEquals(Tirado, reacaoA(Recusa(401, "chave")))
        assertEquals(Espera, reacaoA(Recusa(429, "")))
        assertEquals(Espera, reacaoA(Recusa(429, "tentativas")))
        assertEquals(Descarta, reacaoA(Recusa(400, "")))
        assertEquals(Descarta, reacaoA(Recusa(400, "posicao")))
        assertEquals(Espera, reacaoA(Resposta.SemRede))
        assertEquals(Segue, reacaoA(Resposta.Ok(Unit)))
        // O que o plano não lista espera.
        assertEquals(Espera, reacaoA(Recusa(500, "")))
        assertEquals(Espera, reacaoA(Recusa(503, "qualquer")))
        assertEquals(Espera, reacaoA(Recusa(200, "")))
        assertEquals(Espera, reacaoA(Recusa(302, "")))
        assertEquals(Espera, reacaoA(Recusa(403, "")))
        assertEquals(Espera, reacaoA(Recusa(404, "")))
        assertEquals(Espera, reacaoA(Recusa(413, "")))
        assertEquals(Espera, reacaoA(Recusa(409, "outraCoisa")))
        assertEquals(Espera, reacaoA(Recusa(409, "")))
        assertEquals(Espera, reacaoA(Recusa(401, "")))
        assertEquals(Espera, reacaoA(Recusa(401, "outra")))
    }

    @Test
    fun testEstadoDepoisDaRecusa() {
        assertEquals(tudo.copy(pausada = true), estadoDepoisDe(tudo, Recusa(409, "pausada")))
        assertEquals(tudo.copy(dentro = false), estadoDepoisDe(tudo, Recusa(409, "foraDoExpediente")))
        assertEquals(tudo.copy(manda = false), estadoDepoisDe(tudo, Recusa(409, "naoManda")))
        assertEquals(tudo.copy(ligada = false), estadoDepoisDe(tudo, Recusa(409, "desligada")))
        // O resto não muda o estado.
        assertEquals(tudo, estadoDepoisDe(tudo, Recusa(409, "pessoa")))
        assertEquals(tudo, estadoDepoisDe(tudo, Recusa(409, "outraCoisa")))
        assertEquals(tudo, estadoDepoisDe(tudo, Recusa(500, "")))
        assertEquals(tudo, estadoDepoisDe(tudo, Recusa(200, "")))
        assertEquals(tudo, estadoDepoisDe(tudo, Recusa(302, "")))
        assertEquals(tudo, estadoDepoisDe(tudo, Recusa(401, "")))
        assertEquals(tudo, estadoDepoisDe(tudo, Recusa(401, "chave")))
        assertEquals(tudo, estadoDepoisDe(tudo, Recusa(400, "pausada")))
    }

    @Test
    fun testMandadoSemOLugarNoTexto() {
        // O texto pode ir parar num log: o instante fica, o lugar não.
        val texto = Mandado(1_796_000_000_000, -23.561729, -46.655981).toString()
        for (lugar in listOf("23.56", "23,56", "561729", "46.65", "46,65", "655981")) {
            assertFalse("$texto tem $lugar", texto.contains(lugar))
        }
        assertTrue(texto, texto.contains("1796000000000"))
        // A igualdade continua a de antes (a do lugar também conta).
        assertEquals(Mandado(1, lat, lon), Mandado(1, lat, lon))
        assertFalse(Mandado(1, lat, lon) == Mandado(1, norte(10.0), lon))
    }
}
