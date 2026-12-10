package br.com.starsonic.phone.main

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import br.com.starsonic.phone.App
import br.com.starsonic.phone.BuildConfig
import br.com.starsonic.phone.about.AboutScreen
import br.com.starsonic.phone.about.SEND_DIAGNOSTICS
import br.com.starsonic.phone.agenda.ListaGuardada
import br.com.starsonic.phone.call.CallActivity
import br.com.starsonic.phone.call.CallPhase
import br.com.starsonic.phone.call.rememberKeyTones
import br.com.starsonic.phone.chat.telas.ChatPorCima
import br.com.starsonic.phone.chat.telas.ChatTab
import br.com.starsonic.phone.chat.telas.ChatTela
import br.com.starsonic.phone.chat.telas.chatTelaDe
import br.com.starsonic.phone.chat.telas.paraTexto
import br.com.starsonic.phone.contacts.CompanyRow
import br.com.starsonic.phone.contacts.ContactsScreen
import br.com.starsonic.phone.contacts.rememberCompanyRows
import br.com.starsonic.phone.data.Account
import br.com.starsonic.phone.data.CallSettings
import br.com.starsonic.phone.engine.Transport
import br.com.starsonic.phone.location.ExplainScreen
import br.com.starsonic.phone.location.LocationUi
import br.com.starsonic.phone.location.explicaAntes
import br.com.starsonic.phone.location.localizacaoLiberada
import br.com.starsonic.phone.location.mandaAPosicao
import br.com.starsonic.phone.location.textoDoExpediente
import br.com.starsonic.phone.location.vistaDepoisDaLeitura
import br.com.starsonic.phone.location.vistaSeJaEntrou
import br.com.starsonic.phone.login.LoginScreen
import br.com.starsonic.phone.login.LoginViewModel
import br.com.starsonic.phone.permissions.Grants
import br.com.starsonic.phone.permissions.Guide
import br.com.starsonic.phone.permissions.PermissionsScreen
import br.com.starsonic.phone.permissions.WarningBanner
import br.com.starsonic.phone.permissions.deviceGuide
import br.com.starsonic.phone.service.Refusal
import br.com.starsonic.phone.service.SipService
import br.com.starsonic.phone.settings.CompanyChatScreen
import br.com.starsonic.phone.settings.SettingsScreen
import br.com.starsonic.phone.ui.AccountCard
import br.com.starsonic.phone.ui.BottomNav
import br.com.starsonic.phone.ui.BrandHeader
import br.com.starsonic.phone.ui.HeaderChip
import br.com.starsonic.phone.ui.PlusJakartaSans
import br.com.starsonic.phone.ui.ScrollAwayHeader
import br.com.starsonic.phone.ui.Starsonic
import br.com.starsonic.phone.ui.StarsonicIcons
import br.com.starsonic.phone.ui.StarsonicTheme
import br.com.starsonic.phone.ui.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * As telas do app (spec 4.1 e 7.1):
 * - Sem conta gravada, a tela Entrar. Depois de um Entrar que começou sem conta (o primeiro, ou o de depois de
 *   Sair), a tela Permissões, se falta alguma coisa; dela, a tela principal.
 * - Com conta, a tela principal no visual do Windows (spec 3): o cabeçalho da marca com o menu, o cartão da conta (a
 *   bolinha, o ramal e a linha do status) e as pílulas Não perturbe e Atender automático (spec 4 e 5); a faixa de
 *   avisos; as abas Teclado (com o Rediscar, spec 6), Recentes, Contatos (a agenda do celular, spec da 0.2, 7.5, com
 *   a lista da empresa, cujas linhas são preparadas uma vez por lista, por fora das telas e das abas; o "+" abre a tela
 *   de contato novo do app de contatos do Android e, num celular sem um, mostra o aviso por 2 s) e Chat (a spec do chat
 *   no celular, 3.1), com a volta para a ligação em andamento; e a navegação de baixo, com o número de não lidas do
 *   chat. A notificação de ligação perdida abre o Recentes ([ACTION_RECENTS]). O menu do cabeçalho tem Configurações e
 *   Sobre (spec 3.3). Com a letra grande numa tela pequena, o cabeçalho e as faixas sobem junto com a aba quando tomam
 *   a tela ([ScrollAwayHeader], F3).
 * - O chat: as telas dele (a conversa, a nova conversa, o novo grupo, o pôr pessoas, os membros e a foto grande) ficam
 *   por cima da tela principal, sem o cabeçalho e sem a navegação de baixo ([chatTela], com o voltar do Android dentro
 *   delas, [ChatPorCima]). A conversa escolhe os anexos nos apps do Android (a galeria, a câmera e os arquivos, pelos
 *   seletores registrados nesta activity) e guarda a foto da câmera na pasta do chat. Com conta, o toque numa
 *   notificação leva à tela principal: o de uma conversa
 *   ([ACTION_CONVERSA]) à aba Chat com a conversa, e o de uma ligação perdida aos Recentes, sem a tela do chat; a
 *   conversa que ficava aberta atrás fecha antes de o app voltar para a frente ([chatAfterTap]). O "Ligar ao chat" da
 *   aba abre a ligação ao chat (Configurações → Chat da empresa), que volta para a aba. A sessão do chat sabe quando o
 *   app está na frente (onResume e onPause, para ler a conversa aberta) e confere a conta e a ligação gravadas (o agora
 *   dela) a cada volta ao app, no fim do Entrar e do Editar e depois de ligar ao chat.
 * - Configurações (spec 8): a Conta, com o Editar conta e o Sair da conta; as Ligações (o bipe no fim da ligação, o
 *   Atender automático e o tempo dele); e o Celular, com Permissões e bateria, que abre a tela Permissões (que daqui
 *   não segue sozinha, e o voltar volta às Configurações).
 * - Editar conta: a tela Entrar com servidor, protocolo e ramal preenchidos e a senha vazia (nunca a tela
 *   Permissões depois). Registrou: a conta nova é gravada e o serviço começa de novo, porque ele só troca a conta que
 *   segura quando começa (fica com a nova, que já está no motor, sem outro REGISTER). Falhou: a conta anterior volta.
 *   O voltar do Android volta para onde ele abriu (as Configurações, ou a tela principal).
 * - Sair da conta, depois da confirmação: a ligação de agora acaba, o serviço para (a conta sai do motor), a conta e
 *   a senha saem do celular e a tela Entrar volta, vazia. Os Recentes e as configurações de ligação ficam.
 * - Sobre, com os links, a licença e o "Enviar diagnóstico".
 * - O servidor recusou a senha da conta gravada (401, 403 ou 407 fora de uma tentativa da tela Entrar;
 *   [br.com.starsonic.phone.service.Connection.refusal]): com o app na frente, o Editar abre com "Ramal ou senha
 *   incorretos." (com uma ligação em andamento, depois que ela acaba; com o Editar já aberto, o aviso aparece nele);
 *   com o app em segundo plano, a notificação fixa já mostra o aviso, e a próxima abertura vai para o Editar. Uma vez
 *   por recusa: quem sai do Editar não volta para ele até uma recusa nova.
 * - A explicação da localização (a "divulgação em destaque" da Google Play): uma vez por pessoa (a marca de vista sai
 *   quando o celular entra no chat como outro ramal), na tela principal e fora de uma ligação, quando a empresa ligou a
 *   localização e o celular manda a posição ([sends]). Enquanto ela não foi vista, o Permissões e bateria das
 *   Configurações também passa antes por ela ([explicaAntes]): ela vem sempre antes do pedido do Android. O Continuar
 *   grava a marca de vista (nas preferências da ligação ao chat) e abre as Permissões, que levam para onde a explicação
 *   abriu; o voltar deixa a marca sem gravar, e ela volta na próxima abertura do app ou depois do Sair e do Editar. Os
 *   avisos da localização e a seção das Permissões leem as permissões do Android a cada volta ao app.
 * - A atualização (spec 7.6): cada abertura (onStart) confere o canal, se a última verificação foi há 15 minutos ou
 *   mais ([br.com.starsonic.phone.distribuicao.Atualizacoes]), e o aviso aparece sobre a tela principal (Aviso); a
 *   confirmação do instalador do Android abre daqui, com o app na frente e sem uma ligação (com uma, quando ela
 *   acaba). Só a versão do link se atualiza: na da loja, quem atualiza é a Google Play, e a Atualizacoes dela não faz
 *   nada disso.
 *
 * A conta gravada é lida fora da thread principal (Keystore e disco), com a tela de abertura na frente. Com a
 * conta, a activity inicia o [SipService] ao abrir e a cada volta ao app (com a conta já no motor, ele não
 * registra de novo, a não ser que a última renovação tenha falhado numa falha que o motor só repetiria mais tarde:
 * aí ela vai na hora); o fim do Entrar e o do Editar também o iniciam. O modelo da tela Entrar de agora fica em
 * [LoginSessions] (sobrevive às recriações) e sai com a tela.
 */
