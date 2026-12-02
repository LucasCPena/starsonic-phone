package br.com.starsonic.phone.service

import android.content.pm.ServiceInfo
import android.os.Build

/**
 * Os tipos com que o [SipService] tenta entrar em primeiro plano, do mais completo ao de sempre; o serviço usa o
 * primeiro que o Android aceitar. [sdk] é o Android do celular.
 * - Os de sempre: specialUse (Android 14+; antes, nenhum tipo). Com a ligação que usa o microfone ([call]), phoneCall
 *   (Android 10+) e, com a permissão do microfone ([microphone], Android 11+), também o microphone: phoneCall e
 *   microphone, depois só phoneCall, por último os de sempre.
 * - Com a [location] (o celular localiza no expediente, Android 10+), cada opção vem com o tipo location e depois
 *   sem ele: o Android recusa o location (sem a permissão da localização, ou com o app em segundo plano) e o serviço
 *   cai na opção seguinte. A lista sempre termina numa opção sem o location.
 */
internal fun foregroundTypes(sdk: Int, call: Boolean, microphone: Boolean, location: Boolean): List<Int> {
    val base = if (sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
    val options = if (!call || sdk < Build.VERSION_CODES.Q) {
        listOf(base)
    } else {
        val phoneCall = base or ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
        if (microphone && sdk >= Build.VERSION_CODES.R) {
            listOf(phoneCall or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE, phoneCall, base)
        } else {
            listOf(phoneCall, base)
        }
    }
    if (!location || sdk < Build.VERSION_CODES.Q) return options
    return options.flatMap { listOf(it or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION, it) }
}
