package br.com.starsonic.phone

import android.app.Instrumentation
import android.app.Notification
import android.app.NotificationManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.os.Vibrator
import android.util.DisplayMetrics
import android.view.Display
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import br.com.starsonic.phone.main.MainActivity
import br.com.starsonic.phone.service.SipService
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Socket
import java.util.regex.Pattern
import org.junit.Assert.assertTrue

/**
 * O andaime dos testes no emulador, com o motor de verdade e o registrador falso do CI rodando no computador
 * (tests/smoke/fake_registrar.py, ramal 2001; o emulador o vê em 10.0.2.2). Argumentos do am instrument:
 * registrar (o endereço do registrador), porta (a porta de controle dele) e senha (a senha que ele aceita).
 *
 * As esperas, quando falham, trazem o fim do log do motor e a tela.
 *
 * Nas telas do app: o menu do cabeçalho ([openMenu]), o texto de um campo ([editableText]), a área de toque
 * ([assertTouchAtLeast48]) e o texto desenhado inteiro ([drawnText] e [assertWholeText], o conferidor estrito de todos os
 * testes do visual).
 *
 * Para os testes do visual: as fotos das telas ([saveScreen]), a tela, a letra e o tema do emulador (com o
 * [restoreLook]), a saída da otimização de bateria ([revokeBattery], com o [restoreBattery]) e os contatos da agenda
 * ([insertContact]).
 *
 * Para o Bipe ao digitar: o que o app fez com cada tecla ([keyToneLog]) e o modo de toque do celular ([withRingerMode]).
 *
 * Para os testes de ponta a ponta com o chat (o LocationFlowTest e o ChatFlowTest): a limpeza em partes ([cleanUp]), a
 * ligação ao chat esquecida também no disco ([forgetTheChat]) e os textos da tela para as falhas ([visibleTexts]).
 */
class Emulator(private val compose: ComposeTestRule) {
    val app: App = ApplicationProvider.getApplicationContext()
    private val arguments = InstrumentationRegistry.getArguments()
    val registrar: String = arguments.getString("registrar") ?: "10.0.2.2"
    val controlPort: Int = (arguments.getString("porta") ?: "5070").toInt()
    val senha: String = arguments.getString("senha") ?: "senha-certa"

    /**
     * O começo de cada teste: o serviço de um teste anterior (ou o que o MY_PACKAGE_REPLACED iniciou com a conta
     * de uma classe anterior) para, e a conta dele sai do motor; a conta gravada e a que ainda estiver no motor
     * saem.
     */
    fun startClean() {
        SipService.stop(app)
        waitUntil("o serviço parar") { !SipService.running }
        app.store.clear()
        app.gateway.removeAccount()
    }

    /** Espera o texto aparecer numa tela do app. */
    fun waitForText(text: String, timeoutMillis: Long = 20_000) =
        waitUntil("\"$text\" na tela", timeoutMillis) { showsText(text) }

