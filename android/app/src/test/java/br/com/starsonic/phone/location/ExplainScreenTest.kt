package br.com.starsonic.phone.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun aMarcaSoSeLeDepoisDeEntrarComoAConta() {
        // O Editar para outro ramal, antes de o celular entrar no chat como ele: a marca e a ui ainda são da pessoa de
        // antes, e não se sabe se a nova manda. Nada abre.
        assertNull(vistaSeJaEntrou(true, "2003\nBruno Lima", "2001"))
        assertNull(vistaSeJaEntrou(false, "2003\nBruno Lima", "2001"))
        assertNull(vistaSeJaEntrou(true, null, "2001"))
        assertFalse(explicaAntes(manda = true, vista = vistaSeJaEntrou(true, "2003\nBruno Lima", "2001")))
        // Depois da entrada como a conta, a marca vale como em vistaPelaConta.
        assertEquals(true, vistaSeJaEntrou(true, "2001\nBruno Lima", "2001"))
        assertEquals(true, vistaSeJaEntrou(true, "2001", "2001"))                // sem nome
        assertEquals(false, vistaSeJaEntrou(false, "2001\nAna Prado", "2001"))
        assertTrue(explicaAntes(manda = true, vista = vistaSeJaEntrou(false, "2001\nAna Prado", "2001")))
        // Sem conta (o cofre não abriu), como em vistaPelaConta: a marca não vale.
        assertEquals(false, vistaSeJaEntrou(true, "2001\nBruno Lima", null))
    }

    @Test
    fun aLeituraSoSobeAMarca() {
        assertTrue(vistaDepoisDaLeitura(atual = true, lida = false))
        assertTrue(vistaDepoisDaLeitura(atual = false, lida = true))
        assertFalse(vistaDepoisDaLeitura(atual = false, lida = false))
    }
}