class MainActivity : ComponentActivity() {
    private val app: App
        get() = application as App

    /** As telas (o toque numa notificação, [chatAfterTap], também as vê). */
    internal enum class Screen { ENTRAR, PERMISSIONS, MAIN, EDIT, ABOUT, SETTINGS, CHAT, EXPLAIN }

    // A tela de agora (null enquanto o app lê a conta gravada: a tela de abertura fica na frente). Só na thread
    // principal; sobrevive às recriações.
    private var screen by mutableStateOf<Screen?>(null)

    // O protocolo da tela Entrar de uma conta nova (o padrão do perfil: lê o disco e o núcleo), lido fora da thread
    // principal; null até lá.
    private var newAccountTransport by mutableStateOf<Transport?>(null)

    // O aviso com que o Editar abre (a senha recusada pelo servidor); "" no Editar das Configurações.
    private var editMessage = ""

    // Para onde o voltar do Android leva do Editar: a tela de onde ele abriu (as Configurações ou a principal).
    private var editReturn = Screen.MAIN

    // Para onde a tela Permissões leva (o voltar, o Voltar e o Continuar): a principal, depois do Entrar; as
    // Configurações, de onde ela abriu.
    private var permissionsReturn = Screen.MAIN

    // Para onde a explicação da localização leva (o voltar dela, e as Permissões do Continuar): a principal, quando ela
    // abriu sozinha; as Configurações, quando abriu pelo Permissões e bateria. Ela não volta numa recriação.
    private var explainReturn = Screen.MAIN

    // Para onde o voltar da ligação ao chat (Screen.CHAT) leva: as Configurações, de onde ela abre; a principal (com a
    // aba Chat), quando abriu pelo "Ligar ao chat" da aba.
    private var chatReturn = Screen.SETTINGS

    // A tela do chat por cima da tela principal (null: nenhuma, a principal com as abas). Só na thread principal;
    // sobrevive às recriações (o texto dela, paraTexto).
    private var chatTela by mutableStateOf<ChatTela?>(null)

    // O toque numa notificação que chegou com a conta ainda sendo lida (a tela de abertura na frente: o app recriado
    // depois de o Android parar o processo): ele vale quando a tela se decide ([applyTap]). Só na thread principal.
    private var pendingTap: Intent? = null

    // Há conta gravada (a de quando o app abriu, ou a do Entrar). Só na thread principal.
    private var signedIn = false

    // A explicação da localização já saiu da tela nesta abertura do app (o Continuar, ou o voltar, que deixa a marca de
    // vista sem gravar e a traz de volta na próxima abertura). Só na thread principal.
    private var explanationDismissed = false

    // A marca de vista da explicação, lida do disco fora da thread principal (e gravada no Continuar). Enquanto não foi
    // lida, conta como não vista: a localização nas Permissões e na faixa não aparece na dúvida
    // ([localizacaoLiberada]).
    private var explanationSeen by mutableStateOf(false)

    // Sobe a cada Sair, Entrar e Editar: a marca é lida de novo, porque outro ramal que entra a apaga (E35).
    private var accountChanges by mutableIntStateOf(0)

    // Cada volta ao app (ON_RESUME): a faixa de avisos e a tela Permissões conferem de novo as permissões.
    private var resumes by mutableIntStateOf(0)

