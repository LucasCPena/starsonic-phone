package br.com.starsonic.phone.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatTextosTest {
    @Test
    fun aFalhaSemTextoDizQueNaoAbriu() {
        assertEquals("Não deu para abrir o arquivo. Tente de novo.", textoDaFalhaAoAbrir(null))
    }

    @Test
    fun aFalhaComTextoMostraOTexto() {
        assertEquals("Arquivo expirado", textoDaFalhaAoAbrir("Arquivo expirado"))
    }
}
