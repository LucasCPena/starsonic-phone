package br.com.starsonic.phone.permissions

/**
 * O que falta no celular para o app receber ligações: cada item é um aviso da faixa (spec 11.1), na ordem da
 * prioridade. A tela Permissões explica cada um com o mesmo texto.
 */
enum class Banner(val text: String) {
    NOTIFICATIONS("Permita as notificações para receber ligações."),
    MICROPHONE("Permita o microfone para fazer e receber ligações."),
    FULL_SCREEN("Permita a tela cheia para ver as ligações com o celular bloqueado."),
    BATTERY("Libere o uso de bateria para receber ligações com o app fechado."),
    LOCATION_PRECISE("Permita a localização precisa para mandar a posição no expediente."),
    LOCATION_ALWAYS("Permita a localização o tempo todo para mandar a posição com o app fechado."),
    LOCATION_OFF("Ligue a localização do celular para mandar a posição no expediente."),
    ;

    /** É um aviso da localização (só para quem manda a posição). */
    val isLocation: Boolean
        get() = this == LOCATION_PRECISE || this == LOCATION_ALWAYS || this == LOCATION_OFF

    companion object {
        /** Os avisos das ligações, na ordem (a seção "Para as ligações chegarem"). */
        val calls: List<Banner> = entries.filter { !it.isLocation }

        /** Os avisos da localização, na ordem (a seção "Para a localização"). */
        val location: List<Banner> = entries.filter { it.isLocation }
    }
}

/**
 * Os avisos da faixa: um por vez, o primeiro que falta na ordem da prioridade. Os da localização vêm depois dos das
 * ligações e só para quem manda a posição ([sends]: a empresa ligou, o celular está ligado ao chat e tem a marca).
 */
object Banners {
    /** O aviso da faixa, ou null se nada falta. */
    fun first(
        notificationsOk: Boolean,
        microphoneOk: Boolean,
        fullScreenOk: Boolean,
        batteryOk: Boolean,
        sends: Boolean = false,
        preciseOk: Boolean = true,
        alwaysOk: Boolean = true,
        locationOn: Boolean = true,
    ): Banner? =
        missing(notificationsOk, microphoneOk, fullScreenOk, batteryOk, sends, preciseOk, alwaysOk, locationOn)
            .firstOrNull()

    /** Todos os que faltam, na ordem da prioridade (os itens da tela Permissões). */
    fun missing(
        notificationsOk: Boolean,
        microphoneOk: Boolean,
        fullScreenOk: Boolean,
        batteryOk: Boolean,
        sends: Boolean = false,
        preciseOk: Boolean = true,
        alwaysOk: Boolean = true,
        locationOn: Boolean = true,
    ): List<Banner> =
        buildList {
            if (!notificationsOk) add(Banner.NOTIFICATIONS)
            if (!microphoneOk) add(Banner.MICROPHONE)
            if (!fullScreenOk) add(Banner.FULL_SCREEN)
            if (!batteryOk) add(Banner.BATTERY)
            if (sends) {
                if (!preciseOk) add(Banner.LOCATION_PRECISE)
                if (!alwaysOk) add(Banner.LOCATION_ALWAYS)
                if (!locationOn) add(Banner.LOCATION_OFF)
            }
        }
}
