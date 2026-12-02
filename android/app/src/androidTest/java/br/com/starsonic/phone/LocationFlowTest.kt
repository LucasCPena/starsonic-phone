package br.com.starsonic.phone

import android.Manifest
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationManager
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.Process
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import br.com.starsonic.phone.data.Account
import br.com.starsonic.phone.engine.Transport
import br.com.starsonic.phone.location.AndroidLocationAccess
import br.com.starsonic.phone.main.MainActivity
import br.com.starsonic.phone.service.SipService
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import kotlin.math.abs
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A localização do motorista no emulador, de ponta a ponta (spec 4.2; o protocolo do chat, seção 13), com o motor de
 * verdade, o registrador falso do CI (ver [Emulator]) e o chat falso (tests/smoke/fake_chat.py), que o android.yml
 * sobe no computador do CI e o emulador vê em 10.0.2.2:8090. O argumento chat do am instrument é o endereço dele: o
 * app de debug passa a usá-lo pelo gancho [App.useTestChat], e só deixa o HTTP sem TLS para 10.0.2.2. Nenhum pedido
 * vai ao chat de verdade nem ao mapa.
 *
 * O teste liga o celular ao chat pelas Configurações, passa pela explicação e pelas Permissões, espera a posição de
 * teste chegar ao chat falso, com a notificação fixa dizendo que localiza, e então o chat falso pausa a pessoa. No fim,
 * sem a marca de vista, o Permissões e bateria das Configurações passa antes pela explicação. A posição vem de
 * provedores de teste do Android (a localização de teste liberada para o app pelo appops) em todos os que o app pode
 * escolher (o fused, no Android 12 ou mais novo, o gps e o network), de novo a cada segundo. A primeira posição depois
 * de o celular começar a localizar pode ficar para a volta seguinte, um minuto depois: o app não manda a que o Android
 * já tinha antes de ele começar.
 *
 * O passo que falha diz qual é e traz, antes do resto, o que o chat falso recebeu (o GET /controle) e os textos da
 * tela; a foto da tela vai para a pasta telas (localizacao-falha.png), que o android.yml publica. No fim, também depois
 * de uma falha, a ligação ao chat sai do celular (um processo novo do app, sem o chat de teste, falaria com o chat de
 * verdade), os provedores de teste saem, e a bateria, a localização de teste e a localização do celular voltam como
 * estavam. As permissões da localização ficam: tirar uma permissão fecha o app, e os testes com ele.
 */
