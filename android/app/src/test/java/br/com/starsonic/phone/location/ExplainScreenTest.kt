package br.com.starsonic.phone.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun testExplicacaoAntesDasPermissoes() {
        // O celular manda e a pessoa ainda não viu a explicação: ela vem antes do pedido do Android (spec 3.2), também
        // pelo Permissões e bateria das Configurações.
        assertEquals(true, explicaAntes(manda = true, vista = false))
        // Já vista, ou o celular não manda (a seção da localização nem aparece): direto as Permissões.
        assertEquals(false, explicaAntes(manda = true, vista = true))
        assertEquals(false, explicaAntes(manda = false, vista = false))
        assertEquals(false, explicaAntes(manda = false, vista = true))
    }

    @Test
    fun testLocalizacaoLiberadaSoDepoisDaExplicacao() {
        // A seção da localização nas Permissões e os avisos da faixa só depois da explicação vista.
        assertEquals(true, localizacaoLiberada(manda = true, vista = true))
        assertEquals(false, localizacaoLiberada(manda = true, vista = false))
        assertEquals(false, localizacaoLiberada(manda = false, vista = true))
        assertEquals(false, localizacaoLiberada(manda = false, vista = false))
    }

    @Test
    fun testPrimeiroItemSemTextoDoExpediente() {
        assertEquals(
            "No expediente, este celular manda onde ele está a cada minuto ou dois, também com o app fechado.",
            itensDaExplicacao("ACME Comércio Ltda", "").first(),
        )
    }

    @Test
    fun aMarcaValeSoParaORamalQueEntrouNoChat() {
        assertTrue(vistaPelaConta(true, "2001\nBruno Lima", "2001"))
        assertFalse(vistaPelaConta(true, "2009\nGabriel Nunes", "2001"))   // a marca é da pessoa de antes
        assertFalse(vistaPelaConta(false, "2001\nBruno Lima", "2001"))
        assertFalse(vistaPelaConta(true, null, "2001"))
        assertFalse(vistaPelaConta(true, "2001\nBruno Lima", null))        // a conta não abriu
        assertTrue(vistaPelaConta(true, "2001", "2001"))                     // sem nome
    }

    @Test
    fun aLeituraSoSobeAMarca() {
        assertTrue(vistaDepoisDaLeitura(atual = true, lida = false))
        assertTrue(vistaDepoisDaLeitura(atual = false, lida = true))
        assertFalse(vistaDepoisDaLeitura(atual = false, lida = false))
    }
}
