package br.com.starsonic.phone.location

import br.com.starsonic.phone.chat.Expediente
import br.com.starsonic.phone.chat.Turno
import org.junit.Assert.assertEquals
import org.junit.Test

/** O expediente escrito em português (spec 4.2): os dias seguidos com o mesmo turno viram um grupo. */
class ExpedienteFormatTest {
    private val fuso = "America/Sao_Paulo"

    // Os dias pelo índice do servidor: 0 é o domingo.
    private fun semana(vararg dias: Pair<Int, Turno>): Expediente {
        val lista = MutableList<Turno?>(7) { null }
        for ((dia, turno) in dias) lista[dia] = turno
        return Expediente(fuso, lista)
    }

    private val comercial = Turno("08:00", "18:00")

    @Test
    fun testSegundaASexta() {
        val e = semana(*(1..5).map { it to comercial }.toTypedArray())
        assertEquals("de segunda a sexta, das 8:00 às 18:00", textoDoExpediente(e))
    }

    @Test
    fun testUmDia() {
        assertEquals("no sábado, das 8:00 às 12:00", textoDoExpediente(semana(6 to Turno("08:00", "12:00"))))
        assertEquals("na segunda, das 8:00 às 18:00", textoDoExpediente(semana(1 to comercial)))
        assertEquals("no domingo, das 8:00 às 18:00", textoDoExpediente(semana(0 to comercial)))
    }

    @Test
    fun testDoisDias() {
        val segundaETerca = semana(1 to comercial, 2 to comercial)
        assertEquals("na segunda e na terça, das 8:00 às 18:00", textoDoExpediente(segundaETerca))
        val fimDeSemana = semana(6 to comercial, 0 to comercial)
        assertEquals("no sábado e no domingo, das 8:00 às 18:00", textoDoExpediente(fimDeSemana))
    }

    @Test
    fun testViraAMeiaNoite() {
        assertEquals("na segunda, das 22:00 às 6:00", textoDoExpediente(semana(1 to Turno("22:00", "06:00"))))
    }

    @Test
    fun testTurnoQueTerminaDepoisDaMeiaNoite() {
        // O artigo concorda com a hora: "à 1:00" no singular, "às 6:00" no plural.
        assertEquals("na segunda, das 22:00 à 1:00", textoDoExpediente(semana(1 to Turno("22:00", "01:00"))))
    }

    @Test
    fun testArtigoDaHora() {
        assertEquals("na segunda, da 1:00 às 18:00", textoDoExpediente(semana(1 to Turno("01:00", "18:00"))))
        assertEquals("na segunda, da 0:00 à 0:30", textoDoExpediente(semana(1 to Turno("00:00", "00:30"))))
        assertEquals("na segunda, das 8:00 às 18:00", textoDoExpediente(semana(1 to comercial)))
        assertEquals("na segunda, das 8:30 às 12:45", textoDoExpediente(semana(1 to Turno("08:30", "12:45"))))
        assertEquals("na segunda, da 0:00 às 24:00", textoDoExpediente(semana(1 to Turno("00:00", "24:00"))))
    }

    @Test
    fun testDoisGrupos() {
        val e = semana(*(1..5).map { it to comercial }.toTypedArray(), 6 to Turno("08:00", "12:00"))
        assertEquals("de segunda a sexta, das 8:00 às 18:00; no sábado, das 8:00 às 12:00", textoDoExpediente(e))
    }

    @Test
    fun testDiasSeparadosNaoViramGrupo() {
        val e = semana(1 to comercial, 3 to comercial)
        assertEquals("na segunda, das 8:00 às 18:00; na quarta, das 8:00 às 18:00", textoDoExpediente(e))
    }

    @Test
    fun testDomingoVemPorUltimo() {
        val e = semana(0 to comercial, 1 to Turno("09:00", "17:00"))
        assertEquals("na segunda, das 9:00 às 17:00; no domingo, das 8:00 às 18:00", textoDoExpediente(e))
    }

    @Test
    fun testTodosOsDias() {
        val e = semana(*(0..6).map { it to comercial }.toTypedArray())
        assertEquals("todos os dias, das 8:00 às 18:00", textoDoExpediente(e))
    }

    @Test
    fun testSemanaSemNenhumDia() {
        assertEquals("", textoDoExpediente(Expediente(fuso, List(7) { null })))
        assertEquals("", textoDoExpediente(Expediente(fuso, emptyList())))
    }
}
