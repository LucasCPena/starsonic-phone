package br.com.starsonic.phone

import android.Manifest
import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.provider.ContactsContract
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.UiDevice
import br.com.starsonic.phone.call.CallPhase
import br.com.starsonic.phone.chat.ResultadoDaLigacao
import br.com.starsonic.phone.data.Account
import br.com.starsonic.phone.data.CallKind
import br.com.starsonic.phone.engine.Transport
import br.com.starsonic.phone.main.MainActivity
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A lista de contatos da empresa de ponta a ponta no emulador (a spec da agenda no celular), com o servidor do chat de
 * verdade no modo de teste, no computador do CI (tests/smoke/chat_de_teste.py, com a empresa ACME Comércio Ltda e a
 * planilha de teste que ele colou na página da empresa: Helena Costa 2005, Igor Mendes 2006 e Carla Dias; o emulador o
 * vê em 10.0.2.2:8091), o motor de verdade e o registrador falso (ver [Emulator]). Os argumentos do am instrument
 * são os do [ChatFlowTest]: chat, codigo e os do registrador, mais planilha (a planilha de teste no ar, em
 * 10.0.2.2:8092, para o passo 7). A permissão dos contatos é dada (GrantPermissionRule).
 *
 * O celular entra com o ramal 2001, "Bruno Lima", e:
 * 1. liga ao chat pelo código da empresa ([br.com.starsonic.phone.chat.ChatLinker.ligar]); a MainActivity abre, e o
 *    ramal conecta;
 * 2. recebe a lista da empresa, com os 3 contatos;
 * 3. mostra, na aba Contatos, as três pílulas e, na Empresa, uma linha com a etiqueta para cada contato (a lista rola
 *    até cada uma: a tela do emulador é baixa);
 * 4. liga para a Helena Costa pelo toque na linha dela (o registrador atende o 2005), com o nome na tela de chamada, e
 *    o Recentes guarda o 2005 e mostra o nome dela;
 * 5. no "+" (Contato novo), pede a tela de contato novo do app de contatos (o Espresso-Intents responde ao pedido, sem
 *    abrir o app de contatos);
 * 6. mostra, em Configurações → Chat da empresa, a linha da lista;
 * 7. com o argumento planilha, troca a planilha no meio do teste (o POST /trocar do chat de teste, que serve o contato
 *    novo Diego Rocha e pede o "Atualizar agora" ao chat) e vê a lista nova chegar, sem sair do app.
 *
 * O passo que falha diz qual é e traz, antes do resto, a lista no app (só a versão e a quantidade) e os textos da
 * tela; a foto da tela vai para a pasta telas (agenda-falha.png), que o android.yml publica. No fim, também depois de
 * uma falha, a ligação ao chat sai do celular, e com ela a lista (um processo novo do app, sem o chat de teste, falaria
 * com o chat de verdade).
 */
