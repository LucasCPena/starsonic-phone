package br.com.starsonic.phone.distribuicao

import br.com.starsonic.phone.update.PreferencesUpdateStore
import br.com.starsonic.phone.update.UpdateNotification
import br.com.starsonic.phone.update.UpdateWorker
import br.com.starsonic.phone.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Test

class DistribuicaoDoLinkTest {
    @Test
    fun oLinkSeChamaVersaoDoLink() = assertEquals("versão do link", NOME_DA_DISTRIBUICAO)

    @Test
    fun osNomesQueALojaLimpaSaoOsDoLink() {
        assertEquals(NomesDaAtualizacao.TRABALHO, UpdateWorker.NAME)
        assertEquals(NomesDaAtualizacao.CANAL, UpdateNotification.CHANNEL_ID)
        assertEquals(NomesDaAtualizacao.PREFERENCIAS, PreferencesUpdateStore.FILE)
        assertEquals(NomesDaAtualizacao.APK, Updater.APK_NAME)
    }
}