    // A aba da tela principal (a notificação de perdida pede o Recentes).
    private var tab by mutableIntStateOf(TAB_KEYPAD)

    // O aviso do "+" da aba Contatos num celular sem um app de contatos ("" sem ele) e a espera que o tira. Só na
    // thread principal.
    private var contactsMessage by mutableStateOf("")
    private var contactsMessageEnd: Job? = null

    private lateinit var logins: LoginSessions

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { screen == null }
        // A faixa é azul nos dois modos: ícones claros na barra de status, que fica por cima dela.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        logins = ViewModelProvider(this)[LoginSessions::class.java]
        // A aba e a tela sobrevivem a uma recriação (girar não acontece: retrato; mas o tema e o idioma, sim). Sem uma,
        // a notificação que abriu o app escolhe a aba e a conversa do chat, como um toque com a principal aberta.
        if (savedInstanceState != null) {
            tab = savedInstanceState.getInt(STATE_TAB, TAB_KEYPAD)
            chatTela = chatTelaDe(savedInstanceState.getString(STATE_CHAT_SCREEN))
        } else {
            val opened = tapOn(Screen.MAIN, intent)
            tab = opened.tab
            chatTela = opened.chatScreen
        }
        val restored = savedInstanceState?.getString(STATE_SCREEN)?.let { name -> Screen.entries.firstOrNull { it.name == name } }
        editMessage = savedInstanceState?.getString(STATE_EDIT_MESSAGE).orEmpty()
        editReturn = if (savedInstanceState?.getString(STATE_EDIT_RETURN) == Screen.SETTINGS.name) Screen.SETTINGS else Screen.MAIN
        permissionsReturn =
            if (savedInstanceState?.getString(STATE_PERMISSIONS_RETURN) == Screen.SETTINGS.name) Screen.SETTINGS else Screen.MAIN
        chatReturn =
            if (savedInstanceState?.getString(STATE_CHAT_RETURN) == Screen.MAIN.name) Screen.MAIN else Screen.SETTINGS
        lifecycleScope.launch {
            val (account, transport) = withContext(Dispatchers.IO) {
                app.contactDialProfile()   // o perfil da regra dos números dos contatos, lido aqui, e não num toque
                val account = app.store.load()
                account to (if (account == null) app.defaultTransport else account.transport)
            }
            if (account != null) {
                signedIn = true
                SipService.start(this@MainActivity)
                screen = when (restored) {
                    Screen.PERMISSIONS, Screen.EDIT, Screen.ABOUT, Screen.SETTINGS, Screen.CHAT -> restored
                    Screen.ENTRAR -> {
                        // A recriação chegou entre a gravação da conta e o fim da tela Entrar: o fim vale aqui.
                        app.calls.onLogin()
                        endLogin()
                        Screen.MAIN
                    }
                    else -> Screen.MAIN
                }
                pendingTap?.let(::applyTap)   // o toque da notificação que esperava a conta
            } else {
                // O motor sobe enquanto a pessoa preenche a tela Entrar (uma vez por processo).
                launch(Dispatchers.IO) { app.connection.ensureStarted() }
                newAccountTransport = transport
                if (restored != Screen.ENTRAR) endLogin()   // um Editar de uma conta que já não existe
                screen = Screen.ENTRAR        // e o toque que esperava a conta não muda nada
            }
            pendingTap = null
        }
        // A senha recusada pelo servidor, só com o app na frente: na volta ao app, a recusa que chegou enquanto ele
        // estava em segundo plano; com uma ligação, quando ela acaba.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(app.connection.refusal, snapshotFlow { screen }, app.calls.state) { refusal, shown, call ->
                    Triple(refusal, shown, call != null)
                }.collect { (refusal, shown, inCall) ->
                    if (refusal != null && shown != null) onRefusal(refusal, shown, inCall)
                }
            }
        }
        // A confirmação do instalador do Android (a atualização baixada e conferida), aberta com o app na frente e sem uma
        // ligação: por cima dela, o "Atualizar" do Android a derrubaria (spec 7.6.3); quando ela acaba, a confirmação vem.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.atualizacoes.confirmacoes(app.calls.state.map { it != null }).collect { confirm ->
                    if (confirm != null) openInstaller(confirm)
                }
            }
        }
        setContent {
            StarsonicTheme {
                Surface(Modifier.fillMaxSize()) {
                    val sendsNow = sends(app.location.ui.collectAsState().value)
                    LaunchedEffect(resumes, sendsNow, accountChanges) {
                        if (sendsNow) {
                            val lida = withContext(Dispatchers.IO) { explicacaoVistaPelaConta() }
                            explanationSeen = vistaDepoisDaLeitura(explanationSeen, lida == true)
                        }
                    }
                    // A lista da empresa e as linhas dela para a aba Contatos, aqui, por fora das telas e das abas: as
                    // linhas são preparadas uma vez por lista, fora da thread principal, e saem com ela.
                    val listaDaEmpresa by app.agendaDaEmpresa.lista.collectAsState()
                    val linhasDaEmpresa = rememberCompanyRows(listaDaEmpresa)
                    BackHandler(enabled = screen in INNER_SCREENS) { back() }
                    when (screen) {
                        null -> {}   // a tela de abertura está na frente
                        Screen.ENTRAR -> EntrarScreen()
                        Screen.PERMISSIONS -> PermissionsScreen(
                            resumes,
                            deviceGuide(),
                            continuesAlone = permissionsReturn == Screen.MAIN,
                            onContinue = ::back,
                            sends = localizacaoLiberada(sendsNow, explanationSeen),
                        )
                        Screen.EXPLAIN -> {
                            val location by app.location.ui.collectAsState()
                            // A empresa desligou a localização com a explicação na tela: nada a explicar.
                            LaunchedEffect(sends(location)) { if (!sends(location)) screen = explainReturn }
                            ExplainScreen(
                                empresa = location.empresa.orEmpty(),
                                expediente = location.expediente?.let(::textoDoExpediente).orEmpty(),
                                onContinue = ::continueExplanation,
                            )
                        }
                        Screen.MAIN -> MainScreen(listaDaEmpresa, linhasDaEmpresa)
                        Screen.EDIT -> EditScreen()
                        Screen.ABOUT -> AboutScreen(BuildConfig.VERSION_NAME, onBack = ::back, onSendDiagnostics = ::sendDiagnostics)
                        Screen.SETTINGS -> {
                            val status by app.status.collectAsState()
                            // A conta gravada, para o "servidor · protocolo": lida fora da thread principal (Keystore e disco).
                            val account by produceState<Account?>(null) { value = withContext(Dispatchers.IO) { app.store.load() } }
                            SettingsScreen(
                                status,
                                account,
                                app.callSettings,
                                onBack = ::back,
                                onEdit = { openEdit("") },
                                onSignOut = ::signOut,
                                onPermissions = ::openPermissions,
                                note = app::note,
                                chat = app.location.ui.collectAsState().value,
                                onChat = { openCompanyChat(from = Screen.SETTINGS) },
                            )
                        }
                        Screen.CHAT -> {
                            // Se a conta precisa de nome: lido fora da thread principal (disco); null até lá.
                            val needsName by produceState<Boolean?>(null) {
                                value = withContext(Dispatchers.IO) { app.store.load()?.nome.orEmpty().isBlank() }
                            }
                            CompanyChatScreen(
                                ui = app.location.ui.collectAsState().value,
                                lista = listaDaEmpresa,
                                lidaEm = app.agendaDaEmpresa.lidaEm.collectAsState().value,
                                needsName = needsName,
                                link = { code, name ->
                                    withContext(Dispatchers.IO) { app.chatLinker.ligar(code, name) }
                                },
                                onLinked = {
                                    app.location.consultarAgora()
                                    app.chat.agora()   // o chat conecta já, com a ligação nova
                                    app.agendaDaEmpresa.conferirAgora()   // e a lista da empresa vem já
                                },
                                onBack = ::back,
                            )
                        }
                    }
                }
            }
        }
    }

    // O toque numa notificação com o app aberto (NOTIFICATION_FLAGS). Com a conta ainda sendo lida, ele espera por ela.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (screen == null) pendingTap = intent else applyTap(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, tab)
        screen?.let { outState.putString(STATE_SCREEN, it.name) }
        chatTela?.let { outState.putString(STATE_CHAT_SCREEN, it.paraTexto()) }
        outState.putString(STATE_EDIT_MESSAGE, editMessage)
        outState.putString(STATE_EDIT_RETURN, editReturn.name)
        outState.putString(STATE_PERMISSIONS_RETURN, permissionsReturn.name)
        outState.putString(STATE_CHAT_RETURN, chatReturn.name)
    }

    override fun onStart() {
        super.onStart()
        // A cada volta ao app com a conta gravada: se o Android fechou o serviço, ele volta; e um registro que falhou
        // numa falha que o motor só repetiria mais tarde (até 300 s) é renovado na hora (Connection.adopt).
        if (signedIn) SipService.start(this)
        // A localização do motorista consulta o servidor também ao abrir (spec 4.2): o serviço a começa e a para.
        app.location.consultarAgora()
        // A lista da empresa confere o servidor do chat ao abrir, se a última conferência foi há 15 minutos ou mais.
        app.agendaDaEmpresa.voltouAoApp()
        // Ao abrir: o canal de atualização, se a última procura foi há 15 minutos ou mais (fora da thread principal).
        app.atualizacoes.naTela(true)
        app.atualizacoes.procurarAoAbrir()
    }

    override fun onStop() {
        app.atualizacoes.naTela(false)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        resumes++
        // O chat: com o app na frente, a conversa aberta é lida na hora; e a conta e a ligação gravadas são conferidas
        // (outra pessoa troca, a espera da próxima tentativa acaba).
        app.chat.naFrente(true)
        app.chat.agora()
    }

    override fun onPause() {
        app.chat.naFrente(false)
        super.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) app.connection.loginEvents = null
    }

    /** A tela Entrar de uma conta nova; no fim, o serviço fica com a conta que ela registrou. */
    @Composable
    private fun EntrarScreen() {
        val transport = newAccountTransport
        if (transport == null) {
            // Depois de Sair: o protocolo padrão do perfil, lido fora da thread principal.
            LaunchedEffect(Unit) { newAccountTransport = withContext(Dispatchers.IO) { app.defaultTransport } }
            return
        }
        val model = remember {
            loginModel {
                val process = app   // o modelo sobrevive à activity: ele guarda o App, nunca a activity
                LoginViewModel(
                    process.core, process.gateway, process.store, process.clock, previous = null,
                    defaultTransport = transport,
                    log = process::warn,
                    onSaved = { process.location.consultarAgora() },
                )
            }
        }
        Login(model) {
            signedIn = true
            // Sem o serviço, a conta não fica registrada; ele começa na próxima volta ao app.
            if (!SipService.start(this)) app.gateway.removeAccount()
            app.calls.onLogin()   // depois de um Sair, as ligações voltam a valer
            app.chat.agora()      // o chat da pessoa que entrou (com o serviço já de pé, a troca vale já)
            endLogin()
            permissionsReturn = Screen.MAIN
            screen = if (needsPermissions()) Screen.PERMISSIONS else Screen.MAIN
        }
    }

    /**
     * O Editar: a tela Entrar com a conta gravada (lida fora da thread principal) e o aviso [editMessage]. Gravada a
     * conta nova, o serviço começa de novo para segurar a conta nova ([editModel]).
     */
    @Composable
    private fun EditScreen() {
        // O modelo que já existe (uma recriação da activity) volta a ouvir os resultados do registro.
        var model by remember { mutableStateOf(logins.current?.let { current -> loginModel { current } }) }
        val shown = model
        if (shown == null) {
            LaunchedEffect(Unit) {
                val saved = withContext(Dispatchers.IO) { app.store.load() }
                if (saved == null) {
                    // A conta gravada já não abre (a chave do Keystore sumiu): a tela Entrar de uma conta nova.
                    signedIn = false
                    screen = Screen.ENTRAR
                } else {
                    model = loginModel { editModel(saved) }
                }
            }
            return
        }
        // O serviço já começou quando a conta nova foi gravada (onSaved, em editModel). A conta pode ser de outra
        // pessoa: a explicação que a de antes deixou para depois pode vir de novo.
        Login(shown) {
            endLogin()
            explanationDismissed = false
            screen = Screen.MAIN
        }
    }

    /** A tela Entrar com o modelo [model]; [onDone] quando a conta registrou e foi gravada. */
    @Composable
    private fun Login(model: LoginViewModel, onDone: () -> Unit) {
        val state by model.state.collectAsState()
        LaunchedEffect(state.done) {
            if (state.done) onDone()
        }
        LoginScreen(model)
    }

    // A tela principal, com a lista da empresa de agora ([listaDaEmpresa]) e as linhas dela já preparadas para a aba
    // Contatos ([linhasDaEmpresa]; null enquanto as de uma lista nova ficam prontas).
    @Composable
    private fun MainScreen(listaDaEmpresa: ListaGuardada?, linhasDaEmpresa: List<CompanyRow>?) {
        val status by app.status.collectAsState()
        val ramal by app.connection.ramal.collectAsState()
        val settings by app.callSettings.settings.collectAsState()
        val location by app.location.ui.collectAsState()
        val sends = sends(location)
        // As permissões e a localização do celular, lidas do Android a cada volta ao app (a ui do controlador só muda
        // na volta seguinte dele).
        val banner = remember(resumes, sends, explanationSeen) {
            Grants.read(this@MainActivity, localizacaoLiberada(sends, explanationSeen)).banner
        }
        val call by app.calls.state.collectAsState()
        val inCall = call != null
        // A explicação abre uma vez, antes do pedido do Android, e nunca no meio de uma ligação: com uma, espera ela
        // acabar. A marca de vista fica no disco, e é lida fora da thread principal. Antes de o celular entrar no chat
        // como a conta de agora (o Editar para outro ramal), a leitura dá null e nada abre; o efeito volta quando o
        // sends muda (a consulta da localização tira as marcas da pessoa de antes antes de entrar, e a resposta da nova
        // traz as dela).
        LaunchedEffect(sends, inCall) {
            if (!sends || inCall || explanationDismissed) return@LaunchedEffect
            val seen = withContext(Dispatchers.IO) { explicacaoVistaPelaConta() }
            if (explicaAntes(sends, seen) && !explanationDismissed && app.calls.state.value == null) {
                explainReturn = Screen.MAIN
                screen = Screen.EXPLAIN
            }
        }
        val message by app.calls.endMessage.collectAsState()
        // Os nomes do Recentes e do Rediscar se refazem quando a lista da empresa chega ou muda (a versão dela).
        val nomesMudaram = listaDaEmpresa?.versao
        val (redial, redialName) = rememberRedial(app.recents, app.contacts, nomesMudaram)
        var menuOpen by remember { mutableStateOf(false) }
        val chat by app.chat.ui.collectAsState()
        // A hora das conversas da aba Chat, vista de novo a cada volta ao app e a cada mudança da lista.
        val now = remember(resumes, chat.conversas) { System.currentTimeMillis() }
        // O aviso de atualização (versão nova, download, ligação em andamento, falha), também por cima das telas do
        // chat. Com o aviso da versão nova na tela, a notificação dela sai.
        app.atualizacoes.Aviso()
        val overChat = chatTela
        if (overChat != null) {
            // A tela do chat por cima, sem o cabeçalho (o menu dele, se estava aberto, fecha) e sem a navegação de
            // baixo. O aviso de discar sem registro (o Ligar de um colega) fica por cima dela.
            LaunchedEffect(Unit) { menuOpen = false }
            Box(Modifier.fillMaxSize()) {
                ChatPorCima(
                    overChat,
                    app.chat,
                    app.anexosDoChat,
                    app.pastaDoChat,
                    irPara = { chatTela = it },
                    onLigar = ::dialContact,
                )
                CallMessage(message, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
            }
            return
        }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                // Com a letra grande numa tela pequena, o cabeçalho e as faixas sobem junto com a aba (F3): a aba e a
                // navegação de baixo nunca ficam sem lugar.
                ScrollAwayHeader(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    header = {
                        Column(Modifier.fillMaxWidth()) {
                            BrandHeader(
                                menu = {
                                    HeaderMenu(
                                        expanded = menuOpen,
                                        onExpand = { menuOpen = true },
                                        onDismiss = { menuOpen = false },
                                        onSettings = { screen = Screen.SETTINGS },
                                        onAbout = { screen = Screen.ABOUT },
                                    )
                                },
                                modifier = Modifier.testTag("cabecalho"),
                            ) {
                                AccountCard(status, ramal)
                                CallToggles(settings)
                            }
                            if (banner != null) WarningBanner(banner)
                            // A recebida que ainda toca tem a notificação dela; a faixa é para a ligação atendida ou feita.
                            if (call?.let { it.phase != CallPhase.RINGING } == true) ReturnToCall()
                        }
                    },
                ) {
                    Box(Modifier.fillMaxSize()) {
                        when (tab) {
                            TAB_RECENTS -> RecentsScreen(app.recents, app.contacts, nomesMudaram, onDial = { dial(it) })
                            TAB_CONTACTS -> ContactsScreen(
                                app.contacts,
                                listaDaEmpresa,
                                linhasDaEmpresa,
                                onCall = { dialContact(it) },
                                onAdd = ::addContact,
                            )
                            TAB_CHAT -> ChatTab(
                                ui = chat,
                                agora = now,
                                onAbrir = { chatTela = ChatTela.Conversa(it) },
                                onNovaConversa = { chatTela = ChatTela.NovaConversa },
                                onNovoGrupo = { chatTela = ChatTela.NovoGrupo },
                                onLigarAoChat = { openCompanyChat(from = Screen.MAIN) },
                                onFecharAviso = app.chat::fecharAvisoDoComputador,
                            )
                            // O Bipe ao digitar do Teclado: o som fica pronto só com o Teclado na frente.
                            else -> DialerScreen(
                                ::dial, app.contacts::search, app.dialRule, redial, redialName,
                                keyTone = rememberKeyTones(inCall = false) { app.callSettings.settings.value.keyTones },
                            )
                        }
                        // O aviso de discar sem registro (ou de uma feita que não completou), por cima das abas; o do
                        // "+" dos Contatos num celular sem um app de contatos fica no lugar dele.
                        if (contactsMessage.isNotEmpty()) {
                            CallMessage(contactsMessage, Modifier.align(Alignment.BottomCenter), tag = "aviso-contatos")
                        } else {
                            CallMessage(message, Modifier.align(Alignment.BottomCenter))
                        }
                    }
                }
                BottomNav(
                    selected = tab,
                    naoLidas = chat.naoLidas,
                    onSelect = { tab = it },
                    modifier = Modifier.testTag("navegacao"),
                )
            }
            MenuScrim(menuOpen)
        }
    }

    // As pílulas do cabeçalho (spec 4 e 5): o Não perturbe e o Atender automático trocam as configurações de ligação,
    // que o CallManager lê a cada ligação, e ficam anotadas no log de diagnóstico. Com a letra grande, a segunda desce.
    @Composable
    private fun CallToggles(settings: CallSettings) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HeaderChip(DO_NOT_DISTURB, StarsonicIcons.DoNotDisturb, settings.doNotDisturb, "nao-perturbe") {
                app.callSettings.update { it.copy(doNotDisturb = !it.doNotDisturb) }
                app.note("$DO_NOT_DISTURB ${onOrOff(app.callSettings.settings.value.doNotDisturb)}")
            }
            HeaderChip(AUTO_ANSWER, StarsonicIcons.Incoming, settings.autoAnswer, "atender-auto") {
                app.callSettings.update { it.copy(autoAnswer = !it.autoAnswer) }
                app.note("$AUTO_ANSWER ${onOrOff(app.callSettings.settings.value.autoAnswer)}")
            }
        }
    }

    // O aviso das ligações (spec 7.4 e 11.1), por 2 s: o aviso do Windows, no fim da área das abas, por cima do conteúdo;
    // aparece e some sem empurrar o teclado e a lista embaixo do dedo. O do "+" dos Contatos é o mesmo, com a [tag]
    // dele.
    @Composable
    private fun CallMessage(message: String, modifier: Modifier, tag: String = "aviso-ligacao") {
        Toast(message, tag = tag, modifier = modifier.padding(horizontal = 16.dp, vertical = 14.dp))
    }

    // A faixa da ligação em andamento, embaixo do cabeçalho: ciano (a ação), com o fone e a seta; tocar volta à tela de
    // chamada.
    @Composable
    private fun ReturnToCall() {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Starsonic.Cyan)
                .clickable(role = Role.Button) { startActivity(CallActivity.intent(this)) }
                .heightIn(min = 48.dp)
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .testTag("voltar-ligacao"),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(StarsonicIcons.Phone, contentDescription = null, tint = Starsonic.OnCyan, modifier = Modifier.size(18.dp))
            Text(RETURN_TO_CALL, color = Starsonic.OnCyan, style = BarText, modifier = Modifier.weight(1f))
            Icon(StarsonicIcons.ArrowRight, contentDescription = null, tint = Starsonic.OnCyan, modifier = Modifier.size(16.dp))
        }
    }

    // Liga (do Teclado, do Rediscar ou do Recentes) e abre a tela de chamada; sem registro, o aviso aparece por cima das
    // abas.
    private fun dial(number: String): Boolean {
        val dialed = app.calls.dial(number)
        if (dialed) startActivity(CallActivity.intent(this))
        return dialed
    }

    // Liga para o número de um contato (a aba Contatos: a regra dos números dos contatos) como o [dial].
    private fun dialContact(number: String) {
        if (app.calls.dialContact(number)) startActivity(CallActivity.intent(this))
    }

    // O "+" da aba Contatos: a tela de contato novo do app de contatos do Android (o ACTION_INSERT, que não pede
    // permissão nenhuma). Num celular sem um app de contatos, o aviso por 2 s depois do último toque.
    private fun addContact() {
        try {
            startActivity(Intent(Intent.ACTION_INSERT).setType(ContactsContract.Contacts.CONTENT_TYPE))
        } catch (e: ActivityNotFoundException) {
            contactsMessage = NO_CONTACTS_APP
            contactsMessageEnd?.cancel()
            contactsMessageEnd = lifecycleScope.launch {
                delay(MESSAGE_MILLIS)
                contactsMessage = ""
            }
        }
    }

    // O Editar, com o aviso [message] ("" no das Configurações); um modelo novo, com a conta gravada de agora. O voltar
    // dele leva de novo às Configurações, se abriu de lá.
    private fun openEdit(message: String) {
        endLogin()
        editMessage = message
        editReturn = if (screen == Screen.SETTINGS) Screen.SETTINGS else Screen.MAIN
        screen = Screen.EDIT
    }

    // A tela Permissões das Configurações (Permissões e bateria): ela não segue sozinha, e sair dela volta às
    // Configurações. Enquanto o celular manda e a explicação não foi vista, ela vem antes ([explicaAntes]: o pedido do
    // Android nunca vem antes dela, spec 3.2), e o Continuar dela segue para as Permissões. A marca é lida fora da
    // thread principal; sem o celular mandar, nem é lida, e as Permissões abrem na hora. Antes de o celular entrar no
    // chat como a conta de agora (a leitura dá null), as Permissões abrem sem a seção da localização.
    private fun openPermissions() {
        val sends = sends(app.location.ui.value)
        lifecycleScope.launch {
            val seen = if (sends) withContext(Dispatchers.IO) { explicacaoVistaPelaConta() } else false
            if (screen != Screen.SETTINGS) return@launch   // a pessoa saiu das Configurações enquanto a marca era lida
            permissionsReturn = Screen.SETTINGS
            explainReturn = Screen.SETTINGS
            screen = if (explicaAntes(sends, seen)) Screen.EXPLAIN else Screen.PERMISSIONS
        }
    }

    // A marca da explicação, só se for da conta de agora (o ramal que entrou no chat é o da conta), ou null enquanto o
    // celular não entrou no chat como ela (o Editar para outro ramal: [vistaSeJaEntrou]). Lê o disco e o cofre da
    // conta: fora da thread principal.
    private fun explicacaoVistaPelaConta(): Boolean? =
        vistaSeJaEntrou(app.chatStore.explicacaoVista(), app.chatStore.entrouComo(), app.store.load()?.ramal)

    // A ligação ao chat (Configurações → Chat da empresa), aberta pelas Configurações ou pelo "Ligar ao chat" da aba
    // Chat ([from]): o voltar dela leva de volta para lá.
    private fun openCompanyChat(from: Screen) {
        chatReturn = from
        screen = Screen.CHAT
    }

    // O toque na notificação [intent] com a tela [from] e a aba e a tela do chat de agora ([chatAfterTap]; a conversa é
    // a do EXTRA_CONVERSA).
    private fun tapOn(from: Screen, intent: Intent?): ChatAfterTap =
        chatAfterTap(from, tab, chatTela, intent?.action, intent?.getLongExtra(EXTRA_CONVERSA, 0L) ?: 0L)

    // O toque na notificação [intent], com a tela já decidida ([chatAfterTap]): com conta, a principal, com a aba e a
    // tela do chat do toque; a tela de dentro sai como no voltar ([leave]). A conversa que ficava aberta atrás fecha
    // aqui, antes do naFrente do onResume, que a leria sem ela aparecer; a nova abre quando a tela dela aparecer.
    private fun applyTap(intent: Intent) {
        val from = screen ?: return
        val tap = tapOn(from, intent)
        if (tap.screen != from) leave(from)
        if (tap.closeConversation) app.chat.fechar()
        screen = tap.screen
        tab = tap.tab
        chatTela = tap.chatScreen
    }

    // O celular manda a posição: a empresa ligou, ele está ligado ao chat e manda ([mandaAPosicao]).
    private fun sends(ui: LocationUi): Boolean = mandaAPosicao(ui)

    // O Continuar da explicação: a marca de vista é gravada (fora da thread principal) e as Permissões abrem, e daí
    // para onde a explicação abriu (a tela principal ou as Configurações). O voltar da explicação ([back]) não grava a
    // marca.
    private fun continueExplanation() {
        explanationDismissed = true
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { app.chatStore.marcarExplicacaoVista() }
            explanationSeen = true
            if (screen == Screen.EXPLAIN) {
                permissionsReturn = explainReturn
                screen = Screen.PERMISSIONS
            }
        }
    }

    // O voltar (o do Android e o da barra escura): do Editar, para onde ele abriu; da tela Permissões (também o
    // Continuar), da explicação e da ligação ao chat, para onde elas levam; das Configurações e do Sobre, a tela
    // principal.
    private fun back() {
        val from = screen
        leave(from)
        screen = when (from) {
            Screen.EDIT -> editReturn
            Screen.PERMISSIONS -> permissionsReturn
            Screen.EXPLAIN -> explainReturn
            Screen.CHAT -> chatReturn
            else -> Screen.MAIN
        }
    }

    // A tela [from] sai sem acabar (o voltar, ou o toque numa notificação): a explicação sem o Continuar volta só na
    // próxima abertura do app, e o Editar desfaz uma tentativa no meio.
    private fun leave(from: Screen?) {
        if (from == Screen.EXPLAIN) explanationDismissed = true
        if (from == Screen.EDIT) endLogin()
    }

    // Sair da conta (spec 7.1.6), depois da confirmação. Tudo aqui volta na hora, na thread principal: nenhuma volta
    // ao app (que inicia o serviço com a conta gravada) passa no meio.
    private fun signOut() {
        app.note("Sair da conta")
        app.calls.onLogout()          // a ligação de agora acaba; os avisos do motor ficam de fora até o próximo Entrar
        SipService.stop(this)         // a conta sai do motor (o release do serviço); o motor fica de pé
        app.store.clear()             // a conta e a senha (o disco, logo depois, fora da thread principal)
        signedIn = false
        explanationDismissed = false  // a próxima conta pode ser de outra pessoa, que vê a explicação
        chatTela = null               // nem a tela do chat dela
        endLogin()
        screen = Screen.ENTRAR        // os Recentes ficam; a tela Permissões vem depois do próximo Entrar
    }

    // A senha recusada pelo servidor (com o app na frente): o Editar com o aviso, uma vez por recusa.
    private fun onRefusal(refusal: Refusal, shown: Screen, inCall: Boolean) {
        when (shown) {
            Screen.MAIN, Screen.ABOUT, Screen.SETTINGS, Screen.CHAT -> {
                if (inCall) return   // com uma ligação em andamento, o Editar espera ela acabar
                app.connection.refusalSeen(refusal)
                app.note("o servidor recusou a senha: a tela Entrar (Editar)")
                openEdit(refusal.message)
            }
            Screen.EDIT -> {
                // O Editar já aberto ganha o aviso (o modelo ainda vai nascer, ou já está aqui).
                val model = logins.current
                if (model != null) model.showMessage(refusal.message) else editMessage = refusal.message
                app.connection.refusalSeen(refusal)
            }
            // A tela Entrar de uma conta nova não tem conta gravada para recusar.
            Screen.ENTRAR -> app.connection.refusalSeen(refusal)
            // Depois da tela Permissões, na tela principal.
            Screen.PERMISSIONS, Screen.EXPLAIN -> Unit
        }
    }

    // O "Enviar diagnóstico": o arquivo do log é lido fora da thread principal, e o Android mostra para onde mandar.
    private fun sendDiagnostics() {
        lifecycleScope.launch {
            val send = withContext(Dispatchers.IO) { app.diagnostics.shareIntent(app) }
            try {
                startActivity(Intent.createChooser(send, SEND_DIAGNOSTICS))
            } catch (e: ActivityNotFoundException) {
                // Nenhum app para receber: nada a fazer.
            }
        }
    }

    // A confirmação do Android para instalar a versão nova (a pessoa toca em "Atualizar" lá), se outra tela do app não a
    // pegou antes; sai da fila mesmo se não abrir.
    private fun openInstaller(confirm: Intent) {
        if (!app.atualizacoes.tomarConfirmacao(confirm)) return
        try {
            startActivity(confirm)
        } catch (e: ActivityNotFoundException) {
            app.note("atualização: a confirmação do Android não abriu")
        } catch (e: SecurityException) {
            app.note("atualização: a confirmação do Android não abriu")
        }
    }

    // A tela Permissões aparece se falta alguma permissão, ou num celular com o passo a passo do fabricante.
    private fun needsPermissions(): Boolean = Grants.read(this).missing.isNotEmpty() || deviceGuide() != Guide.GENERIC

    // O modelo do Editar, com a conta gravada [saved] e o aviso de agora. Gravada a conta nova, o serviço começa de novo
    // (obrigatório: ele só troca a conta que segura quando começa, e fica com a nova, que já está no motor), mesmo que a
    // pessoa já tenha saído da tela entre a resposta do servidor e o fim da gravação.
    private fun editModel(saved: Account): LoginViewModel {
        val process = app   // o modelo sobrevive à activity: ele guarda o App, nunca a activity
        return LoginViewModel(
            process.core, process.gateway, process.store, process.clock, previous = saved,
            defaultTransport = saved.transport, message = editMessage, log = process::warn,
            onSaved = {
                process.note("Editar conta: a conta nova foi gravada")
                SipService.start(process)
                // O serviço continua de pé depois do Editar: sem isto, a consulta esperaria até uma hora pela pessoa
                // nova, e o chat ficaria com a pessoa de antes até a próxima volta ao app.
                process.location.consultarAgora()
                process.chat.agora()
            },
        )
    }

    // O modelo da tela Entrar de agora (o que já existe, ou um novo), ligado aos resultados do registro.
    private fun loginModel(create: () -> LoginViewModel): LoginViewModel {
        val model = logins.model(create)
        app.connection.loginEvents = model::onRegistration
        return model
    }

    // A tela Entrar de agora acabou (entrou, saiu do Editar, Sair): o modelo dela sai, e uma tentativa no meio é
    // desfeita (fora da thread principal).
    private fun endLogin() {
        explanationSeen = false   // a conta pode ter mudado: a marca é lida de novo
        accountChanges++
        app.connection.loginEvents = null
        logins.end()
    }

    companion object {
        /** A notificação de ligação perdida: abre o app no Recentes. */
        const val ACTION_RECENTS = "br.com.starsonic.phone.action.RECENTES"

        /** O toque na notificação de uma conversa do chat: o [EXTRA_CONVERSA] (Long) diz qual. */
        const val ACTION_CONVERSA = "br.com.starsonic.phone.action.CONVERSA"
        const val EXTRA_CONVERSA = "conversa"

        /**
         * As flags da intent das notificações que abrem esta tela ([ACTION_RECENTS] e [ACTION_CONVERSA]): a tarefa do
         * app, sem o que estiver por cima desta tela, e a tela que já está aberta recebe o toque no [onNewIntent]
         * ([chatAfterTap]). O launchMode dela é o padrão: sem o SINGLE_TOP, o Android a fecharia e criaria outra. As
         * duas ficariam juntas por um momento: a nova leria a conversa que a de antes ainda deixava aberta, e a de
         * antes, ao sair, fecharia a conversa da nova.
         */
        const val NOTIFICATION_FLAGS =
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP

        private const val STATE_TAB = "aba"
        private const val STATE_SCREEN = "tela"
        private const val STATE_EDIT_MESSAGE = "aviso-editar"
        private const val STATE_EDIT_RETURN = "volta-editar"
        private const val STATE_PERMISSIONS_RETURN = "volta-permissoes"
        private const val STATE_CHAT_SCREEN = "tela-chat"
        private const val STATE_CHAT_RETURN = "volta-chat"

        // As telas em que o voltar do Android fica no app ([back]).
        private val INNER_SCREENS =
            setOf(Screen.EDIT, Screen.ABOUT, Screen.SETTINGS, Screen.PERMISSIONS, Screen.CHAT, Screen.EXPLAIN)

        // As abas, na ordem da navegação de baixo (BottomNav).
        internal const val TAB_KEYPAD = 0
        internal const val TAB_RECENTS = 1
        internal const val TAB_CONTACTS = 2
        internal const val TAB_CHAT = 3
        private const val RETURN_TO_CALL = "Ligação em andamento. Toque para voltar."
        private const val DO_NOT_DISTURB = "Não perturbe"
        private const val AUTO_ANSWER = "Atender automático"
        private const val NO_CONTACTS_APP = "Este celular não tem um app de contatos."

        // O tempo do aviso do "+" dos Contatos na tela (o do aviso das ligações).
        private const val MESSAGE_MILLIS = 2_000L

        // O que o log de diagnóstico anota quando a pessoa toca numa pílula.
        private fun onOrOff(on: Boolean): String = if (on) "ligado" else "desligado"

        // O texto da faixa da ligação em andamento.
        private val BarText = TextStyle(
            fontFamily = PlusJakartaSans,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 1.35.em,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        )
    }
}

/**
 * O modelo da tela Entrar de agora (a de uma conta nova ou a do Editar), num ViewModelStore só dele: sobrevive às
 * recriações da activity e sai com a tela ([end]), e aí o onCleared do modelo desfaz uma tentativa no meio, como no
 * Windows. Só na thread principal.
 */
class LoginSessions : ViewModel() {
    private var store = ViewModelStore()

    /** O modelo da tela Entrar aberta (null: nenhuma). */
    var current: LoginViewModel? = null
        private set

    /** O modelo de agora, ou um novo ([create]). */
    fun model(create: () -> LoginViewModel): LoginViewModel =
        current ?: ViewModelProvider(store, Factory(create))[LoginViewModel::class.java].also { current = it }

    /** A tela acabou: o modelo dela sai. */
    fun end() {
        current = null
        store.clear()
        store = ViewModelStore()
    }

    override fun onCleared() {
        store.clear()
    }

    private class Factory(private val build: () -> LoginViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = build() as T
    }
}
