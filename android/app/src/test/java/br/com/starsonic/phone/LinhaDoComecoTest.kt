package br.com.starsonic.phone

import org.junit.Assert.assertEquals
import org.junit.Test

class LinhaDoComecoTest {
    @Test
    fun aLinhaDoComecoDizAVersaoEADistribuicao() = assertEquals(
        "app: Starsonic Phone 0.3.0 (versão da loja) começou, Android 16 (API 36), Motorola moto g",
        linhaDoComeco("0.3.0", "versão da loja", "16", 36, "Motorola", "moto g"),
    )
}