    /** Uma tela do app na frente mostra o texto (com o app em segundo plano, nenhuma mostra). */
    fun showsText(text: String): Boolean = shows { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    /** Uma tela do app na frente tem o elemento com a etiqueta [tag]. */
    fun showsTag(tag: String): Boolean = shows { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    // Sem nenhuma tela do Compose na frente (o app em segundo plano), o Compose lança IllegalStateException.
    private fun shows(found: () -> Boolean): Boolean =
        try {
            found()
        } catch (e: IllegalStateException) {
            false
        }

    /** Espera a condição; se ela não vem, a falha traz o fim do log do motor e a tela (e [details], se houver). */
    fun waitUntil(what: String, timeoutMillis: Long = 20_000, details: () -> String = { "" }, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMillis
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(100)
        }
        val extra = details().let { if (it.isEmpty()) "" else "\n$it" }
        throw AssertionError(
            "Sem $what em ${timeoutMillis / 1000} s.$extra\nLigações:\n${callLogcat()}\nMotor:\n${engineLog()}\nTela:\n${screen()}",
        )
    }

    /** As primeiras linhas da árvore da tela do app (ou o motivo de não haver uma). */
    fun screen(): String =
        try {
            compose.onRoot().printToString().lines().take(SCREEN_LINES).joinToString("\n")
        } catch (e: Throwable) {
            "(${e.message?.lines()?.firstOrNull()})"
        }

    /** As últimas linhas do motor no logcat (o app as escreve com a tag StarsonicMotor nos builds de debug). */
    fun engineLog(): String = logcat("StarsonicMotor:I", 12)

    /**
     * As últimas linhas do caminho das ligações (StarsonicLigacao, nos builds de debug), os avisos da ponte com o
     * Telecom (StarsonicTelecom: o Telecom que recusou uma ligação) e os do Telecom e das notificações do Android.
     */
    fun callLogcat(): String = logcat("StarsonicLigacao:V StarsonicTelecom:W TelecomFramework:W NotificationService:W", 20)

    /** Alguma linha do motor no logcat (desde o último [clearLogcat]) tem [text]. */
    fun engineLogHas(text: String): Boolean = logcatLines("StarsonicMotor:I").any { text in it }

    /**
     * As linhas do Bipe ao digitar no logcat desde o último [clearLogcat] (StarsonicTeclas, nos builds de debug): o que o
     * app fez com cada tecla, como "bipe da tecla (Teclado): tocou".
     */
    fun keyToneLog(): List<String> = logcatLines("StarsonicTeclas:V")

    /**
     * Roda [block] com o celular no modo de toque [mode] (o normal ou o só vibrando: o AudioManager.RINGER_MODE_*, que o
     * app muda sem a permissão do Não perturbe do Android) e volta ao modo de antes no fim, também quando [block] falha.
     */
    fun <T> withRingerMode(mode: Int, block: () -> T): T {
        val audio = app.getSystemService(AudioManager::class.java)
        // Sem vibração, o Android troca o só vibrando pelo silencioso, e sair do silencioso pede a permissão do Não
        // perturbe: o modo de antes não voltaria.
        assertTrue("o emulador com vibração", app.getSystemService(Vibrator::class.java).hasVibrator())
        val before = audio.ringerMode
        audio.ringerMode = mode
        try {
            waitUntil("o celular no modo de toque $mode", details = { "Modo de toque: ${audio.ringerMode}" }) { audio.ringerMode == mode }
            return block()
        } finally {
            audio.ringerMode = before
        }
    }

    /** Limpa o logcat: uma linha que aparece depois é nova. */
    fun clearLogcat() {
        shell("logcat -c")
    }

    private fun logcat(filter: String, lines: Int): String =
        logcatLines(filter).filter { "Cannot find conference" !in it }
            .takeLast(lines)
            .joinToString("\n") { it.take(200) }

    private fun logcatLines(filter: String): List<String> =
        shell("logcat -d -v brief -s $filter").filter { !it.startsWith("-----") }

    /**
     * Um comando no shell do aparelho (com o usuário shell, que pode, por exemplo, gravar na agenda); a saída, linha a
     * linha (lida até o fim: o comando acabou). O comando é separado nos espaços, sem um shell: nada de aspas.
     */
    fun shell(command: String): List<String> {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readLines() }
    }

    /** Um comando na porta de controle do registrador falso (ex.: PASSWORD <senha>, RING 2001): a resposta. */
    fun control(command: String): String = controlLines(command, multiLine = false).firstOrNull().orEmpty()

    /** As linhas do último SDP que o telefone mandou (num pedido ou numa resposta): o VIDEO SDP, sem o END. */
    fun lastSdp(): List<String> = controlLines("VIDEO SDP", multiLine = true)

    /** O registro de ligações do registrador (LOG), sem o END: inv-out 2001 486, reinv-in 2002 sendonly... */
    fun callLog(): List<String> = controlLines("LOG", multiLine = true)

    /** Os REGISTER aceitos do ramal 2001 com Expires > 0. */
    fun registers(): Int = control("REGISTERS 2001").toInt()

    /**
     * O wake lock da conexão ([SipService.WAKE_LOCK_TAG]) está preso agora: ele aparece na seção "Wake Locks" do
     * dumpsys power (o histórico, mais embaixo, guarda os antigos e não conta), como no build/android/check-boot.sh.
     */
    fun connectionWakeLockHeld(): Boolean {
        val tag = "'${SipService.WAKE_LOCK_TAG}'"
        var section = false
        for (line in shell("dumpsys power")) {
            when {
                line.trim().startsWith("Wake Locks: size=") -> section = true
                section && line.isBlank() -> section = false
                section && tag in line -> return true
            }
        }
        return false
    }

    /** O título da notificação fixa do app (canal "conexao"), ou null se ela não está lá. */
    fun connectionNotificationTitle(): String? =
        app.getSystemService(NotificationManager::class.java).activeNotifications
            .firstOrNull { it.notification.channelId == SipService.CHANNEL_ID }
            ?.notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()

