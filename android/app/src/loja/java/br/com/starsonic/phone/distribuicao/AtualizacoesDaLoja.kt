package br.com.starsonic.phone.distribuicao

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.work.WorkManager
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** O que a versão do link deixou no celular e a da loja apaga, cada coisa pelo nome que o link usava. */
interface LimpezaDoLink {
    /** Cancela o trabalho [nome] do WorkManager (a verificação de 24 h do link). */
    fun cancelarTrabalho(nome: String)

    /** Apaga o canal de notificação [id]. */
    fun apagarCanal(id: String)

    /** Apaga as preferências [nome]. */
    fun apagarPreferencias(nome: String)

    /** Apaga o [arquivo] da pasta de cache do app. */
    fun apagarDoCache(arquivo: String)
}

/** A [LimpezaDoLink] no Android. Mexe no disco: fora da thread principal. */
class AndroidLimpezaDoLink(private val context: Context) : LimpezaDoLink {
    override fun cancelarTrabalho(nome: String) {
        WorkManager.getInstance(context).cancelUniqueWork(nome)
    }

    override fun apagarCanal(id: String) {
        context.getSystemService(NotificationManager::class.java).deleteNotificationChannel(id)
    }

    override fun apagarPreferencias(nome: String) {
        context.deleteSharedPreferences(nome)
    }

    override fun apagarDoCache(arquivo: String) {
        File(context.cacheDir, arquivo).delete()
    }
}

/**
 * A atualização da versão da loja: não há. Quem atualiza é a Google Play, então o app não procura versão nova, não
 * avisa e não instala nada. Quem já teve a versão do link neste celular e trocou pela da loja ainda tem o que ela
 * deixou: ao começar, o app apaga o trabalho de 24 h, o canal de notificação, as preferências e o APK baixado
 * ([NomesDaAtualizacao]). A limpeza roda pelo [executar] (o disco não é lido na thread principal), e uma que falha
 * não impede as outras nem o app.
 */
class AtualizacoesDaLoja(
    private val limpeza: LimpezaDoLink,
    private val executar: (Runnable) -> Unit,
) : Atualizacoes {
    override fun comecar() {
        executar(Runnable {
            runCatching { limpeza.cancelarTrabalho(NomesDaAtualizacao.TRABALHO) }
            runCatching { limpeza.apagarCanal(NomesDaAtualizacao.CANAL) }
            runCatching { limpeza.apagarPreferencias(NomesDaAtualizacao.PREFERENCIAS) }
            runCatching { limpeza.apagarDoCache(NomesDaAtualizacao.APK) }
        })
    }

    override fun naTela(naTela: Boolean) = Unit

    override fun procurarAoAbrir() = Unit

    override fun confirmacoes(emLigacao: Flow<Boolean>): Flow<Intent?> = flowOf(null)

    override fun tomarConfirmacao(confirmacao: Intent): Boolean = false

    @Composable
    override fun Aviso() = Unit
}
