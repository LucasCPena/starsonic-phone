package br.com.starsonic.phone.distribuicao

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import br.com.starsonic.phone.App
import br.com.starsonic.phone.BuildConfig
import br.com.starsonic.phone.update.AndroidInstaller
import br.com.starsonic.phone.update.HttpUpdateNetwork
import br.com.starsonic.phone.update.PreferencesUpdateStore
import br.com.starsonic.phone.update.UpdateChannel
import br.com.starsonic.phone.update.UpdateDialog
import br.com.starsonic.phone.update.UpdateNotification
import br.com.starsonic.phone.update.UpdateUi
import br.com.starsonic.phone.update.UpdateWorker
import br.com.starsonic.phone.update.Updater
import br.com.starsonic.phone.update.heldDuringCalls
import kotlinx.coroutines.flow.Flow

/** Como o diagnóstico chama esta versão do app. */
const val NOME_DA_DISTRIBUICAO = "versão do link"

/** A atualização desta versão: pelo GitHub, como sempre foi. */
fun criarAtualizacoes(app: App): Atualizacoes = AtualizacoesDoLink(app)

/**
 * A atualização da versão do link (spec 7.6): o canal da versão instalada (o de teste para as -rc), com o APK das tags
 * android-v. Ligação em andamento: qualquer ligação do app (tocando, chamando ou atendida). No build de debug não há
 * canal (um APK de release, de outra assinatura, nem o atualizaria): só o canal de teste dos testes do emulador.
 */
class AtualizacoesDoLink(private val app: App) : Atualizacoes {
    val updater: Updater by lazy {
        Updater(
            core = app.core,
            network = HttpUpdateNetwork("$USER_AGENT/${BuildConfig.VERSION_NAME}"),
            installer = installer,
            store = PreferencesUpdateStore(app),
            installedVersion = BuildConfig.VERSION_NAME,
            inCall = { app.calls.state.value != null },
            cacheDir = { app.cacheDir },
            channel = if (BuildConfig.DEBUG) null else UpdateChannel.of(BuildConfig.VERSION_NAME),
            testChannels = BuildConfig.DEBUG,
            log = { line -> app.note("atualização: $line") },
        )
    }

    /** A instalação pelo Android: a permissão de instalar apps e a sessão do PackageInstaller. */
    val installer: AndroidInstaller by lazy { AndroidInstaller(app) { line -> app.note("atualização: $line") } }

    override fun comecar() {
        UpdateWorker.schedule(app)
    }

    override fun naTela(naTela: Boolean) = updater.onScreen(naTela)

    override fun procurarAoAbrir() = updater.checkSoon()

    override fun confirmacoes(emLigacao: Flow<Boolean>): Flow<Intent?> =
        heldDuringCalls(installer.confirmation, emLigacao)

    override fun tomarConfirmacao(confirmacao: Intent): Boolean = installer.takeConfirmation(confirmacao)

    @Composable
    override fun Aviso() {
        val update by updater.ui.collectAsState()
        val context = LocalContext.current
        update?.let { shown ->
            if (shown is UpdateUi.Offer) LaunchedEffect(shown) { UpdateNotification.cancel(context) }
            UpdateDialog(shown, onUpdate = updater::accept, onDismiss = updater::dismiss)
        }
    }

    private companion object {
        const val USER_AGENT = "Starsonic Phone Android"
    }
}
