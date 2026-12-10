package br.com.starsonic.phone

import android.content.pm.PackageManager
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import androidx.work.WorkInfo
import androidx.work.WorkManager
import br.com.starsonic.phone.data.Account
import br.com.starsonic.phone.distribuicao.AtualizacoesDaLoja
import br.com.starsonic.phone.distribuicao.NomesDaAtualizacao
import br.com.starsonic.phone.engine.Transport
import br.com.starsonic.phone.main.MainActivity
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A versão da loja no emulador (só no APK de testes do sabor loja). Ela roda por cima da versão do link, que os testes
 * de antes deixaram instalada: o mesmo pacote, a mesma chave de debug, e o banco do WorkManager com o trabalho
 * `atualizacao` que o link agendou. A loja não atualiza o app (quem atualiza é a Google Play), não pede a permissão de
 * instalar apps, não leva o atualizador e cancela o que o link deixou.
 */
@RunWith(AndroidJUnit4::class)
class LojaTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val emulator = Emulator(compose)
    private val app = emulator.app
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun prepare() {
        device.wakeUp()
        device.executeShellCommand("svc power stayon true")
        device.executeShellCommand("wm dismiss-keyguard")
    }

    @After
    fun close() {
        scenario?.close()
        emulator.waitUntil("as telas do app fecharem") { emulator.finishMainActivities() == 0 }
    }

    @Test
    fun aLojaNaoTemAAtualizacao() {
        assertTrue("a atualização da loja", app.atualizacoes is AtualizacoesDaLoja)

        val info = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        val permissions = info.requestedPermissions.orEmpty().toList()
        assertFalse("sem a permissão de instalar apps: $permissions",
            "android.permission.REQUEST_INSTALL_PACKAGES" in permissions)

        try {
            Class.forName("br.com.starsonic.phone.update.Updater")
            fail("a classe do atualizador não devia existir na loja")
        } catch (expected: ClassNotFoundException) {
            // É o esperado.
        }

        // O trabalho que o link agendou nos testes de antes está no banco do WorkManager, cancelado (o App.onCreate da
        // loja o cancela ao começar). Sem o trabalho, a conferência não conferiria nada: ele precisa estar lá.
        val work = WorkManager.getInstance(app)
        emulator.waitUntil("o trabalho de atualização do link, cancelado", 10_000,
            details = { "estados: " + states(work) }) {
            states(work).let { it.isNotEmpty() && it.all { state -> state == WorkInfo.State.CANCELLED } }
        }
    }

    @Test
    fun aLojaEntraNoRamalEMostraAPolitica() {
        emulator.startClean()
        app.store.save(Account(emulator.registrar, Transport.TCP, "2001", emulator.senha))
        scenario = ActivityScenario.launch(MainActivity::class.java)
        emulator.waitForText("Conectado · ${emulator.registrar}")
        emulator.openMenu("menu-sobre")
        emulator.waitForText("Política de privacidade")
    }

    private fun states(work: WorkManager): List<WorkInfo.State> =
        work.getWorkInfosForUniqueWork(NomesDaAtualizacao.TRABALHO).get().map { it.state }
}