    private fun controlLines(command: String, multiLine: Boolean): List<String> =
        Socket(registrar, controlPort).use { socket ->
            socket.soTimeout = 5_000
            val writer = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
            writer.write(command + "\n")
            writer.flush()
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            if (!multiLine) return@use listOfNotNull(reader.readLine())
            generateSequence { reader.readLine() }.takeWhile { it != "END" }.toList()
        }

    /** Abre o menu do cabeçalho da tela principal e toca na linha [tag] dele (menu-configuracoes ou menu-sobre). */
    fun openMenu(tag: String) {
        waitUntil("o menu do cabeçalho") { showsTag("menu") }
        compose.onNodeWithTag("menu").performClick()
        waitUntil("o item $tag do menu") { showsTag(tag) }
        compose.onNodeWithTag(tag).performClick()
    }

    /** O texto do campo [tag] (os da tela Entrar). */
    fun editableText(tag: String): String =
        compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    /**
     * Espera o teclado do celular abrir de vez, com o elemento [tag] parado na janela (a posição dele, mesmo fora da parte
     * à vista): enquanto o teclado sobe, a tela anda com ele (o imePadding e o pan da janela), e um toque no meio da subida
     * pode cair fora do botão. É o que a pessoa faz: o teclado já abriu quando ela toca no botão. Serve para o toque logo
     * depois do primeiro campo tocado (no run 40477577855, com a regra v2 do Compose, o Entrar do Editar foi tocado com o
     * teclado ainda abrindo e não entrou).
     */
    fun waitForTheKeyboard(tag: String) {
        waitUntil("o teclado do celular aberto") { keyboardShown() }
        var last: Offset? = null
        var still = 0
        waitUntil("$tag parado com o teclado aberto") {
            val now = compose.onNodeWithTag(tag).fetchSemanticsNode().positionInWindow
            still = if (now == last) still + 1 else 0
            last = now
            still >= KEYBOARD_STILL_POLLS
        }
    }

    // O teclado do celular aparece na janela da tela da frente.
    private fun keyboardShown(): Boolean {
        var shown = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()
            val insets = activity?.window?.decorView?.let(ViewCompat::getRootWindowInsets)
            shown = insets?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
        return shown
    }

    /** A área de toque do elemento [tag] tem pelo menos 48 × 48 dp (spec 3.3), mesmo com o desenho menor. */
    fun assertTouchAtLeast48(tag: String) {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        val minimum = with(node.layoutInfo.density) { 48.dp.toPx() }
        val touch = node.touchBoundsInRoot
        assertTrue(
            "a área de toque de $tag tem ${touch.width} × ${touch.height} px (pelo menos $minimum)",
            touch.width >= minimum - 0.5f && touch.height >= minimum - 0.5f,
        )
    }

