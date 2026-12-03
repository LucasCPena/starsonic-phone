package br.com.starsonic.phone

import android.app.Activity
import android.app.Instrumentation
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import br.com.starsonic.phone.chat.SituacaoDoChat
import br.com.starsonic.phone.data.Account
import br.com.starsonic.phone.data.CallSettings
import br.com.starsonic.phone.engine.Transport
import br.com.starsonic.phone.main.MainActivity
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.regex.Pattern
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * O chat do celular de ponta a ponta no emulador (a spec do chat no celular, seção 8), com o servidor do chat de
 * verdade no modo de teste, no computador do CI (tests/smoke/chat_de_teste.py, com a empresa ACME Comércio Ltda; o
 * emulador o vê em 10.0.2.2:8091), o motor de verdade e o registrador falso (ver [Emulator]). Os argumentos do am
 * instrument: chat (o endereço do chat de teste: o app de debug passa a usá-lo pelo gancho [App.useTestChat], e só
 * deixa o HTTP sem TLS para 10.0.2.2), codigo (o código da empresa de teste, que o android.yml lê do arquivo do
 * chat_de_teste.py) e os do registrador. O PC da Ana Souza é o [ColegaDeTeste], só pela API do chat.
 *
 * O celular entra com o ramal 2001, "Bruno Lima", e:
 * 1. liga ao chat pela aba Chat ("Ligar ao chat", o código em Configurações → Chat da empresa e a volta à aba);
 * 2. passa a aparecer na lista do PC só depois de o canal dele abrir (a regra da 0.4.0); até lá, a tentativa do canal
 *    fica segurada pela queda de teste ([App.derrubarChatParaTeste]);
 * 3. recebe a mensagem da Ana na lista, com o número de não lidas na conversa e na aba;
 * 4. abre a conversa e responde;
 * 5. com o app fechado, recebe a notificação, e o toque nela abre a conversa; com a conversa aberta atrás, o toque na
 *    notificação de um grupo novo abre o grupo e não lê a conversa de trás;
 * 6. na volta de uma queda do canal, avisa a mensagem que chegou nela ("1 mensagem não lida");
 * 7. manda uma foto com GPS (a de teste, que o Espresso-Intents dá no lugar do seletor de arquivos do Android), e a Ana
 *    a recebe como foto, com a miniatura, sem o GPS e com a orientação;
 * 8. passa a conta para o ramal 2009, "Diego Rocha" (o Editar): a conversa da Ana, a pasta da pessoa de antes e as
 *    notificações dela somem.
 *
 * O passo que falha diz qual é e traz, antes do resto, o chat no app (só ids e tipos), as notificações do chat e os
 * textos da tela; a foto da tela vai para a pasta telas (chat-falha.png), que o android.yml publica. No fim, também
 * depois de uma falha, a ligação ao chat sai do celular (um processo novo do app, sem o chat de teste, falaria com o
 * chat de verdade), a foto de teste sai do cache, e o Não perturbe do app volta como estava.
 */
