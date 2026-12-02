package br.com.starsonic.phone.permissions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A faixa de avisos: um por vez, na ordem da prioridade (Global Constraints). */
class BannersTest {
    // Os avisos com [sends]: as ligações em dia ([calls]) ou todas faltando, e a localização como dada.
    private fun missing(
        sends: Boolean,
        calls: Boolean = true,
        precise: Boolean = true,
        always: Boolean = true,
        on: Boolean = true,
    ) = Banners.missing(
        calls, calls, calls, calls, sends = sends, preciseOk = precise, alwaysOk = always, locationOn = on,
    )

    @Test
    fun `everything denied shows the notifications banner`() {
        val banner = Banners.first(notificationsOk = false, microphoneOk = false, fullScreenOk = false, batteryOk = false)
        assertEquals(Banner.NOTIFICATIONS, banner)
        assertEquals("Permita as notificações para receber ligações.", banner?.text)
    }

    @Test
    fun `only the battery shows the battery banner`() {
        val banner = Banners.first(notificationsOk = true, microphoneOk = true, fullScreenOk = true, batteryOk = false)
        assertEquals(Banner.BATTERY, banner)
        assertEquals("Libere o uso de bateria para receber ligações com o app fechado.", banner?.text)
    }

    @Test
    fun `everything allowed shows no banner`() {
        assertNull(Banners.first(notificationsOk = true, microphoneOk = true, fullScreenOk = true, batteryOk = true))
    }

    @Test
    fun `the banners follow the priority`() {
        assertEquals(Banner.MICROPHONE, Banners.first(true, false, false, false))
        assertEquals("Permita o microfone para fazer e receber ligações.", Banner.MICROPHONE.text)
        assertEquals(Banner.FULL_SCREEN, Banners.first(true, true, false, false))
        assertEquals("Permita a tela cheia para ver as ligações com o celular bloqueado.", Banner.FULL_SCREEN.text)
        // A tela Permissões mostra todos os que faltam, na mesma ordem.
        assertEquals(
            listOf(Banner.NOTIFICATIONS, Banner.FULL_SCREEN, Banner.BATTERY),
            Banners.missing(notificationsOk = false, microphoneOk = true, fullScreenOk = false, batteryOk = false),
        )
    }

    @Test
    fun testAvisosDaLocalizacaoSoParaQuemManda() {
        // sends = false: nenhum aviso da localização, mesmo sem permissão e com a localização desligada.
        assertEquals(emptyList<Banner>(), missing(sends = false, precise = false, always = false, on = false))
        assertNull(
            Banners.first(true, true, true, true, false, preciseOk = false, alwaysOk = false, locationOn = false),
        )
        assertEquals(listOf(Banner.LOCATION_PRECISE), missing(sends = true, precise = false))
        assertEquals(listOf(Banner.LOCATION_ALWAYS), missing(sends = true, always = false))
        assertEquals(listOf(Banner.LOCATION_OFF), missing(sends = true, on = false))
    }

    @Test
    fun testOrdemDosAvisos() {
        // Tudo faltando: os quatro das ligações e depois PRECISE, ALWAYS, OFF.
        assertEquals(
            listOf(
                Banner.NOTIFICATIONS, Banner.MICROPHONE, Banner.FULL_SCREEN, Banner.BATTERY,
                Banner.LOCATION_PRECISE, Banner.LOCATION_ALWAYS, Banner.LOCATION_OFF,
            ),
            missing(sends = true, calls = false, precise = false, always = false, on = false),
        )
        // Com as ligações em dia, o primeiro aviso da faixa é o da localização precisa.
        assertEquals(
            Banner.LOCATION_PRECISE,
            Banners.first(true, true, true, true, true, preciseOk = false, alwaysOk = false, locationOn = false),
        )
        assertEquals("Permita a localização precisa para mandar a posição no expediente.", Banner.LOCATION_PRECISE.text)
        assertEquals(
            "Permita a localização o tempo todo para mandar a posição com o app fechado.",
            Banner.LOCATION_ALWAYS.text,
        )
        assertEquals("Ligue a localização do celular para mandar a posição no expediente.", Banner.LOCATION_OFF.text)
    }
}