    /**
     * O texto desenhado dentro do elemento [tag], na árvore sem a fusão: o [text], ou, sem ele, o único texto que há lá
     * dentro (o do selo, que o esconde do leitor de tela: ele só aparece na árvore sem a fusão).
     */
    fun drawnText(tag: String, text: String? = null): SemanticsNodeInteraction {
        val drawn = if (text == null) SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) else hasText(text)
        return compose.onNode(hasAnyAncestor(hasTestTag(tag)) and drawn, useUnmergedTree = true)
    }

    /** O texto do nó [node], como foi desenhado. */
    fun textOf(node: SemanticsNodeInteraction): String = node.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("")

    /** O layout do texto do nó [node]: as linhas e o corte. */
    fun textLayoutOf(node: SemanticsNodeInteraction): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    /** As linhas do [text] no [layout], para as falhas. */
    fun linesOf(text: String, layout: TextLayoutResult): String =
        (0 until layout.lineCount).joinToString(" | ") { "\"${text.substring(layout.getLineStart(it), layout.getLineEnd(it))}\"" }

    /**
     * O texto do nó [node] desenhado inteiro dentro do elemento [container] (com a letra grande, spec 3.3): todo ele nas
     * linhas, sem reticências e com a caixa dentro da do elemento; com [wholeWords], quebrando só nos espaços, nunca no meio
     * de uma palavra. O hasVisualOverflow não serve: o TextLayoutResult que a semântica de um Text simples refaz usa a
     * largura máxima que ele recebeu, e um texto mais curto que ela (o nome de um cartão numa linha só) sai como
     * transbordando. A falha mostra as linhas e as caixas.
     */
    fun assertWholeText(what: String, container: String, node: SemanticsNodeInteraction, wholeWords: Boolean = true) {
        val semantics = node.fetchSemanticsNode()
        val text = textOf(node)
        val layout = textLayoutOf(node)
        val brokenWord = wholeWords && (0 until layout.lineCount - 1).any { line ->
            val end = layout.getLineEnd(line)
            end in 1 until text.length && !text[end - 1].isWhitespace() && !text[end].isWhitespace()
        }
        val box = Rect(semantics.positionInRoot, semantics.size.toSize())
        val outer = compose.onNodeWithTag(container, useUnmergedTree = true).fetchSemanticsNode()
            .let { Rect(it.positionInRoot, it.size.toSize()) }
        val inside = box.left >= outer.left - 1 && box.top >= outer.top - 1 && box.right <= outer.right + 1 &&
            box.bottom <= outer.bottom + 1
        val whole = !brokenWord && inside && layout.getLineEnd(layout.lineCount - 1) == text.length &&
            (0 until layout.lineCount).none(layout::isLineEllipsized)
        assertTrue("$what inteiro: \"$text\" desenhado como ${linesOf(text, layout)}, em $box (em $container: $outer)", whole)
    }

    /** Pede o fim das MainActivity que ainda não acabaram (as de fora do ActivityScenario também) e diz quantas eram. */
    fun finishMainActivities(): Int {
        var alive = 0
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val monitor = ActivityLifecycleMonitorRegistry.getInstance()
            val activities = LIVE_STAGES.flatMap { monitor.getActivitiesInStage(it) }.filterIsInstance<MainActivity>()
            activities.filter { !it.isFinishing }.forEach { it.finish() }
            alive = activities.size
        }
        return alive
    }

    /**
     * Uma nota na saída do am instrument ("Nota do teste: ..."), que o run-emulator-tests.sh mostra numa anotação do
     * run: o que não é falha, mas não pode passar calado.
     */
    fun note(text: String) {
        val line = "\nNota do teste: $text\n"
        InstrumentationRegistry.getInstrumentation()
            .sendStatus(0, Bundle().apply { putString(Instrumentation.REPORT_KEY_STREAMRESULT, line) })
    }

    // A limpeza e as falhas dos testes de ponta a ponta com o chat.

    /**
     * A ligação ao chat (e a marca da explicação) sai do celular, também do disco (o arquivo "chat" fica sem nada), e
     * com ela a lista da empresa (o arquivo lista-da-empresa.json some): um processo novo do app, sem o chat de teste,
     * falaria com o chat de verdade.
     */
    fun forgetTheChat() {
        app.chatStore.clear()
        val file = File(app.dataDir, "shared_prefs/chat.xml")
        waitUntil("a ligação ao chat fora do disco", details = { "O arquivo: ${fileText(file)}" }) {
            fileText(file)?.contains("name=") != true
        }
        val list = File(app.filesDir, "lista-da-empresa.json")
        waitUntil("a lista da empresa fora do disco") { !list.exists() }
    }

    private fun fileText(file: File): String? =
        try {
            file.readText()
        } catch (e: IOException) {
            null
        }

    /** Os textos da tela agora (do app, ou de uma janela do Android por cima dele), para as falhas. */
    fun visibleTexts(): String =
        try {
            UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).findObjects(By.text(ANY_TEXT))
                .mapNotNull { runCatching { it.text }.getOrNull() }
                .joinToString(" | ")
                .take(TEXTS_CHARS)
        } catch (e: RuntimeException) {
            "(sem os textos: $e)"
        }

    /** Roda cada parte da limpeza, mesmo que uma anterior falhe; a primeira falha sobe no fim. */
    fun cleanUp(vararg parts: () -> Unit) {
        var failure: Throwable? = null
        for (part in parts) {
            try {
                part()
            } catch (e: Throwable) {
                if (failure == null) failure = e
            }
        }
        failure?.let { throw it }
    }

    // As fotos das telas (R19) e o que os testes do visual mudam no emulador: a tela, a letra e o tema.

    /**
     * Guarda a tela inteira do aparelho (a barra de status, o app e a navegação, como a pessoa vê) em PNG, em
     * telas/[name] na pasta do app no armazenamento externo (/sdcard/Android/data/br.com.starsonic.phone/files): o
     * android.yml a copia do emulador logo depois da classe e a publica no artefato telas-<commit>, para a conferência
     * com os quadros do canvas. Espera a tela parar (as animações e o último quadro). Uma foto que não sai não derruba o
     * teste: vira uma nota ([note]).
     */
    fun saveScreen(name: String) {
        compose.waitForIdle()
        Thread.sleep(SCREEN_SETTLE_MILLIS)
        val problem = try {
            val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            if (shot == null) {
                "o Android não tirou a foto"
            } else {
                val folder = File(app.getExternalFilesDir(null), SCREENS_FOLDER).apply { mkdirs() }
                FileOutputStream(File(folder, name)).use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                shot.recycle()
                null
            }
        } catch (e: IOException) {
            "não gravou: ${e.message}"
        }
        if (problem != null) note("a tela $name não foi salva ($problem)")
    }

    // A tela, a letra e o tema de antes de os testes do visual os mudarem (o [restoreLook] os devolve).
    private var displayChanged = false
    private var fontScaleBefore: String? = null
    private var nightBefore: String? = null

    /** A tela dos quadros do canvas, 390 × 844 dp (780 × 1688 pixels em 320 dpi), para as fotos ([saveScreen]). */
    fun useCanvasDisplay() = useDisplay(780, 1688, 320)

    /**
     * A tela do emulador em [width] × [height] pixels e [density] dpi (wm size e wm density), até o [restoreLook].
     * Espera o Android passar a usá-la: uma tela aberta depois já nasce nela.
     */
    fun useDisplay(width: Int, height: Int, density: Int) {
        displayChanged = true
        shell("wm size ${width}x$height")
        shell("wm density $density")
        waitForDisplay(width, height, density)
    }

    /** A letra do celular em [scale] (o font_scale dos ajustes do Android), até o [restoreLook]. */
    fun setFontScale(scale: Float) {
        if (fontScaleBefore == null) fontScaleBefore = shell("settings get system font_scale").firstOrNull()?.trim().orEmpty()
        shell("settings put system font_scale $scale")
        waitUntil("a letra do celular em $scale") { app.resources.configuration.fontScale == scale }
    }

    /** O tema escuro ([night]) ou o claro do celular (cmd uimode night), até o [restoreLook]. */
    fun setNightMode(night: Boolean) {
        if (nightBefore == null) nightBefore = shell("cmd uimode night").firstOrNull()?.substringAfterLast(' ')?.trim().orEmpty()
        shell("cmd uimode night ${if (night) "yes" else "no"}")
        waitUntil("o tema ${if (night) "escuro" else "claro"} do celular") { isNight() == night }
    }

    // A saída da otimização de bateria que um teste tirou do app ([revokeBattery]).
    private var batteryRevoked = false

    /**
     * Tira o app da lista dos que ficam fora da otimização de bateria (o run-emulator-tests.sh o pôs nela) até o
     * [restoreBattery]: a faixa de avisos da tela principal e a tela Permissões mostram o aviso da bateria.
     */
    fun revokeBattery() {
        batteryRevoked = true
        shell("dumpsys deviceidle whitelist -${app.packageName}")
        waitUntil("o app sem a saída da otimização de bateria") { !ignoresBatteryOptimizations() }
    }

    /** Devolve a saída da otimização de bateria que o [revokeBattery] tirou (sem ele, nada). */
    fun restoreBattery() {
        if (!batteryRevoked) return
        batteryRevoked = false
        shell("dumpsys deviceidle whitelist +${app.packageName}")
        waitUntil("o app com a saída da otimização de bateria de volta") { ignoresBatteryOptimizations() }
    }

    private fun ignoresBatteryOptimizations(): Boolean =
        app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName)

    /** Devolve a tela, a letra e o tema que os testes do visual mudaram. */
    fun restoreLook() {
        if (displayChanged) {
            displayChanged = false
            shell("wm size reset")
            shell("wm density reset")
            val size = shell("wm size").first { it.startsWith("Physical size:") }.substringAfter(':').trim().split('x')
            val density = shell("wm density").first { it.startsWith("Physical density:") }.substringAfter(':').trim()
            waitForDisplay(size[0].toInt(), size[1].toInt(), density.toInt())
        }
        fontScaleBefore?.let { before ->
            fontScaleBefore = null
            val scale = before.toFloatOrNull() ?: 1f   // "null": nunca mudou, a letra padrão
            shell("settings put system font_scale $scale")
            waitUntil("a letra do celular de volta em $scale") { app.resources.configuration.fontScale == scale }
        }
        nightBefore?.let { before ->
            nightBefore = null
            val mode = before.takeIf { it in setOf("yes", "no", "auto") } ?: "no"
            shell("cmd uimode night $mode")
            if (mode != "auto") waitUntil("o tema do celular de volta") { isNight() == (mode == "yes") }
        }
    }

    private fun isNight(): Boolean =
        app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun waitForDisplay(width: Int, height: Int, density: Int) =
        waitUntil("a tela de ${width}x$height em $density dpi") {
            val metrics = displayMetrics()
            metrics.widthPixels == width && metrics.heightPixels == height && metrics.densityDpi == density &&
                app.resources.configuration.densityDpi == density
        }

    // O tamanho da tela inteira, com o do wm size e o do wm density (de qualquer contexto, também o do app).
    @Suppress("DEPRECATION")
    private fun displayMetrics(): DisplayMetrics = DisplayMetrics().also {
        app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(it)
    }

    /**
     * Põe na agenda do emulador, pelo shell (content insert, numa conta local), o contato [given] [family] ([family] pode
     * ser vazio) com o celular [number], e devolve o id dele (raw_contacts) para o [removeContact]. O shell separa os
     * argumentos nos espaços, sem aspas: um espaço do número vai como o espaço que não quebra (U+00A0), que a tela
     * mostra igual.
     */
    fun insertContact(given: String, family: String, number: String): Long {
        val before = rawContactIds()
        shell("content insert --uri $RAW_CONTACTS --bind account_type:n: --bind account_name:n:")
        val id = (rawContactIds() - before).singleOrNull()
            ?: throw AssertionError("o contato $given $family não entrou na agenda (raw_contacts: ${rawContactIds()})")
        val names = "--bind data2:s:$given" + if (family.isEmpty()) "" else " --bind data3:s:$family"
        shell("content insert --uri $DATA --bind raw_contact_id:l:$id --bind mimetype:s:$NAME_TYPE $names")
        shell(
            "content insert --uri $DATA --bind raw_contact_id:l:$id --bind mimetype:s:$PHONE_TYPE " +
                "--bind data1:s:${number.replace(' ', ' ')} --bind data2:i:2",
        )
        return id
    }

    /** Tira da agenda o contato [id] do [insertContact], de vez (como o adaptador de sincronização). */
    fun removeContact(id: Long) {
        shell("content delete --uri $RAW_CONTACTS/$id?caller_is_syncadapter=true")
    }

    private fun rawContactIds(): Set<Long> =
        shell("content query --uri $RAW_CONTACTS --projection _id").mapNotNull { RAW_ID.find(it)?.groupValues?.get(1)?.toLong() }
            .toSet()

    private companion object {
        val LIVE_STAGES = listOf(
            Stage.PRE_ON_CREATE, Stage.CREATED, Stage.STARTED, Stage.RESUMED, Stage.PAUSED, Stage.STOPPED, Stage.RESTARTED,
        )

        // A pasta das fotos, na pasta do app no armazenamento externo (o android.yml a copia com esse nome).
        const val SCREENS_FOLDER = "telas"

        // O tempo para a tela parar antes da foto: as animações (o menu, as pílulas, o toque) e o último quadro.
        const val SCREEN_SETTLE_MILLIS = 800L

        // Quantas olhadas seguidas (uma a cada 100 ms) com o elemento no mesmo lugar: o teclado acabou de subir.
        const val KEYBOARD_STILL_POLLS = 5

        // As linhas da árvore da tela numa falha: com 30, a tela Entrar parava no campo do servidor (run 40477577855).
        const val SCREEN_LINES = 90

        // Os textos da tela numa falha ([visibleTexts]): até quantos caracteres, e o padrão que acha qualquer texto.
        const val TEXTS_CHARS = 1_000
        val ANY_TEXT: Pattern = Pattern.compile(".+", Pattern.DOTALL)

        const val RAW_CONTACTS = "content://com.android.contacts/raw_contacts"
        const val DATA = "content://com.android.contacts/data"
        const val NAME_TYPE = "vnd.android.cursor.item/name"
        const val PHONE_TYPE = "vnd.android.cursor.item/phone_v2"
        val RAW_ID = Regex("""_id=(\d+)""")
    }
}
