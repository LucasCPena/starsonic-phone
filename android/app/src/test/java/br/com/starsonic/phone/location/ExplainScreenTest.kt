package br.com.starsonic.phone.location

import org.junit.Assert.assertEquals
import org.junit.Test

/** Os textos da explicação da localização. */
class ExplainScreenTest {
    @Test
    fun testItensComExpediente() {
        assertEquals(
            listOf(
                "No expediente, de segunda a sexta, das 8:00 às 18:00, este celular manda onde ele está a cada " +
                    "minuto ou dois, também com o app fechado.",
                "Os gerentes da ACME Comércio Ltda veem a posição num mapa, no PC.",
                "Fora do expediente, o celular não manda nada.",
                "A Starsonic guarda só a última posição e a apaga no fim do expediente.",
            ),
            itensDaExplicacao("ACME Comércio Ltda", "de segunda a sexta, das 8:00 às 18:00"),
        )
    }

    @Test
    fun testPrimeiroItemSemTextoDoExpediente() {
        assertEquals(
            "No expediente, este celular manda onde ele está a cada minuto ou dois, também com o app fechado.",
            itensDaExplicacao("ACME Comércio Ltda", "").first(),
        )
    }
}