@RunWith(AndroidJUnit4::class)
class AgendaFlowTest {
    @get:Rule
    val contactsPermission: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.READ_CONTACTS)

    @get:Rule
    val compose = createEmptyComposeRule()

    private val emulator = Emulator(compose)
    private val app = emulator.app
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val argumentos = InstrumentationRegistry.getArguments()
    private val chat: String = argumentos.getString("chat") ?: "http://10.0.2.2:8091"
    private val codigo: String = argumentos.getString("codigo").orEmpty().trim()
    private val planilha: String = argumentos.getString("planilha").orEmpty().trim()
    private val conectado by lazy { "Conectado · ${emulator.registrar}" }
    private var scenario: ActivityScenario<MainActivity>? = null
    private var gravandoIntents = false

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
        app.recents.clear()
        app.store.save(Account(emulator.registrar, Transport.TCP, RAMAL_DO_BRUNO, emulator.senha, BRUNO))
    }

    @After
    fun fechar() {
        emulator.cleanUp(
            { if (gravandoIntents) Intents.release() },
            {
                if (app.calls.state.value != null) {
                    emulator.control("HANGUP $RAMAL_DO_BRUNO")
                    app.calls.hangup()
                }
            },
            { scenario?.close() },
            { emulator.waitUntil("as telas do app fecharem") { emulator.finishMainActivities() == 0 } },
            emulator::forgetTheChat,
        )
    }

    @Test
    fun aListaDaEmpresaDePontaAPonta() {
        passo("1 (a ligação ao chat e o ramal conectado)") { ligar() }
        passo("2 (a lista com 3 contatos chega ao celular)") { receberALista() }
        passo("3 (a aba Contatos: as pílulas e as linhas da Empresa)") { abaContatos() }
        passo("4 (a ligação para a Helena Costa e o Recentes)") { ligarParaAHelena() }
        passo("5 (o \"+\" pede a tela de contato novo)") { contatoNovo() }
        passo("6 (a linha da lista em Configurações)") { linhaNasConfiguracoes() }
        passo("7 (a planilha trocada: o contato novo chega pelo aviso)") { listaTrocada() }
    }

    // Passo 1: o código da empresa de teste liga o celular ao chat (fora da thread principal, como o app o faz), e a
    // MainActivity abre com o ramal conectado.
    private fun ligar() {
        assertTrue("falta o argumento codigo (o código da empresa de teste, do android.yml)", codigo.isNotEmpty())
        val resultado = AtomicReference<ResultadoDaLigacao>()
        val ligando = thread(name = "agenda-ligar") { resultado.set(app.chatLinker.ligar(codigo, null)) }
        ligando.join(LIGAR_MS)
        assertEquals("o resultado da ligação ao chat", ResultadoDaLigacao.Ligado(EMPRESA), resultado.get())
        scenario = ActivityScenario.launch(MainActivity::class.java)
        emulator.waitForText(conectado)
    }

    // Passo 2: a lista do chat de teste (a planilha que ele leu) chega ao celular: a conferência de logo depois de
    // ligar ao chat, que a tela de ligar faz, é pedida aqui.
    private fun receberALista() {
        app.agendaDaEmpresa.conferirAgora()
        emulator.waitUntil(
            "a lista da empresa com 3 contatos",
            LISTA_MS,
            details = { "A lista: ${app.agendaDaEmpresa.lista.value}" },
        ) { app.agendaDaEmpresa.lista.value?.contatos?.size == 3 }
    }

    // Passo 3: a aba Contatos tem as pílulas Todos, Meus e Empresa; na Empresa, uma linha por contato da lista, cada
    // uma com a etiqueta "Empresa". A tela do emulador não mostra as três linhas de uma vez: cada uma é achada rolando
    // a lista até ela ([rolarAte]).
    private fun abaContatos() {
        compose.onNodeWithTag("aba-contatos").performClick()
        emulator.waitUntil("as pílulas dos contatos") { emulator.showsTag("filtro-contatos-empresa") }
        for (pilula in listOf("filtro-contatos-todos", "filtro-contatos-meus", "filtro-contatos-empresa")) {
            assertTrue("a pílula $pilula", emulator.showsTag(pilula))
        }
        compose.onNodeWithTag("filtro-contatos-empresa").performClick()
        for (nome in listOf(HELENA, IGOR, CARLA)) {
            emulator.waitUntil("a linha da empresa com $nome e a etiqueta", details = emulator::visibleTexts) {
                rolarAte(nome) && linhaComEtiqueta(nome)
            }
        }
    }

    // Passo 4: o toque na linha da Helena Costa (com a lista rolada até ela) liga para o 2005, que o registrador
    // atende; a tela de chamada mostra o nome dela. Depois do Desligar, o Recentes guarda o 2005 (e nenhum nome, o da
    // central) e mostra "Helena Costa".
    private fun ligarParaAHelena() {
        val antes = emulator.callLog().size
        emulator.waitUntil("a linha da Helena Costa à vista", details = emulator::visibleTexts) { rolarAte(HELENA) }
        compose.onNodeWithTag("empresa-$HELENA").performClick()
        esperarNoRegistro(antes, "inv-in $RAMAL_DA_HELENA 200")
        emulator.waitUntil("a ligação atendida") { app.calls.state.value?.phase == CallPhase.ACTIVE }
        emulator.waitUntil("a tela de chamada com o nome da Helena Costa", details = emulator::visibleTexts) {
            mostraComTexto("chamada", HELENA)
        }
        compose.onNodeWithTag("desligar").performClick()
        emulator.waitUntil("a ligação acabar") { app.calls.state.value == null }
        emulator.waitUntil("a feita no Recentes") { app.recents.list().firstOrNull()?.kind == CallKind.FEITA }
        assertEquals("" to RAMAL_DA_HELENA, app.recents.list().first().let { it.name to it.number })
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        emulator.waitUntil("a aba Recentes") { emulator.showsTag("aba-recentes") }
        compose.onNodeWithTag("aba-recentes").performClick()
        emulator.waitUntil("o nome da Helena Costa no Recentes", details = emulator::visibleTexts) {
            mostraComTexto("recente", HELENA)
        }
    }

    // Passo 5: o toque no "+" manda o ACTION_INSERT do app de contatos, com o tipo dos contatos. O Espresso-Intents
    // responde ao pedido (cancelado), e o app de contatos do emulador não abre.
    private fun contatoNovo() {
        compose.onNodeWithTag("aba-contatos").performClick()
        emulator.waitUntil("o \"+\" dos contatos") { emulator.showsTag("contatos-novo") }
        Intents.init()
        gravandoIntents = true
        intending(hasAction(Intent.ACTION_INSERT))
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null))
        compose.onNodeWithTag("contatos-novo").performClick()
        emulator.waitUntil("o pedido de contato novo") {
            Intents.getIntents().any { it.action == Intent.ACTION_INSERT }
        }
        val pedido = Intents.getIntents().first { it.action == Intent.ACTION_INSERT }
        assertEquals("o tipo do pedido de contato novo", ContactsContract.Contacts.CONTENT_TYPE, pedido.type)
        Intents.release()
        gravandoIntents = false
    }

    // Passo 6: Configurações → Chat da empresa mostra "Lista da empresa: 3 contatos · atualizada às HH:MM" (a lista foi
    // lida agora há pouco; "em DD/MM às HH:MM" se a meia-noite passou no meio).
    private fun linhaNasConfiguracoes() {
        emulator.openMenu("menu-configuracoes")
        emulator.waitUntil("as Configurações") { emulator.showsTag("config-chat") }
        compose.onNodeWithTag("config-chat").performScrollTo().performClick()
        emulator.waitUntil("a linha da lista no Chat da empresa", details = emulator::visibleTexts) {
            emulator.showsTag("chat-lista")
        }
        val linha = emulator.textOf(compose.onNodeWithTag("chat-lista"))
        assertTrue("a linha da lista: \"$linha\"", LINHA_DA_LISTA.matches(linha))
    }

    // Passo 7: sem sair do app, a planilha de teste é trocada (POST <planilha>/trocar, fora da thread principal: o
    // chat de teste serve a planilha com o Diego Rocha e pede o "Atualizar agora" ao chat), e a linha "Diego Rocha"
    // aparece na lista da empresa em até 30 s (rolando a lista até ela, como no passo 3); depois, Configurações → Chat
    // da empresa diz "Lista da empresa: 4 contatos". Nenhuma conferência de 15 minutos ou de hora em hora cabe nesses
    // 30 s: quem traz a lista nova é o aviso do chat.
    private fun listaTrocada() {
        assertTrue("falta o argumento planilha (a planilha de teste, do android.yml)", planilha.isNotEmpty())
        val status = AtomicReference<Int>()
        val trocando = thread(name = "agenda-trocar") {
            val conexao = URL("$planilha/trocar").openConnection() as HttpURLConnection
            try {
                conexao.requestMethod = "POST"
                conexao.connectTimeout = TROCAR_MS.toInt()
                conexao.readTimeout = TROCAR_MS.toInt()
                status.set(conexao.responseCode)
            } catch (e: java.io.IOException) {
                status.set(-1)   // sem resposta; o assert abaixo diz
            } finally {
                conexao.disconnect()
            }
        }
        trocando.join(TROCAR_MS)
        assertEquals("a resposta do /trocar da planilha de teste", 204, status.get())
        // O passo 6 deixou o app no Chat da empresa: o voltar do Android volta às Configurações e à tela principal.
        device.pressBack()
        emulator.waitUntil("as Configurações") { emulator.showsTag("config-chat") }
        device.pressBack()
        emulator.waitUntil("a tela principal") { emulator.showsTag("aba-contatos") }
        compose.onNodeWithTag("aba-contatos").performClick()
        emulator.waitUntil("a pílula da Empresa") { emulator.showsTag("filtro-contatos-empresa") }
        compose.onNodeWithTag("filtro-contatos-empresa").performClick()
        emulator.waitUntil(
            "a linha da empresa com $DIEGO (só o aviso do chat a traz: nenhuma conferência de 15 minutos cabe aqui)",
            AVISO_MS,
            details = { "A lista: ${app.agendaDaEmpresa.lista.value}\n${emulator.visibleTexts()}" },
        ) { rolarAte(DIEGO) && linhaComEtiqueta(DIEGO) }
        emulator.openMenu("menu-configuracoes")
        emulator.waitUntil("as Configurações") { emulator.showsTag("config-chat") }
        compose.onNodeWithTag("config-chat").performScrollTo().performClick()
        emulator.waitUntil("a linha da lista no Chat da empresa", details = emulator::visibleTexts) {
            emulator.showsTag("chat-lista")
        }
        val linha = emulator.textOf(compose.onNodeWithTag("chat-lista"))
        assertTrue("a linha da lista: \"$linha\"", LINHA_DA_LISTA_NOVA.matches(linha))
    }

    // Rola a lista da aba Contatos até a linha da empresa do [nome], que fica à vista. A lista é preguiçosa: uma linha
    // abaixo da tela nem existe antes disso. False enquanto a lista não está na tela ou ainda não tem a linha.
    private fun rolarAte(nome: String): Boolean =
        try {
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("empresa-$nome"))
            true
        } catch (e: AssertionError) {
            false   // a lista ainda não está na tela, ou ainda não tem a linha
        } catch (e: IllegalStateException) {
            false   // sem nenhuma tela do Compose na frente
        }

    // Há uma linha da empresa do [nome] (tag empresa-<nome>) com a etiqueta "Empresa" dentro dela.
    private fun linhaComEtiqueta(nome: String): Boolean =
        try {
            compose.onAllNodes(
                hasTestTag("empresa-$nome") and
                    hasAnyDescendant(hasTestTag("etiqueta-empresa") and hasText("Empresa")),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isNotEmpty()
        } catch (e: IllegalStateException) {
            false   // sem nenhuma tela do Compose na frente
        }

    // Uma tela do app na frente tem o elemento [tag] com o [texto] (nele ou dentro dele), como no ContactsFlowTest.
    private fun mostraComTexto(tag: String, texto: String): Boolean =
        try {
            compose.onAllNodes(
                hasTestTag(tag) and (hasText(texto) or hasAnyDescendant(hasText(texto))),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isNotEmpty()
        } catch (e: IllegalStateException) {
            false   // sem nenhuma tela do Compose na frente
        }

    private fun esperarNoRegistro(antes: Int, linha: String) =
        emulator.waitUntil("\"$linha\" no LOG do registrador", details = { "LOG: ${emulator.callLog().drop(antes)}" }) {
            linha in emulator.callLog().drop(antes)
        }

    // Um passo do teste. A falha diz o passo e traz, antes do resto da mensagem, a lista no app (só a versão e a
    // quantidade) e os textos da tela (o run-emulator-tests.sh mostra só o começo da falha); a foto da tela vai para a
    // pasta telas.
    private fun <T> passo(nome: String, bloco: () -> T): T =
        try {
            bloco()
        } catch (e: Throwable) {
            val mensagem = e.message ?: e.toString()
            val textos = emulator.visibleTexts()
            try {
                emulator.saveScreen(FOTO_DA_FALHA)
            } catch (x: Throwable) {
                // Sem a foto, a falha segue com o resto.
            }
            val resto = mensagem.substringAfter('\n', "").let { if (it.isEmpty()) "" else "\n$it" }
            throw AssertionError(
                "Passo $nome: ${mensagem.substringBefore('\n')}\nLista no app: ${app.agendaDaEmpresa.lista.value}\n" +
                    "Na tela: $textos$resto",
                e,
            )
        }

    private companion object {
        // Os dados inventados: a empresa, o Bruno, os ramais e os contatos da planilha de teste.
        const val EMPRESA = "ACME Comércio Ltda"
        const val BRUNO = "Bruno Lima"
        const val RAMAL_DO_BRUNO = "2001"
        const val HELENA = "Helena Costa"
        const val RAMAL_DA_HELENA = "2005"
        const val IGOR = "Igor Mendes"
        const val CARLA = "Carla Dias"
        const val DIEGO = "Diego Rocha"

        // A linha das Configurações, com a hora da leitura; o dia só aparece se a meia-noite passou depois dela.
        val LINHA_DA_LISTA = Regex("Lista da empresa: 3 contatos · atualizada (em \\d{2}/\\d{2} )?às \\d{2}:\\d{2}")
        val LINHA_DA_LISTA_NOVA =
            Regex("Lista da empresa: 4 contatos · atualizada (em \\d{2}/\\d{2} )?às \\d{2}:\\d{2}")

        // As esperas: a ligação ao chat, a lista chegar, o /trocar responder e o aviso trazer a lista nova.
        const val LIGAR_MS = 30_000L
        const val LISTA_MS = 30_000L
        const val TROCAR_MS = 30_000L
        const val AVISO_MS = 30_000L

        // A foto da tela de uma falha.
        const val FOTO_DA_FALHA = "agenda-falha.png"
    }
}
