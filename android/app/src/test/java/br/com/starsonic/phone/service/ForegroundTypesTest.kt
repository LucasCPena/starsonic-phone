package br.com.starsonic.phone.service

import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Os tipos do serviço em primeiro plano, do mais completo ao de sempre: com a localização, cada opção vem com o tipo
 * location e depois sem ele (o Android pode recusá-lo; o serviço cai na opção seguinte). A lista sempre termina numa
 * opção sem o location.
 */
class ForegroundTypesTest {
    private val special = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
    private val location = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
    private val phoneCall = ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
    private val microphone = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE

    @Test
    fun `the location type comes first and the plain type last`() {
        assertEquals(
            listOf(special or location, special),
            foregroundTypes(sdk = 34, call = false, microphone = false, location = true),
        )
    }

    @Test
    fun `before Android 10 there is no location type`() {
        assertEquals(listOf(0), foregroundTypes(sdk = 28, call = false, microphone = false, location = true))
        assertEquals(listOf(0), foregroundTypes(sdk = 28, call = true, microphone = true, location = true))
    }

    @Test
    fun `from Android 10 the location type is the only one for an old base`() {
        assertEquals(listOf(location, 0), foregroundTypes(sdk = 29, call = false, microphone = false, location = true))
    }

    @Test
    fun `without the location the types are the ones from before`() {
        assertEquals(listOf(special), foregroundTypes(sdk = 34, call = false, microphone = false, location = false))
        assertEquals(listOf(0), foregroundTypes(sdk = 28, call = false, microphone = false, location = false))
        assertEquals(
            listOf(special or phoneCall or microphone, special or phoneCall, special),
            foregroundTypes(sdk = 34, call = true, microphone = true, location = false),
        )
        assertEquals(
            listOf(special or phoneCall, special),
            foregroundTypes(sdk = 34, call = true, microphone = false, location = false),
        )
        assertEquals(listOf(0), foregroundTypes(sdk = 29, call = false, microphone = false, location = false))
    }

    @Test
    fun `in a call each option goes with the location and then without it`() {
        val full = special or phoneCall or microphone
        val noMicrophone = special or phoneCall
        assertEquals(
            listOf(full or location, full, noMicrophone or location, noMicrophone, special or location, special),
            foregroundTypes(sdk = 34, call = true, microphone = true, location = true),
        )
        assertEquals(
            listOf(noMicrophone or location, noMicrophone, special or location, special),
            foregroundTypes(sdk = 34, call = true, microphone = false, location = true),
        )
    }

    @Test
    fun `the microphone type needs Android 11`() {
        assertEquals(
            listOf(phoneCall or location, phoneCall, location, 0),
            foregroundTypes(sdk = 29, call = true, microphone = true, location = true),
        )
        assertEquals(
            listOf(
                phoneCall or microphone or location, phoneCall or microphone, phoneCall or location, phoneCall, location, 0,
            ),
            foregroundTypes(sdk = 30, call = true, microphone = true, location = true),
        )
    }

    @Test
    fun `the note is only for a location that was asked for and lost`() {
        val asked = foregroundTypes(sdk = 34, call = false, microphone = false, location = true)
        assertEquals(false, locationLost(asked, special or location))   // aceito
        assertEquals(true, locationLost(asked, special))                // caiu na opção sem ele
        assertEquals(true, locationLost(asked, null))                   // nenhuma opção entrou
        val notAsked = foregroundTypes(sdk = 34, call = false, microphone = false, location = false)
        assertEquals(false, locationLost(notAsked, special))
        assertEquals(false, locationLost(notAsked, null))
    }

    @Test
    fun `a refused microphone with the location accepted is not a lost location`() {
        val call = foregroundTypes(sdk = 34, call = true, microphone = true, location = true)
        // O Android recusou o microfone em segundo plano e aceitou phoneCall com a localização (o caso de Android 14).
        assertEquals(false, locationLost(call, special or phoneCall or location))
    }
}