@RunWith(AndroidJUnit4::class)
class ChatFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val emulator = Emulator(compose)
    private val app = emulator.app
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val argumentos = InstrumentationRegistry.getArguments()
    private val chat: String = argumentos.getString("chat") ?: "http://10.0.2.2:8091"
    private val codigo: String = argumentos.getString("codigo").orEmpty().trim()
    private val ana = ColegaDeTeste(chat)
    private val conectado by lazy { "Conectado · ${emulator.registrar}" }
    private val notificacoes: NotificationManager = app.getSystemService(NotificationManager::class.java)
    private var scenario: ActivityScenario<MainActivity>? = null
    private var configuracoesAntes: CallSettings? = null
    private var gravandoIntents = false
    private var toquesRepetidos = 0

    // Os ids do chat de teste: o Bruno (a pessoa do celular), a conversa a dois com a Ana, o grupo dela e as mensagens
    // que os passos seguintes procuram na tela.
    private var bruno = 0L
    private var dupla = 0L
    private var grupo = 0L
    private var bomDia = 0L
    private var maisUma = 0L

    @Before
    fun preparar() {
        // Antes de tudo, o chat de teste no lugar do de verdade (o gancho só vale no build de debug).
        app.useTestChat(chat)
        // A tela acesa e sem bloqueio, como num celular em uso.
        device.wakeUp()
        device.executeShellCommand("svc power stayon true")
        device.executeShellCommand("wm dismiss-keyguard")
        emulator.startClean()
        app.chatStore.clear()
        // O Não perturbe do app cala os avisos do chat: ele sai aqui e volta como estava no fim.
        configuracoesAntes = app.callSettings.settings.value
        app.callSettings.update { it.copy(doNotDisturb = false) }
        // Um aviso do chat que sobrou de um teste que falhou não engana este.
        for (aviso in avisosDoChat()) notificacoes.cancel(aviso.tag, aviso.id)
    }

    @After
    fun fechar() {
        if (toquesRepetidos > 0) emulator.note("ChatFlowTest: $toquesRepetidos toque(s) repetido(s) numa notificação")
        limpar(
            { if (gravandoIntents) Intents.release() },
            ::fecharAGaveta,
            { scenario?.close() },
            { emulator.waitUntil("as telas do app fecharem") { emulator.finishMainActivities() == 0 } },
            ::esquecerOChat,
            { File(app.cacheDir, PASTA_DA_FOTO).deleteRecursively() },
            { configuracoesAntes?.let { antes -> app.callSettings.update { antes } } },
        )
    }

    @Test
    fun oChatDePontaAPonta() {
        passo("0 (o PC da Ana no chat de teste e o celular conectado)") { comecar() }
        passo("1 (a aba Chat sem a ligação e o código no Chat da empresa)") { ligar() }
        passo("2 (antes de o canal abrir, o PC não vê o Bruno)") { antesDoCanal() }
        passo("1 (a volta à aba: \"$NENHUMA_CONVERSA\")") { voltarAAba() }
        passo("2 (depois de o canal abrir, o PC vê o Bruno)") { depoisDoCanal() }
        passo("3 (a mensagem da Ana na lista e na aba)") { receber() }
        passo("4 (o celular abre a conversa e responde)") { responder() }
        passo("5 (o app fechado: a notificação abre a conversa)") { avisoComOAppFechado() }
        passo("5 (a conversa aberta atrás: a notificação do grupo abre o grupo)") { avisoDoGrupo() }
        passo("6 (a queda do canal com o app no fundo)") { queda() }
        passo("7 (a foto com GPS chega à Ana sem ele)") { foto() }
        passo("8 (a troca de conta: nada da Ana fica)") { trocarDeConta() }
    }

    // Passo 0: o PC da Ana liga à empresa de teste e entra como ela; o celular abre conectado, com a conta do Bruno.
    private fun comecar() {
        assertTrue("falta o argumento codigo (o código da empresa de teste, do android.yml)", codigo.isNotEmpty())
        ana.ligar(codigo)
        ana.entrar(RAMAL_DA_ANA, ANA)
        app.store.save(Account(emulator.registrar, Transport.TCP, RAMAL_DO_BRUNO, emulator.senha, BRUNO))
        scenario = ActivityScenario.launch(MainActivity::class.java)
        emulator.waitForText(conectado)
    }

    // Passo 1: a aba Chat mostra o "Ligar ao chat", que abre o Chat da empresa; o código liga o celular, que entra no
    // chat como a conta. A tentativa do canal fica segurada desde antes do toque no Ligar ([SEGURA_O_CANAL_MS]): o
    // passo 2 olha a lista do PC com o Bruno já no chat, mas antes de o canal dele abrir.
    private fun ligar() {
        compose.onNodeWithTag("aba-chat").performClick()
        emulator.waitUntil("a aba Chat com o \"$LIGAR_AO_CHAT\"") { emulator.showsTag("chat-ligar") }
        assertTrue("o texto da aba sem a ligação", emulator.showsText(LIGUE_ESTE_CELULAR))
        compose.onNodeWithTag("chat-ligar").performScrollTo().assert(hasText(LIGAR_AO_CHAT)).performClick()
        emulator.waitUntil("a tela Chat da empresa") { emulator.showsTag("chat-codigo") }
        compose.onNodeWithTag("chat-codigo").performScrollTo().performTextInput(codigo)
        emulator.waitUntil("o código no campo") { emulator.editableText("chat-codigo") == codigo }
        // O código é o primeiro campo tocado: o teclado do celular abre agora, e o toque no Ligar espera ele subir.
        emulator.waitForTheKeyboard("chat-ligar")
        emulator.waitUntil("o Ligar ao chat pronto (a conta lida)") { ligado("chat-ligar") }
        app.derrubarChatParaTeste(SEGURA_O_CANAL_MS)
        compose.onNodeWithTag("chat-ligar").performScrollTo().performClick()
        emulator.waitForText(LIGADO)
    }

    // Passo 2, antes: o celular está ligado e entrado no chat (o Ligar entra como a conta), mas o canal está segurado.
    // O PC da Ana não vê o Bruno: quem só tem celular aparece depois de o celular abrir o canal.
    private fun antesDoCanal() {
        emulator.waitUntil("o chat do celular entrando, com o canal segurado") {
            app.chat.ui.value.situacao == SituacaoDoChat.ENTRANDO
        }
        val antes = nomesDe(ana.pessoas())
        assertFalse("o PC já via o Bruno Lima antes de o canal abrir: $antes", BRUNO in antes)
        assertEquals("o canal segurado durante a olhada", SituacaoDoChat.ENTRANDO, app.chat.ui.value.situacao)
    }

    // Passo 1, a volta: o voltar do Chat da empresa leva à aba, que mostra a lista vazia quando o canal abre (depois da
    // espera do passo 2) e a lista chega.
    private fun voltarAAba() {
        compose.onNodeWithTag("voltar").performClick()
        emulator.waitUntil("a aba Chat com \"$NENHUMA_CONVERSA\"", SEGURA_O_CANAL_MS + CANAL_MS) {
            emulator.showsText(NENHUMA_CONVERSA)
        }
    }

    // Passo 2, depois: com o canal aberto, o PC vê o Bruno, com o id que o celular tem no chat.
    private fun depoisDoCanal() {
        var colegas = emptyList<JSONObject>()
        esperarNoChat("o Bruno Lima na lista do PC", details = { "O PC vê: ${nomesDe(colegas)}" }) {
            colegas = ana.pessoas()
            BRUNO in nomesDe(colegas)
        }
        bruno = colegas.first { it.getString("nome") == BRUNO }.getLong("id")
        assertEquals("o id do Bruno no PC e no celular", bruno, app.chat.ui.value.eu)
    }

    // Passo 3: a Ana cria a conversa a dois e manda a mensagem. A lista mostra a Ana Souza com a prévia e 1 não lida, e
    // a aba Chat, o número 1.
    private fun receber() {
        dupla = ana.criarDupla(bruno)
        bomDia = ana.enviar(dupla, BOM_DIA)
        emulator.waitUntil(
            "a Ana Souza na lista, com a prévia e 1 não lida",
            details = { "A linha: ${textosDe("conversa-$dupla")}" },
        ) { textosDe("conversa-$dupla").containsAll(listOf(ANA, BOM_DIA, UMA_NAO_LIDA)) }
        abaComUmaNaoLida()
    }

    // Passo 4: o celular abre a conversa, com a mensagem da Ana à vista, e responde. A Ana vê a resposta, com o autor.
    private fun responder() {
        compose.onNodeWithTag("conversa-$dupla").performClick()
        emulator.waitUntil("a mensagem da Ana na conversa") { mostra(bomDia, BOM_DIA) }
        compose.onNodeWithTag("escrever").performTextInput(CONTRATO)
        emulator.waitUntil("a resposta no campo") { emulator.editableText("escrever") == CONTRATO }
        emulator.waitForTheKeyboard("enviar")
        compose.onNodeWithTag("enviar").performClick()
        var resposta: JSONObject? = null
        esperarNoChat("a resposta do Bruno nas mensagens da Ana") {
            resposta = ana.mensagens(dupla).lastOrNull { it.optString("texto") == CONTRATO }
            resposta != null
        }
        val enviada = resposta!!
        assertEquals("o autor da resposta, para a Ana", BRUNO, enviada.getJSONObject("autor").getString("nome"))
        val id = enviada.getLong("id")
        emulator.waitUntil("a resposta enviada na conversa do celular") { mostra(id, CONTRATO) }
    }

    // Passo 5: com o app no fundo (o Home), a mensagem da Ana avisa: a notificação "Ana Souza" com o texto dela, na
    // gaveta. O toque nela abre a conversa com a mensagem, lida (a notificação sai).
    private fun avisoComOAppFechado() {
        paraOFundo()
        val recebeu = ana.enviar(dupla, RECEBEU)
        esperarOAviso(dupla, ANA, RECEBEU)
        tocarNaNotificacao(ANA, RECEBEU) { mostra(recebeu, RECEBEU) }
        emulator.waitUntil("a conversa lida, sem a notificação", details = ::avisosAgora) {
            naoLidasDa(dupla) == 0 && avisoDa(dupla) == null
        }
    }

    // Passo 5, com a conversa da Ana aberta atrás (o Home de novo): a Ana cria o grupo com o Bruno e manda nele, e
    // depois na conversa a dois. O toque na notificação do grupo abre o grupo, e a conversa de trás não é lida: de
    // volta à lista, a Ana Souza continua com 1 não lida, e a notificação dela fica.
    private fun avisoDoGrupo() {
        paraOFundo()
        grupo = ana.criarGrupo(GRUPO, listOf(bruno))
        val rota = ana.enviar(grupo, ROTA)
        maisUma = ana.enviar(dupla, MAIS_UMA)
        esperarOAviso(grupo, "$ANA no $GRUPO", ROTA)
        esperarOAviso(dupla, ANA, MAIS_UMA)
        tocarNaNotificacao("$ANA no $GRUPO", ROTA) { mostra(rota, ROTA) }
        compose.onNodeWithTag("conversa-membros").assert(hasText(GRUPO))
        compose.onNodeWithTag("conversa-voltar").performClick()
        emulator.waitUntil(
            "a Ana Souza na lista, ainda com 1 não lida",
            details = { "A linha: ${textosDe("conversa-$dupla")}" },
        ) { textosDe("conversa-$dupla").containsAll(listOf(ANA, MAIS_UMA, UMA_NAO_LIDA)) }
        abaComUmaNaoLida()
        assertNotNull("a notificação da Ana Souza (a conversa de trás não foi lida). ${avisosAgora()}", avisoDa(dupla))
    }

    // Passo 6. Antes, a conversa da Ana, aberta pela lista, é lida (a notificação dela sai). Com o app no fundo, o
    // canal cai e só tenta de novo depois de [QUEDA_MS]; nesse tempo, a Ana manda. Na volta do canal, a notificação da
    // Ana Souza diz "1 mensagem não lida", e o toque nela abre a conversa com a mensagem.
    private fun queda() {
        compose.onNodeWithTag("conversa-$dupla").performClick()
        emulator.waitUntil("a última mensagem da Ana na conversa") { mostra(maisUma, MAIS_UMA) }
        emulator.waitUntil("a conversa da Ana lida, sem a notificação", details = ::avisosAgora) {
            naoLidasDa(dupla) == 0 && avisoDa(dupla) == null
        }
        paraOFundo()
        app.derrubarChatParaTeste(QUEDA_MS)
        emulator.waitUntil("o canal caído") { !app.chat.ui.value.conectado }
        val naQueda = ana.enviar(dupla, NA_QUEDA)
        esperarOAviso(dupla, ANA, UMA_NAO_LIDA, QUEDA_MS + CANAL_MS)
        tocarNaNotificacao(ANA, UMA_NAO_LIDA) { mostra(naQueda, NA_QUEDA) }
    }

    // Passo 7: a foto de teste (com GPS e a orientação 6, em cacheDir/chat/teste) vem do seletor de arquivos: o
    // Espresso-Intents responde ao ACTION_OPEN_DOCUMENT do clipe → "Arquivo" com a URI dela no FileProvider do app. O
    // Enviar a manda (pelo AndroidAnexos, que tira o GPS). A Ana recebe uma foto com a miniatura; baixada, ela não tem
    // o GPS (o latLong do ExifInterface vem vazio) e continua com a orientação 6.
    private fun foto() {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.arquivos", fotoComGps())
        Intents.init()
        gravandoIntents = true
        val escolhida = Intent().setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intending(hasAction(Intent.ACTION_OPEN_DOCUMENT))
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, escolhida))
        compose.onNodeWithTag("clipe").performClick()
        emulator.waitUntil("as opções do clipe") { emulator.showsTag("clipe-arquivo") }
        compose.onNodeWithTag("clipe-arquivo").performClick()
        emulator.waitUntil("a foto em cima do campo", details = { "O anexo: ${textosDe("anexo-0")}" }) {
            FOTO in textosDe("anexo-0")
        }
        Intents.release()
        gravandoIntents = false
        emulator.waitUntil("o Enviar ligado") { ligado("enviar") }
        compose.onNodeWithTag("enviar").performClick()
        var recebida: JSONObject? = null
        esperarNoChat("a foto do Bruno nas mensagens da Ana", FOTO_MS) {
            recebida = ana.mensagens(dupla).lastOrNull { it.optString("tipo") == "arquivo" }
            recebida != null
        }
        val mensagem = recebida!!
        assertEquals("o autor da foto, para a Ana", BRUNO, mensagem.getJSONObject("autor").getString("nome"))
        val arquivo = mensagem.getJSONObject("arquivo")
        assertEquals("o nome da foto", FOTO, arquivo.getString("nome"))
        assertTrue("a mensagem é uma foto (foto = true)", arquivo.getBoolean("foto"))
        assertTrue("a foto tem a miniatura (miniatura = true)", arquivo.getBoolean("miniatura"))
        val baixada = ExifInterface(ByteArrayInputStream(ana.baixar(arquivo.getString("id"))))
        assertFalse("o GPS na foto que a Ana baixou", baixada.getLatLong(FloatArray(2)))
        assertEquals(
            "a orientação (6) da foto que a Ana baixou",
            ExifInterface.ORIENTATION_ROTATE_90,
            baixada.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED),
        )
        val id = mensagem.getLong("id")
        emulator.waitUntil("a foto enviada na conversa do celular") { emulator.showsTag("foto-$id") }
    }

    // Passo 8. De volta à lista, a Ana manda mais uma, que avisa, e o celular tem a pasta do Bruno no cache. O Editar
    // passa a conta para o ramal 2009, "Diego Rocha": a aba Chat fica sem nada da Ana, a pasta do Bruno sai do cache, e
    // nenhuma notificação do chat fica.
    private fun trocarDeConta() {
        compose.onNodeWithTag("conversa-voltar").performClick()
        emulator.waitUntil("a lista") { emulator.showsTag("conversa-$dupla") }
        ana.enviar(dupla, RECEBI)
        esperarOAviso(dupla, ANA, RECEBI)
        val pastaDoBruno = File(app.cacheDir, "chat/$bruno")
        assertTrue("a pasta do Bruno no cache, antes da troca", pastaDoBruno.isDirectory)
        emulator.openMenu("menu-configuracoes")
        emulator.waitUntil("as Configurações") { emulator.showsTag("config-editar") }
        compose.onNodeWithTag("config-editar").performClick()
        emulator.waitUntil("a tela Entrar do Editar") { emulator.showsTag("entrar") }
        compose.onNodeWithTag("ramal").performScrollTo().performTextReplacement(RAMAL_DO_DIEGO)
        compose.onNodeWithTag("nome").performScrollTo().performTextReplacement(DIEGO)
        compose.onNodeWithTag("senha").performScrollTo().performTextInput(emulator.senha)
        // O teclado abriu no primeiro campo: o toque no Entrar espera ele subir.
        emulator.waitForTheKeyboard("entrar")
        compose.onNodeWithTag("entrar").performScrollTo().performClick()
        emulator.waitUntil("a tela principal") { emulator.showsTag("aba-teclado") }
        emulator.waitForText(conectado)
        assertEquals("o ramal da conta nova", RAMAL_DO_DIEGO, app.store.load()?.ramal)
        compose.onNodeWithTag("aba-chat").performClick()
        emulator.waitUntil("a aba Chat da conta nova, sem conversas", CANAL_MS) { emulator.showsText(NENHUMA_CONVERSA) }
        assertFalse("a Ana Souza na aba Chat da conta nova", emulator.showsText(ANA))
        for (conversa in listOf(dupla, grupo)) {
            assertFalse("a conversa $conversa na aba Chat da conta nova", emulator.showsTag("conversa-$conversa"))
        }
        val eu = app.chat.ui.value.eu
        assertTrue("o chat da conta nova é de outra pessoa: $eu (o Bruno é $bruno)", eu != null && eu != bruno)
        assertFalse("a pasta do Bruno no cache, depois da troca", pastaDoBruno.exists())
        emulator.waitUntil("nenhuma notificação do chat", details = ::avisosAgora) { avisosDoChat().isEmpty() }
    }

    // A foto de teste: um JPEG de 320 × 240, com o GPS da posição inventada dos testes da localização e a orientação 6
    // (girada 90°), em cacheDir/chat/teste. Ela tem mesmo os dois: sem eles, o passo 7 não provaria nada.
    private fun fotoComGps(): File {
        val foto = File(File(app.cacheDir, PASTA_DA_FOTO).apply { mkdirs() }, FOTO)
        val imagem = Bitmap.createBitmap(LARGURA_DA_FOTO, ALTURA_DA_FOTO, Bitmap.Config.ARGB_8888)
        try {
            imagem.eraseColor(Color.rgb(0x1F, 0x6F, 0xB2))
            FileOutputStream(foto).use { imagem.compress(Bitmap.CompressFormat.JPEG, QUALIDADE_DA_FOTO, it) }
        } finally {
            imagem.recycle()
        }
        ExifInterface(foto.path).apply {
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, LATITUDE)
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "S")
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE, LONGITUDE)
            setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "W")
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val gravada = ExifInterface(foto.path)
        assertTrue("o GPS na foto de teste", gravada.getLatLong(FloatArray(2)))
        assertEquals(
            "a orientação (6) da foto de teste",
            ExifInterface.ORIENTATION_ROTATE_90,
            gravada.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED),
        )
        return foto
    }

    // A aba Chat com o número 1 desenhado no canto e o nome dela para o leitor de tela.
    private fun abaComUmaNaoLida() {
        emulator.waitUntil("a aba Chat com o número 1", details = { "A aba: ${descricaoDe("aba-chat")}" }) {
            descricaoDe("aba-chat") == ABA_COM_UMA
        }
        emulator.drawnText("aba-chat", "1").assertExists()
    }

    // O app sai da frente (o Home), e o teste espera o onPause dele: a sessão do chat já sabe que o app está no fundo
    // antes de a Ana mandar, e o que chega depois conta como não lido e avisa.
    private fun paraOFundo() {
        device.pressHome()
        emulator.waitUntil("o app no fundo") { !naFrente() }
    }

    private fun naFrente(): Boolean {
        var naFrente = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            naFrente = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .any { it is MainActivity }
        }
        return naFrente
    }

    // Abre a gaveta de notificações, confere nela a notificação de título [titulo] com o [texto] (o texto, ou uma
    // linha dela, quando o Android a mostra aberta) e toca nela (no título, que o Android desenha). A notificação que
    // acabou de aparecer ainda desliza para o lugar, e um toque nesse meio pode não pegar: o toque se repete (até 3)
    // enquanto [abriu] não vale, como nos botões da notificação de ligação do CallFlowTest.
    private fun tocarNaNotificacao(titulo: String, texto: String, abriu: () -> Boolean) {
        val alvo = By.pkg(SYSTEM_UI).text(titulo)
        repeat(TOQUES) { vez ->
            device.openNotification()
            val achada = device.wait(Until.findObject(alvo), GAVETA_MS)
            if (achada == null) {
                if (vez > 0 && dentroDe(ABRIR_MS, abriu)) return fecharAGaveta()   // o toque anterior pegou, só demorou
                throw AssertionError("Sem a notificação \"$titulo\" na gaveta.\n${gavetaAgora()}")
            }
            if (vez == 0) {
                val corpo = device.wait(Until.findObject(By.pkg(SYSTEM_UI).textContains(texto)), GAVETA_MS)
                assertNotNull("o texto \"$texto\" da notificação \"$titulo\" na gaveta. ${avisosAgora()}", corpo)
            }
            device.waitForIdle()
            try {
                achada.click()
            } catch (e: StaleObjectException) {
                // A notificação saiu do lugar entre achar e tocar: o toque vai de novo.
            }
            if (dentroDe(ABRIR_MS, abriu)) return fecharAGaveta()
            toquesRepetidos++
        }
        throw AssertionError(
            "A notificação \"$titulo\" não abriu a conversa com $TOQUES toques.\n${gavetaAgora()}",
        )
    }

    // Os textos da tela e as notificações do chat de agora, para as falhas da gaveta.
    private fun gavetaAgora(): String = "Na tela: ${textosNaTela()}\n${avisosAgora()}"

    // A gaveta de notificações fechada (sem o voltar, que voltaria uma tela do app).
    private fun fecharAGaveta() {
        device.executeShellCommand("cmd statusbar collapse")
    }

    private fun dentroDe(millis: Long, condicao: () -> Boolean): Boolean {
        val fim = SystemClock.uptimeMillis() + millis
        while (SystemClock.uptimeMillis() < fim) {
            if (condicao()) return true
            Thread.sleep(POLL_MS)
        }
        return condicao()
    }

    // Espera a condição de um pedido ao chat de teste, olhando a cada meio segundo (cada olhada é um pedido).
    private fun esperarNoChat(
        what: String,
        timeoutMillis: Long = CHAT_MS,
        details: () -> String = { "" },
        condicao: () -> Boolean,
    ) {
        val fim = SystemClock.uptimeMillis() + timeoutMillis
        while (SystemClock.uptimeMillis() < fim) {
            if (condicao()) return
            Thread.sleep(OLHADA_NO_CHAT_MS)
        }
        if (condicao()) return
        val extra = details().let { if (it.isEmpty()) "" else "\n$it" }
        throw AssertionError("Sem $what em ${timeoutMillis / 1000} s.$extra")
    }

    // A notificação da [conversa] com o [titulo] e o [texto] (os extras que o app pôs nela).
    private fun esperarOAviso(conversa: Long, titulo: String, texto: String, timeoutMillis: Long = AVISO_MS) =
        emulator.waitUntil("a notificação \"$titulo\" com \"$texto\"", timeoutMillis, details = ::avisosAgora) {
            val aviso = avisoDa(conversa)
            aviso != null && extra(aviso, Notification.EXTRA_TITLE) == titulo &&
                extra(aviso, Notification.EXTRA_TEXT) == texto
        }

    // As notificações do chat que o app mostra agora (o canal das mensagens). O resumo que o Android cria sozinho ao
    // agrupar as notificações do app (sem título, no canal de uma delas) não conta.
    private fun avisosDoChat(): List<StatusBarNotification> =
        notificacoes.activeNotifications.filter {
            it.notification.channelId == CANAL_DO_CHAT && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
        }

    // A notificação da [conversa] (a etiqueta "chat-<id>"), ou null.
    private fun avisoDa(conversa: Long): Notification? =
        avisosDoChat().firstOrNull { it.tag == "$ETIQUETA_DO_CHAT$conversa" }?.notification

    private fun extra(aviso: Notification, nome: String): String? = aviso.extras.getCharSequence(nome)?.toString()

    // As notificações do chat de agora, para as falhas.
    private fun avisosAgora(): String =
        "Notificações do chat: " + avisosDoChat().joinToString(prefix = "[", postfix = "]") {
            "${it.tag}: \"${extra(it.notification, Notification.EXTRA_TITLE)}\" / " +
                "\"${extra(it.notification, Notification.EXTRA_TEXT)}\""
        }

    private fun naoLidasDa(conversa: Long): Int =
        app.chat.ui.value.conversas.firstOrNull { it.id == conversa }?.naoLidas ?: -1

    // O balão da mensagem [id] está na conversa da tela, com o [texto].
    private fun mostra(id: Long, texto: String): Boolean = texto in textosDe("mensagem-$id")

    // Os textos do elemento [tag] (os dele e os de dentro, juntos), ou nenhum sem ele (ou sem o app na frente).
    private fun textosDe(tag: String): List<String> = semanticaDe(tag) { config ->
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }.orEmpty()

    // O nome do elemento [tag] para o leitor de tela, ou null.
    private fun descricaoDe(tag: String): String? =
        semanticaDe(tag) { config -> config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() }

    // O botão [tag] está ligado (sem o Disabled da semântica).
    private fun ligado(tag: String): Boolean =
        semanticaDe(tag) { config -> SemanticsProperties.Disabled !in config } == true

    private fun <T> semanticaDe(tag: String, ler: (SemanticsConfiguration) -> T): T? =
        try {
            ler(compose.onNodeWithTag(tag).fetchSemanticsNode().config)
        } catch (e: AssertionError) {
            null   // nenhum (ou mais de um) elemento com a etiqueta
        } catch (e: IllegalStateException) {
            null   // nenhuma tela do Compose na frente
        }

    private fun nomesDe(pessoas: List<JSONObject>): List<String> = pessoas.map { it.getString("nome") }

    // A ligação ao chat (e a marca da explicação) sai do celular, também do disco (o arquivo "chat" fica sem nada): um
    // processo novo do app, sem o chat de teste, falaria com o chat de verdade.
    private fun esquecerOChat() {
        app.chatStore.clear()
        val arquivo = File(app.dataDir, "shared_prefs/chat.xml")
        emulator.waitUntil("a ligação ao chat fora do disco") { textoDe(arquivo)?.contains("name=") != true }
    }

    private fun textoDe(arquivo: File): String? =
        try {
            arquivo.readText()
        } catch (e: IOException) {
            null
        }

    // Os textos da tela agora (do app, ou de uma janela do Android por cima dele), para as falhas.
    private fun textosNaTela(): String =
        try {
            device.findObjects(By.text(QUALQUER_TEXTO)).mapNotNull { runCatching { it.text }.getOrNull() }
                .joinToString(" | ").take(TEXTOS_CHARS)
        } catch (e: RuntimeException) {
            "(sem os textos: $e)"
        }

    // Um passo do teste. A falha diz o passo e traz, antes do resto da mensagem, o chat no app (só ids e tipos), as
    // notificações do chat e os textos da tela (o run-emulator-tests.sh mostra só o começo da falha); a foto da tela
    // vai para a pasta telas.
    private fun <T> passo(nome: String, bloco: () -> T): T =
        try {
            bloco()
        } catch (e: Throwable) {
            val mensagem = e.message ?: e.toString()
            val textos = textosNaTela()
            try {
                emulator.saveScreen(FOTO_DA_FALHA)
            } catch (x: Throwable) {
                // Sem a foto, a falha segue com o resto.
            }
            val resto = mensagem.substringAfter('\n', "").let { if (it.isEmpty()) "" else "\n$it" }
            throw AssertionError(
                "Passo $nome: ${mensagem.substringBefore('\n')}\nChat no app: ${app.chat.ui.value}\n" +
                    "${avisosAgora()}\nNa tela: $textos$resto",
                e,
            )
        }

    // Roda cada parte da limpeza, mesmo que uma anterior falhe; a primeira falha sobe no fim.
    private fun limpar(vararg partes: () -> Unit) {
        var falha: Throwable? = null
        for (parte in partes) {
            try {
                parte()
            } catch (e: Throwable) {
                if (falha == null) falha = e
            }
        }
        falha?.let { throw it }
    }

    private companion object {
        // Os dados inventados: a empresa, as pessoas, os ramais e o grupo.
        const val EMPRESA = "ACME Comércio Ltda"
        const val ANA = "Ana Souza"
        const val BRUNO = "Bruno Lima"
        const val DIEGO = "Diego Rocha"
        const val RAMAL_DO_BRUNO = "2001"
        const val RAMAL_DA_ANA = "2003"
        const val RAMAL_DO_DIEGO = "2009"
        const val GRUPO = "Entregas zona sul"

        // As mensagens da Ana e a do Bruno.
        const val BOM_DIA = "Bom dia. Você viu o pedido da ACME?"
        const val CONTRATO = "Te mando o contrato em 5 minutos."
        const val RECEBEU = "Recebeu?"
        const val ROTA = "Saiu a rota de hoje."
        const val MAIS_UMA = "Mais uma coisa."
        const val NA_QUEDA = "Mensagem na queda"
        const val RECEBI = "Recebi a foto."

        // A foto de teste: o nome, a pasta (no cache do app, dentro da pasta do chat que o FileProvider entrega), o
        // tamanho e o GPS da posição inventada dos testes da localização (-23,5505, -46,6333).
        const val FOTO = "contrato.jpg"
        const val PASTA_DA_FOTO = "chat/teste"
        const val LARGURA_DA_FOTO = 320
        const val ALTURA_DA_FOTO = 240
        const val QUALIDADE_DA_FOTO = 90
        const val LATITUDE = "23/1,33/1,180/100"
        const val LONGITUDE = "46/1,37/1,5988/100"

        // Os textos das telas e das notificações, letra por letra.
        const val LIGUE_ESTE_CELULAR = "Ligue este celular ao chat da empresa para conversar com os colegas."
        const val LIGAR_AO_CHAT = "Ligar ao chat"
        const val LIGADO = "Ligado ao chat da $EMPRESA."
        const val NENHUMA_CONVERSA = "Nenhuma conversa ainda"
        const val UMA_NAO_LIDA = "1 mensagem não lida"
        const val ABA_COM_UMA = "Chat, 1 mensagem não lida"

        // As notificações do chat (chat/ChatAvisos.kt): o canal e a etiqueta de cada conversa ("chat-<id>"); e o
        // Android, que as desenha.
        const val CANAL_DO_CHAT = "chat-mensagens"
        const val ETIQUETA_DO_CHAT = "chat-"
        const val SYSTEM_UI = "com.android.systemui"

        // As esperas: o canal segurado no passo 1, a queda do passo 6 (a do plano), a volta do canal e da lista, o
        // chat de teste, a foto (o preparo, o upload e a miniatura), uma notificação, a conversa depois do toque e a
        // gaveta; e as olhadas.
        const val SEGURA_O_CANAL_MS = 15_000L
        const val QUEDA_MS = 5_000L
        const val CANAL_MS = 30_000L
        const val CHAT_MS = 20_000L
        const val FOTO_MS = 30_000L
        const val AVISO_MS = 20_000L
        const val ABRIR_MS = 10_000L
        const val GAVETA_MS = 10_000L
        const val POLL_MS = 100L
        const val OLHADA_NO_CHAT_MS = 500L
        const val TOQUES = 3

        // A foto e os textos de uma falha.
        const val FOTO_DA_FALHA = "chat-falha.png"
        const val TEXTOS_CHARS = 1_000
        val QUALQUER_TEXTO: Pattern = Pattern.compile(".+", Pattern.DOTALL)
    }
}