@RunWith(AndroidJUnit4::class)
class LocationFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val emulator = Emulator(compose)
    private val app = emulator.app
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val chat: String = InstrumentationRegistry.getArguments().getString("chat") ?: "http://10.0.2.2:8090"
    private val connected by lazy { "Conectado · ${emulator.registrar}" }
    private val locationManager: LocationManager = app.getSystemService(LocationManager::class.java)
    private var scenario: ActivityScenario<MainActivity>? = null

    // A hora do começo do teste: o log de diagnóstico conta a partir dela.
    private var startedAt = 0L

    // Os provedores de teste, a posição que eles dão agora (o feeder a põe em todos, a cada segundo) e o problema que
    // ele achou (para a falha). O que a limpeza desfaz: a localização de teste liberada e a do celular ligada aqui.
    private val testProviders = CopyOnWriteArrayList<String>()
    private var feeder: ScheduledExecutorService? = null

    @Volatile
    private var position = TEST_LAT to TEST_LON

    @Volatile
    private var feedProblem: String? = null
    private var mockLocationAllowed = false
    private var locationTurnedOn = false

    @Before
    fun prepare() {
        startedAt = System.currentTimeMillis()
        // Antes de tudo, o chat falso no lugar do de verdade (o gancho só vale no build de debug).
        app.useTestChat(chat)
        // A tela acesa e sem bloqueio, como num celular em uso.
        device.wakeUp()
        device.executeShellCommand("svc power stayon true")
        device.executeShellCommand("wm dismiss-keyguard")
        emulator.startClean()
        app.chatStore.clear()
    }

    @After
    fun close() {
        cleanUp(
            { scenario?.close() },
            ::forgetTheChat,
            ::removeTheTestProviders,
            { emulator.restoreBattery() },
            { if (locationTurnedOn) emulator.shell("cmd location set-location-enabled false") },
        )
    }

    @Test
    fun testLigaLocalizaEPausa() {
        step("1 (as permissões, a posição de teste e o chat falso)") {
            resetTheFakeChat()
            app.store.save(Account(emulator.registrar, Transport.TCP, "2001", emulator.senha, ACCOUNT_NAME))
            turnTheLocationOn()
            grantTheLocation()
            mockTheProviders()
            // Com tudo dado, a tela Permissões de depois da explicação seguiria sozinha (como a do primeiro Entrar); a
            // bateria por liberar a segura na tela, como no R28 do SettingsFlowTest. Ela volta no passo 3.
            emulator.revokeBattery()
        }
        step("2 (Configurações, Chat da empresa, o código, Ligar ao chat)") { link() }
        step("3 (a explicação, o Continuar e as Permissões da localização)") { explainAndAllow() }
        step("3 (a explicação não volta na abertura seguinte)") { explanationOnlyOnce() }
        step("4 (a posição chega ao chat, com a notificação)") { positionArrives() }
        step("5 (o chat pausa a pessoa)") { pause() }
        step("6 (o Permissões e bateria passa antes pela explicação)") { permissionsThroughTheExplanation() }
    }

    // Passo 2: abre o app conectado e liga o celular ao chat com o código, pelas Configurações.
    private fun link() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        emulator.waitForText(connected)
        openSettings()
        assertTrue("o Chat da empresa sem a ligação", emulator.showsText(NOT_LINKED))
        compose.onNodeWithTag("config-chat").performScrollTo().performClick()
        emulator.waitUntil("a tela Chat da empresa") { emulator.showsTag("chat-codigo") }
        compose.onNodeWithTag("chat-codigo").performScrollTo().performTextInput(CODE)
        emulator.waitUntil("o código no campo", details = { "O campo: \"${emulator.editableText("chat-codigo")}\"" }) {
            emulator.editableText("chat-codigo") == CODE
        }
        // O código é o primeiro campo tocado: o teclado do celular abre agora, e o toque no Ligar espera ele subir.
        emulator.waitForTheKeyboard("chat-ligar")
        emulator.waitUntil("o Ligar ao chat pronto (a conta lida)") { enabled("chat-ligar") }
        compose.onNodeWithTag("chat-ligar").performScrollTo().performClick()
        emulator.waitForText(LINKED)
    }

    // Passo 3: as Configurações com a empresa e o expediente; na tela principal, a explicação; o Continuar dela abre as
    // Permissões, com a seção da localização (desenhada em maiúsculas: "PARA A LOCALIZAÇÃO") e as duas já dadas.
    private fun explainAndAllow() {
        compose.onNodeWithTag("voltar").performClick()
        emulator.waitUntil("as Configurações") { emulator.showsTag("config-chat") }
        // A consulta ao chat já respondeu: o Chat da empresa diz a empresa e o expediente.
        emulator.waitForText(SCHEDULE_LINE)
        assertTrue("o Chat da empresa ligado", emulator.showsText(LINKED))
        compose.onNodeWithTag("voltar").performClick()
        // Na tela principal, a explicação abre sozinha: a empresa ligou a localização, e o celular manda.
        emulator.waitUntil("a explicação da localização") { emulator.showsTag("explicacao") }
        assertTrue("a explicação diz a empresa", emulator.showsText(MANAGERS))
        compose.onNodeWithTag("explicacao-continuar").performScrollTo().performClick()
        emulator.waitUntil("a tela Permissões com a seção da localização") {
            emulator.showsTag("continuar") && emulator.showsText(LOCATION_SECTION)
        }
        for (row in listOf("precisa", "tempo-todo")) {
            assertTrue("a localização $row permitida", emulator.showsTag("permitida-localizacao-$row"))
        }
        compose.onNodeWithTag("continuar").performScrollTo().performClick()
        emulator.waitUntil("a tela principal") { emulator.showsTag("aba-teclado") }
        emulator.restoreBattery()
    }

    // Passo 3, a marca de vista: depois do Continuar, a abertura seguinte do app não mostra a explicação de novo.
    private fun explanationOnlyOnce() {
        assertTrue("a marca de vista gravada", app.chatStore.explicacaoVista())
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        emulator.waitForText(connected)
        emulator.waitUntil("a tela principal") { emulator.showsTag("aba-teclado") }
        val location = app.location.ui.value
        assertTrue(
            "o celular manda, e a explicação teria por que abrir: $location",
            location.empresa != null && location.ligada && location.manda,
        )
        repeat(QUIET_POLLS) {
            assertFalse("a explicação abriu de novo", emulator.showsTag("explicacao"))
            Thread.sleep(POLL_MILLIS)
        }
    }

    // Passo 4: o chat falso recebeu a posição de teste (só os campos do protocolo), a notificação fixa diz que o
    // celular localiza, e o Android aceitou o tipo da localização no primeiro plano.
    private fun positionArrives() {
        var sent: JSONObject? = null
        emulator.waitUntil("um PUT com a posição de teste no chat falso", ARRIVAL_MILLIS) {
            sent = positionsSent().firstOrNull { near(it, TEST_LAT, TEST_LON) }
            sent != null
        }
        // O celular manda só isto (nem o endereço, nem a velocidade).
        assertEquals("os campos do PUT", setOf("lat", "lon", "precisao", "idadeMs"), sent!!.keys().asSequence().toSet())
        emulator.waitUntil("a notificação fixa com \"$LOCATING\"", ARRIVAL_MILLIS, details = ::notificationNow) {
            notificationText() == LOCATING
        }
        checkTheDiagnostics(LOCATING_NOTE)
    }

    // Passo 5: o chat falso passa a pausar a pessoa (na consulta e nos PUTs, que respondem 409 pausada). As
    // Configurações dizem a pausa, e a notificação fixa perde o texto da localização.
    private fun pause() {
        openSettings()
        emulator.waitForText(SCHEDULE_LINE)
        control("""{"pausada": true}""")
        // Parado, o celular só manda de 2 em 2 min; 100 m adiante (50 m ou mais), ele manda na volta seguinte do ciclo,
        // no máximo 1 min depois, e o chat falso responde 409 pausada.
        position = MOVED_LAT to TEST_LON
        emulator.waitUntil(
            "\"$PAUSED\" nas Configurações e a notificação sem o texto da localização",
            ARRIVAL_MILLIS,
            details = ::notificationNow,
        ) { emulator.showsText(PAUSED) && connectionNotification() != null && notificationText() == null }
        val requests = fakeChatState().getJSONArray("pedidos")
        val answered = (0 until requests.length()).map(requests::getString)
        assertTrue("o chat falso respondeu 409 pausada a um PUT: ${answered.takeLast(10)}", PAUSED_PUT in answered)
        checkTheDiagnostics(PAUSED_NOTE)
    }

    // Passo 6, nas Configurações do passo 5: sem a marca de vista (como depois de outra pessoa entrar no celular), o
    // Permissões e bateria mostra antes a explicação, que vem antes do pedido do Android (spec 3.2). O voltar dela
    // volta às Configurações; o Continuar segue para as Permissões, e o Continuar delas volta às Configurações.
    private fun permissionsThroughTheExplanation() {
        app.chatStore.desmarcarExplicacaoVista()
        assertTrue("as Configurações", emulator.showsTag("config-permissoes"))
        compose.onNodeWithTag("config-permissoes").performScrollTo().performClick()
        emulator.waitUntil("a explicação antes das Permissões") { emulator.showsTag("explicacao") }
        device.pressBack()
        emulator.waitUntil("as Configurações, depois do voltar da explicação") {
            emulator.showsTag("config-permissoes")
        }
        compose.onNodeWithTag("config-permissoes").performScrollTo().performClick()
        emulator.waitUntil("a explicação de novo (o voltar não grava a marca)") { emulator.showsTag("explicacao") }
        compose.onNodeWithTag("explicacao-continuar").performScrollTo().performClick()
        emulator.waitUntil("a tela Permissões com a seção da localização") {
            emulator.showsTag("continuar") && emulator.showsText(LOCATION_SECTION)
        }
        assertTrue("a marca de vista gravada", app.chatStore.explicacaoVista())
        compose.onNodeWithTag("continuar").performScrollTo().performClick()
        emulator.waitUntil("as Configurações, depois do Continuar") { emulator.showsTag("config-permissoes") }
    }

    private fun openSettings() {
        emulator.openMenu("menu-configuracoes")
        emulator.waitUntil("as Configurações") { emulator.showsTag("config-chat") }
    }

    // O botão [tag] está ligado (sem o Disabled da semântica).
    private fun enabled(tag: String): Boolean =
        SemanticsProperties.Disabled !in compose.onNodeWithTag(tag).fetchSemanticsNode().config

    // A localização do próprio celular (sem ela, o app manda o semLocalizacao). O emulador já a traz ligada; se não,
    // ela liga aqui e desliga no fim.
    private fun turnTheLocationOn() {
        if (locationManager.isLocationEnabled) return
        locationTurnedOn = true
        emulator.shell("cmd location set-location-enabled true")
        emulator.waitUntil("a localização do celular ligada") { locationManager.isLocationEnabled }
    }

    // A localização precisa e a do tempo todo, pelo UiAutomation, como a pessoa as daria nas janelas do Android.
    private fun grantTheLocation() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        for (permission in LOCATION_PERMISSIONS) automation.grantRuntimePermission(app.packageName, permission)
        val access = AndroidLocationAccess(app)
        emulator.waitUntil(
            "a localização precisa e a do tempo todo dadas ao app",
            details = { "Precisa: ${access.precisa()}; tempo todo: ${access.tempoTodo()}" },
        ) { access.precisa() && access.tempoTodo() }
    }

    // A localização de teste liberada para o app (appops) e um provedor de teste em cada um que o app pode escolher (o
    // primeiro que existe e está ligado, na ordem do AndroidPositionSource), cada um com a posição de agora, de novo a
    // cada segundo: o pedido do app acha sempre uma recente (o Android entrega a última, se ela tem menos de 30 s).
    private fun mockTheProviders() {
        emulator.shell("appops set ${app.packageName} ${AppOpsManager.OPSTR_MOCK_LOCATION} allow")
        mockLocationAllowed = true
        val ops = app.getSystemService(AppOpsManager::class.java)
        emulator.waitUntil("a localização de teste liberada para o app (appops)") {
            ops.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), app.packageName) ==
                AppOpsManager.MODE_ALLOWED
        }
        for (provider in PROVIDERS) {
            locationManager.addTestProvider(
                provider, false, false, false, false, true, true, true,
                ProviderProperties.POWER_USAGE_LOW, ProviderProperties.ACCURACY_FINE,
            )
            testProviders += provider
            locationManager.setTestProviderEnabled(provider, true)
        }
        feed()
        for (provider in PROVIDERS) {
            emulator.waitUntil("o provedor de teste $provider ligado") { locationManager.isProviderEnabled(provider) }
        }
        assertEquals("a posição de teste em todos os provedores", null, feedProblem)
        feeder = Executors.newSingleThreadScheduledExecutor().apply {
            scheduleWithFixedDelay(::feed, FEED_MILLIS, FEED_MILLIS, TimeUnit.MILLISECONDS)
        }
    }

    // Põe a posição de agora em cada provedor de teste (no feeder, a cada segundo); um problema fica para a falha.
    private fun feed() {
        val (lat, lon) = position
        for (provider in testProviders) {
            try {
                locationManager.setTestProviderLocation(provider, testLocation(provider, lat, lon))
            } catch (e: RuntimeException) {
                feedProblem = "$provider: $e"
            }
        }
    }

    // Uma posição completa, tirada agora (o Android recusa uma sem a hora, a precisão ou o relógio desde o boot).
    private fun testLocation(provider: String, lat: Double, lon: Double) = Location(provider).apply {
        latitude = lat
        longitude = lon
        accuracy = ACCURACY_METERS
        time = System.currentTimeMillis()
        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
    }

    // A limpeza dos provedores: o feeder para, e os provedores de teste saem antes de a localização de teste voltar a
    // negada (sem ela, o Android ignora o pedido para tirá-los).
    private fun removeTheTestProviders() {
        feeder?.shutdownNow()
        feeder?.awaitTermination(FEEDER_STOP_SECONDS, TimeUnit.SECONDS)
        feeder = null
        val providers = testProviders.toList()
        testProviders.clear()
        val removals = providers.map { provider -> { locationManager.removeTestProvider(provider) } }
        cleanUp(*removals.toTypedArray(), ::denyTheMock)
    }

    private fun denyTheMock() {
        if (!mockLocationAllowed) return
        mockLocationAllowed = false
        emulator.shell("appops set ${app.packageName} ${AppOpsManager.OPSTR_MOCK_LOCATION} deny")
    }

    // A ligação ao chat (e a marca da explicação) sai do celular, também do disco (o arquivo "chat" fica sem nada): um
    // processo novo do app, sem o chat de teste, falaria com o chat de verdade.
    private fun forgetTheChat() {
        app.chatStore.clear()
        val file = File(app.dataDir, "shared_prefs/chat.xml")
        emulator.waitUntil("a ligação ao chat fora do disco", details = { "O arquivo: ${textOf(file)}" }) {
            textOf(file)?.contains("name=") != true
        }
    }

    private fun textOf(file: File): String? =
        try {
            file.readText()
        } catch (e: IOException) {
            null
        }

    // O chat falso de volta ao começo (o estado padrão, sem chaves, PUTs nem pedidos), ou a falha diz que ele não
    // respondeu.
    private fun resetTheFakeChat() {
        try {
            control("""{"zerar": true}""")
        } catch (e: IOException) {
            throw AssertionError("o chat falso não respondeu em $chat (o android.yml o sobe antes do emulador): $e", e)
        }
    }

    // Um POST na rota de controle do chat falso (tests/smoke/fake_chat.py).
    private fun control(json: String) {
        val (status, body) = chatRequest("POST", "/controle", json)
        assertEquals("a resposta do chat falso ao controle $json ($body)", 204, status)
    }

    // O que o chat falso guardou: o estado, os corpos dos PUTs e os pedidos ("<método> <rota> <status>").
    private fun fakeChatState(): JSONObject {
        val (status, body) = chatRequest("GET", "/controle")
        assertEquals("a resposta do chat falso ao GET /controle ($body)", 200, status)
        return JSONObject(body)
    }

    // Os corpos dos PUTs com uma posição (lat e lon) que o chat falso recebeu, na ordem.
    private fun positionsSent(): List<JSONObject> {
        val puts = fakeChatState().getJSONArray("puts")
        return (0 until puts.length()).mapNotNull(puts::optJSONObject).filter { it.has("lat") && it.has("lon") }
    }

    private fun near(put: JSONObject, lat: Double, lon: Double): Boolean =
        abs(put.optDouble("lat") - lat) < NEAR && abs(put.optDouble("lon") - lon) < NEAR

    // Um pedido ao chat falso: o status e o corpo da resposta.
    private fun chatRequest(method: String, path: String, body: String? = null): Pair<Int, String> {
        val connection = URI(chat + path).toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = HTTP_TIMEOUT_MILLIS
            connection.readTimeout = HTTP_TIMEOUT_MILLIS
            connection.useCaches = false
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            return status to (stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "")
        } finally {
            connection.disconnect()
        }
    }

    // A notificação fixa do app (canal "conexao"), ou null.
    private fun connectionNotification(): Notification? =
        app.getSystemService(NotificationManager::class.java).activeNotifications
            .firstOrNull { it.notification.channelId == SipService.CHANNEL_ID }?.notification

    // O texto da notificação fixa (o de baixo do título), ou null.
    private fun notificationText(): String? =
        connectionNotification()?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    // A notificação fixa de agora, para as falhas.
    private fun notificationNow(): String {
        val extras = connectionNotification()?.extras ?: return "Notificação fixa: nenhuma"
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)
        return "Notificação fixa: \"$title\", texto \"${extras.getCharSequence(Notification.EXTRA_TEXT)}\""
    }

    // O log de diagnóstico desde o começo do teste: tem a linha [expected] (a prova de que ele foi lido), nenhuma linha
    // diz que o Android não deixou o tipo da localização no primeiro plano (o SipService anota isso) e nenhuma tem a
    // posição de teste (a posição nunca vai a log).
    private fun checkTheDiagnostics(expected: String) {
        var lines = emptyList<String>()
        emulator.waitUntil(
            "\"$expected\" no log de diagnóstico",
            details = { "O log: ${lines.takeLast(DIAGNOSTIC_LINES)}" },
        ) {
            lines = diagnosticsSinceTheStart()
            lines.any { expected in it }
        }
        val refused = lines.filter { LOCATION_TYPE_REFUSED in it }
        assertTrue("o Android recusou o tipo da localização no primeiro plano: $refused", refused.isEmpty())
        val leaked = lines.filter { line -> POSITION_TEXTS.any { it in line } }
        assertTrue("a posição no log de diagnóstico: ${leaked.take(DIAGNOSTIC_LINES)}", leaked.isEmpty())
    }

    // As linhas do log de diagnóstico escritas desde o começo do teste. Cada registro começa com a data e a hora (as do
    // DiagnosticsLog), e as linhas de dentro dele (uma mensagem SIP) seguem a dele. Um arquivo trocado no meio da
    // leitura (o log passou do tamanho) fica para a volta seguinte da espera.
    private fun diagnosticsSinceTheStart(): List<String> {
        val all = try {
            app.diagnostics.file().readLines(Charsets.UTF_8)
        } catch (e: IOException) {
            return emptyList()
        }
        var recent = false
        return all.filter { line ->
            stampOf(line)?.let { recent = it >= startedAt }
            recent
        }
    }

    private fun stampOf(line: String): Long? =
        try {
            Instant.from(STAMP.parse(line.take(STAMP_LENGTH))).toEpochMilli()
        } catch (e: DateTimeException) {
            null
        }

    // Os textos da tela agora (do app, ou de uma janela do Android por cima dele), para as falhas.
    private fun visibleTexts(): String =
        try {
            device.findObjects(By.text(ANY_TEXT)).mapNotNull { runCatching { it.text }.getOrNull() }
                .joinToString(" | ").take(TEXTS_CHARS)
        } catch (e: RuntimeException) {
            "(sem os textos: $e)"
        }

    // Um passo do teste. A falha diz o passo e traz, antes do resto da mensagem, o que o chat falso recebeu e os textos
    // da tela (o run-emulator-tests.sh mostra só o começo da falha), e a foto da tela vai para a pasta telas.
    private fun <T> step(name: String, block: () -> T): T =
        try {
            block()
        } catch (e: Throwable) {
            val message = e.message ?: e.toString()
            val texts = visibleTexts()
            try {
                emulator.saveScreen(FAILURE_SCREEN)
            } catch (x: Throwable) {
                // Sem a foto, a falha segue com o resto.
            }
            val state = try {
                chatRequest("GET", "/controle").second.take(STATE_CHARS)
            } catch (x: Exception) {
                "(sem resposta: $x)"
            }
            val feeding = feedProblem?.let { "\nProvedores de teste: $it" }.orEmpty()
            val rest = message.substringAfter('\n', "").let { if (it.isEmpty()) "" else "\n$it" }
            throw AssertionError(
                "Passo $name: ${message.substringBefore('\n')}\nChat falso (GET /controle): $state\nNa tela: $texts" +
                    feeding + rest,
                e,
            )
        }

    // Roda cada parte da limpeza, mesmo que uma anterior falhe; a primeira falha sobe no fim.
    private fun cleanUp(vararg parts: () -> Unit) {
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

    private companion object {
        // Os dados inventados do quadro: o código, a empresa e o nome da conta.
        const val CODE = "STAR-TEST-0001"
        const val COMPANY = "ACME Comércio Ltda"
        const val ACCOUNT_NAME = "Bruno Lima"

        // Os textos do quadro, letra por letra.
        const val NOT_LINKED = "Este celular não está ligado ao chat."
        const val LINKED = "Ligado ao chat da $COMPANY."
        const val SCHEDULE_LINE = "Localização no expediente: de segunda a sexta, das 8:00 às 18:00."
        const val MANAGERS = "Os gerentes da $COMPANY veem a posição num mapa, no PC."
        const val LOCATION_SECTION = "Para a localização"
        const val LOCATING = "Localização ligada no expediente"
        const val PAUSED = "Localização pausada pela empresa."

        // O que o log de diagnóstico do app diz (o LocationController e o SipService) e o que o chat falso registra.
        const val LOCATING_NOTE = "localização: ligada no expediente"
        const val PAUSED_NOTE = "localização: parada (pausada)"
        const val LOCATION_TYPE_REFUSED = "o Android não deixou o tipo da localização"
        const val PAUSED_PUT = "PUT /api/v1/localizacao/posicao 409"

        // A posição de teste (inventada) e o ponto 100 m ao sul dela, do passo 5; a distância que conta como a mesma
        // posição; e os começos dela que não podem aparecer no log de diagnóstico.
        const val TEST_LAT = -23.5505
        const val TEST_LON = -46.6333
        const val MOVED_LAT = -23.5514
        const val NEAR = 0.001
        const val ACCURACY_METERS = 5f
        val POSITION_TEXTS = listOf("-23.55", "-23,55", "-46.63", "-46,63")

        // Os provedores que o AndroidPositionSource escolhe, na ordem dele.
        val PROVIDERS: List<String> = listOfNotNull(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LocationManager.FUSED_PROVIDER else null,
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
        )
        val LOCATION_PERMISSIONS = listOf(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        )

        // As esperas (a da posição e a da pausa, do plano) e os tempos do feeder e das olhadas.
        const val ARRIVAL_MILLIS = 90_000L
        const val FEED_MILLIS = 1_000L
        const val FEEDER_STOP_SECONDS = 5L
        const val POLL_MILLIS = 100L
        const val QUIET_POLLS = 30   // 3 s sem a explicação
        const val HTTP_TIMEOUT_MILLIS = 5_000

        // O tamanho do que vai para uma falha e o nome da foto dela.
        const val STATE_CHARS = 2_000
        const val TEXTS_CHARS = 1_000
        const val DIAGNOSTIC_LINES = 20
        const val FAILURE_SCREEN = "localizacao-falha.png"
        val ANY_TEXT: Pattern = Pattern.compile(".+", Pattern.DOTALL)

        // A data e a hora do começo de cada registro do log de diagnóstico (como o DiagnosticsLog as escreve).
        val STAMP: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault())
        const val STAMP_LENGTH = 23
    }
}
