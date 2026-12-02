package br.com.starsonic.phone.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A quem o celular pede a posição e quanto tempo cada provedor tem ([pedidosDaPosicao], E32): só a função pura, sem o
 * Android. [ligados] são os provedores que existem e estão ligados no celular do teste.
 */
class PositionSourceTest {
    private fun ligados(vararg provedores: String): (String) -> Boolean = { it in provedores }

    private val todos = ligados("fused", "gps", "network")

    @Test
    fun testAndroid12PedeAoFused() {
        for (sdk in listOf(31, 34, 36)) {
            assertEquals(listOf(PedidoAoProvedor("fused", 30_000)), pedidosDaPosicao(sdk, todos))
        }
    }

    @Test
    fun testAntesDo12OGpsEDepoisONetwork() {
        // No Android 9 a 11, dentro de um prédio, o gps não acha posição: o network vem na mesma volta.
        val gpsEDepoisNetwork = listOf(PedidoAoProvedor("gps", 30_000), PedidoAoProvedor("network", 20_000))
        for (sdk in 28..30) assertEquals(gpsEDepoisNetwork, pedidosDaPosicao(sdk, todos))
        // Os dois juntos cabem num período: a volta seguinte não pega o pedido no meio.
        assertTrue(gpsEDepoisNetwork.sumOf { it.tempoMs } < Envios.PERIODO)
        // Num Android 12 sem o fused, o mesmo.
        assertEquals(gpsEDepoisNetwork, pedidosDaPosicao(31, ligados("gps", "network")))
    }

    @Test
    fun testSoOsProvedoresLigados() {
        assertEquals(listOf(PedidoAoProvedor("gps", 30_000)), pedidosDaPosicao(30, ligados("gps")))
        assertEquals(listOf(PedidoAoProvedor("network", 30_000)), pedidosDaPosicao(30, ligados("network")))
        assertEquals(listOf(PedidoAoProvedor("network", 30_000)), pedidosDaPosicao(34, ligados("network")))
        assertEquals(emptyList<PedidoAoProvedor>(), pedidosDaPosicao(30, ligados()))
        assertEquals(emptyList<PedidoAoProvedor>(), pedidosDaPosicao(34, ligados()))
        // O fused não existe antes do Android 12.
        assertEquals(emptyList<PedidoAoProvedor>(), pedidosDaPosicao(30, ligados("fused")))
    }
}
