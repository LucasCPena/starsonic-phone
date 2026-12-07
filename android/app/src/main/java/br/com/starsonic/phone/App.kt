package br.com.starsonic.phone

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import br.com.starsonic.phone.about.DiagnosticsLog
import br.com.starsonic.phone.agenda.AgendaDaEmpresa
import br.com.starsonic.phone.agenda.ArquivoDaLista
import br.com.starsonic.phone.agenda.LigacaoComALista
import br.com.starsonic.phone.agenda.OkListaApi
import br.com.starsonic.phone.call.AndroidTelecom
import br.com.starsonic.phone.call.AudioTrackEndBeep
import br.com.starsonic.phone.call.CallLog
import br.com.starsonic.phone.call.CallManager
import br.com.starsonic.phone.call.CallUi
import br.com.starsonic.phone.call.IncomingCallNotifier
import br.com.starsonic.phone.chat.Anexos
import br.com.starsonic.phone.chat.AndroidAnexos
import br.com.starsonic.phone.chat.AndroidChatAvisos
import br.com.starsonic.phone.chat.AvisosDoChat
import br.com.starsonic.phone.chat.ChatApi
import br.com.starsonic.phone.chat.ChatLinker
import br.com.starsonic.phone.chat.ChatSessao
import br.com.starsonic.phone.chat.ChatStore
import br.com.starsonic.phone.chat.ConversasApi
import br.com.starsonic.phone.chat.ENDERECO_DO_CHAT
import br.com.starsonic.phone.chat.HttpChatApi
import br.com.starsonic.phone.chat.OkCanalDeEventos
import br.com.starsonic.phone.chat.OkConversasApi
import br.com.starsonic.phone.chat.PastaDoChat
import br.com.starsonic.phone.chat.PreferencesChatStore
import br.com.starsonic.phone.chat.clienteDoChat
import br.com.starsonic.phone.chat.nomeDoAparelho
import br.com.starsonic.phone.agenda.AgendaComAEmpresa
import br.com.starsonic.phone.contacts.AndroidContactsSource
import br.com.starsonic.phone.contacts.ContactsSource
import br.com.starsonic.phone.core.Clock
import br.com.starsonic.phone.core.CoreRules
import br.com.starsonic.phone.core.DeviceClock
import br.com.starsonic.phone.core.NativeCoreRules
import br.com.starsonic.phone.data.AccountStore
import br.com.starsonic.phone.data.CallSettings
import br.com.starsonic.phone.data.CallSettingsStore
import br.com.starsonic.phone.data.PasswordCipher
import br.com.starsonic.phone.data.PreferencesAccountStore
import br.com.starsonic.phone.data.PreferencesCallSettingsStore
import br.com.starsonic.phone.data.RecentsStore
import br.com.starsonic.phone.engine.NativeSipGateway
import br.com.starsonic.phone.engine.SipGateway
import br.com.starsonic.phone.engine.Transport
import br.com.starsonic.phone.location.AndroidLocationAccess
import br.com.starsonic.phone.location.AndroidPositionSource
import br.com.starsonic.phone.location.LocationController
import br.com.starsonic.phone.main.MainActivity
import br.com.starsonic.phone.service.Connection
import br.com.starsonic.phone.service.SipService
import br.com.starsonic.phone.service.Status
import br.com.starsonic.phone.service.StatusModel
import br.com.starsonic.phone.update.AndroidInstaller
import br.com.starsonic.phone.update.HttpUpdateNetwork
import br.com.starsonic.phone.update.PreferencesUpdateStore
import br.com.starsonic.phone.update.UpdateChannel
import br.com.starsonic.phone.update.UpdateWorker
import br.com.starsonic.phone.update.Updater
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/**
 * O aplicativo (android:name do manifesto): o que vive com o processo. Ele não sobe o motor nem registra
 * nada: com conta gravada, quem registra é o SipService (Android 12+ não deixa iniciar o serviço em primeiro
 * plano daqui, com o app em segundo plano). Ao começar, liga o caminho das ligações ao log de diagnóstico, anota
 * no log a versão e o aparelho, registra a conta self-managed "Starsonic Phone" no Telecom do Android, agenda a
 * verificação de atualização de 24 h (a que já está agendada fica), lê as configurações de ligação e abre o arquivo da
 * ligação ao chat, fora da thread principal. O resto nasce sob demanda, e o que lê o disco ou o Keystore nunca na
 * thread principal.
 */
class App : Application() {
    // O que vive com o processo e roda fora da thread principal: o [status] e a leitura das configurações de ligação.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        CallLog.sink = { line -> diagnostics.append("ligação: $line") }
        diagnostics.append(
            "app: Starsonic Phone ${BuildConfig.VERSION_NAME} começou, Android ${Build.VERSION.RELEASE} " +
                "(API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}",
        )
        telecom.register()
        UpdateWorker.schedule(this)
        // As configurações de ligação: o status as usa na hora em que o serviço começa, na thread principal (a
        // notificação fixa); o arquivo delas é lido antes, aqui, fora dela.
        scope.launch(Dispatchers.IO) { callSettings.settings }
        // A ligação ao chat: o serviço começa a localização na thread principal, e o arquivo dela é aberto antes, aqui,
        // fora dela.
        scope.launch(Dispatchers.IO) { chatStore }
    }

    val core: CoreRules
        get() = NativeCoreRules

    /**
     * A conexão com o servidor: o motor de ligações (um por processo, que sobe na primeira vez que alguém
     * precisa dele), a conta que está nele e o status da faixa e da notificação.
     */
    val connection: Connection by lazy {
        Connection(::NativeSipGateway, core, "$USER_AGENT/${BuildConfig.VERSION_NAME}", { profileText }, ::log, { calls })
    }

    /** O motor para quem troca a conta (a tela Entrar e os testes): a própria conexão, que anota a conta. */
    val gateway: SipGateway
        get() = connection

    /** A conta gravada no celular (a senha que não abre vai ao log). */
    val store: AccountStore by lazy { PreferencesAccountStore(this, PasswordCipher(log = ::warn)) }

    val clock: Clock by lazy { DeviceClock() }

    /** Os Recentes (o arquivo só é procurado no primeiro uso, fora da thread principal). */
    val recents: RecentsStore by lazy { RecentsStore { File(filesDir, "recentes.json") } }

    /**
     * O log de diagnóstico (spec 6.4): o do motor, o das ligações e os avisos do app, em qualquer build, sem senhas;
     * sai do celular só pelo "Enviar diagnóstico". A pasta só é procurada na thread do log.
     */
    val diagnostics: DiagnosticsLog by lazy { DiagnosticsLog({ File(filesDir, DIAGNOSTICS_DIR) }) }

    /** O Telecom do Android: a conta self-managed, a Connection da ligação e as rotas de áudio. */
    val telecom: AndroidTelecom by lazy { AndroidTelecom(this) }

    /**
     * As notificações das ligações (a recebida e as perdidas). A chamada em espera confere a ligação da tela de chamada
     * (que só é lida com uma ligação tocando, depois de as ligações existirem).
     */
    val notifier: IncomingCallNotifier by lazy { IncomingCallNotifier(this) { calls.state.value } }

    /**
     * As ligações: os avisos do motor chegam pela conexão; só liga com a conta do serviço registrada
     * ([Connection.registered]). O nome de cada ligação vem da agenda do celular quando o número está nela. As
     * configurações de ligação são lidas a cada uso (uma chave mudada vale na próxima ligação), e cada mudança vai à tela
     * da recebida (a linha do Atender automático, R7); o bipe do fim toca no som da ligação ([AudioTrackEndBeep]). O
     * Atender automático pede o microfone antes de atender ([SipService.prepareCallMicrophone], na thread principal): se
     * o Android não deixa, com o app fechado (spec 12), a recebida continua tocando, e o log de diagnóstico anota.
     */
    val calls: CallManager by lazy {
        val main = Handler(Looper.getMainLooper())
        CallManager(
            connection, telecom, recents, notifier, core, clock, { connection.registered.value }, contacts, dialRule,
            settings = { callSettings.settings.value },
            beep = AudioTrackEndBeep(this),
            microphone = { ready ->
                main.post {
                    val granted = SipService.prepareCallMicrophone()
                    if (!granted) warn("Atender automático: o Android não deixou o microfone; a ligação continua tocando")
                    ready(granted)
                }
            },
        ).also { manager -> scope.launch { callSettings.settings.collect { manager.onSettingsChanged() } } }
    }

    /**
     * As configurações de ligação (o Não perturbe, o Atender automático e o bipe), no arquivo "configuracoes", que o
     * Sair da conta não apaga. O arquivo é lido ao criar ([onCreate], fora da thread principal).
     */
    val callSettings: CallSettingsStore by lazy { PreferencesCallSettingsStore(this) }

    /**
     * O status que o app mostra, na bolinha, na linha ao lado dela e na notificação fixa (spec 7): o da conta do
     * serviço ([Connection.status]) e, com ela registrada, a ligação ([CallManager.state]: qualquer uma, tocando
     * também) e o Não perturbe por cima ([StatusModel.shown]). Nasce com o valor de agora (a notificação fixa o lê na
     * hora) e segue as mudanças, fora da thread principal.
     */
    val status: StateFlow<Status> by lazy {
        fun shown(account: Status, ramal: String, call: CallUi?, settings: CallSettings): Status =
            StatusModel.shown(account, ramal, inCall = call != null, doNotDisturb = settings.doNotDisturb)
        val now = shown(connection.status.value, connection.ramal.value, calls.state.value, callSettings.settings.value)
        combine(connection.status, connection.ramal, calls.state, callSettings.settings, ::shown)
            .stateIn(scope, SharingStarted.Eagerly, now)
    }

    /** A agenda do celular (só para ler: nada dela fica no app). */
    val contacts: ContactsSource by lazy {
        AgendaComAEmpresa(AndroidContactsSource(this)) { agendaDaEmpresa.nomes }
    }

    // O ddi e o prefixo externo do perfil, para os números dos contatos. Lê o disco (o perfil) na primeira vez.
    private val contactDial: Pair<String, String> by lazy { core.profileDial(profileText) }

    /**
     * O número de um contato do celular como ele é discado (spec da 0.2, 4.2): ContactDialString com o ddi e o prefixo
     * externo do perfil ("" se não sobra número). O perfil é lido na primeira vez ([contactDialProfile]).
     */
    val dialRule: (String) -> String = { raw ->
        val (ddi, prefix) = contactDial
        core.contactDialString(raw, ddi, prefix)
    }

    /**
     * O ddi e o prefixo externo do perfil da [dialRule]. Lê o disco na primeira vez: a abertura do app o chama fora da
     * thread principal, e a regra (que roda num toque) já o encontra lido.
     */
    fun contactDialProfile(): Pair<String, String> = contactDial

    /** O perfil das contas (branding/perfil.ini, que vai nos assets sem os comentários). Lê o disco. */
    val profileText: String by lazy { assets.open("perfil.ini").use { String(it.readBytes(), Charsets.UTF_8) } }

    /**
     * O atualizador (spec 7.6): o canal da versão instalada (o de teste para as -rc), com o APK das tags android-v.
     * Ligação em andamento: qualquer ligação do app (tocando, chamando ou atendida). No build de debug não há canal (um
     * APK de release, de outra assinatura, nem o atualizaria): só o canal de teste dos testes do emulador.
     */
    val updater: Updater by lazy {
        Updater(
            core = core,
            network = HttpUpdateNetwork("$USER_AGENT/${BuildConfig.VERSION_NAME}"),
            installer = updateInstaller,
            store = PreferencesUpdateStore(this),
            installedVersion = BuildConfig.VERSION_NAME,
            inCall = { calls.state.value != null },
            cacheDir = { cacheDir },
            channel = if (BuildConfig.DEBUG) null else UpdateChannel.of(BuildConfig.VERSION_NAME),
            testChannels = BuildConfig.DEBUG,
            log = { line -> note("atualização: $line") },
        )
    }

    /** A instalação pelo Android: a permissão de instalar apps e a sessão do PackageInstaller. */
    val updateInstaller: AndroidInstaller by lazy { AndroidInstaller(this) { line -> note("atualização: $line") } }

    /** O protocolo da tela Entrar numa conta nova: o padrão do perfil. Lê o disco e o núcleo (JNI). */
    val defaultTransport: Transport by lazy {
        if (Native.profileTransport(profileText) == "tcp") Transport.TCP else Transport.UDP
    }

    // O endereço do chat da empresa: o de verdade, ou o do teste no emulador ([useTestChat]). O cliente o lê a cada
    // pedido.
    @Volatile
    private var chatBase = ENDERECO_DO_CHAT

    /** O cliente do servidor do chat da empresa: a ligação do celular e a localização. */
    val chatApi: ChatApi by lazy { HttpChatApi({ chatBase }, "$USER_AGENT/${BuildConfig.VERSION_NAME}") }

    /**
     * A ligação ao chat da empresa, no arquivo "chat" do app (só dela: o Sair da conta não o apaga), com a chave
     * cifrada pelo Keystore. O arquivo é aberto ao criar ([onCreate], fora da thread principal), e quem lê ou grava a
     * ligação (o controlador da localização, a sessão do chat, a ligação ao chat e a lista da empresa) faz isso fora
     * dela. O clear(), e o save() de uma ligação com outra chave, também tiram a lista da empresa
     * ([AgendaDaEmpresa.apagar]): ela vale só com a ligação que a recebeu ([LigacaoComALista]).
     */
    val chatStore: ChatStore by lazy { LigacaoComALista(PreferencesChatStore(this)) { agendaDaEmpresa.apagar() } }

    /**
     * Liga o celular ao chat e entra nele como a conta. O nome do aparelho é o do Android, ou o fabricante e o
     * modelo.
     */
    val chatLinker: ChatLinker by lazy {
        ChatLinker(chatApi, chatStore, store) {
            nomeDoAparelho(
                Settings.Global.getString(contentResolver, Settings.Global.DEVICE_NAME),
                Build.MANUFACTURER,
                Build.MODEL,
            )
        }
    }

    /**
     * A localização do motorista: consulta o chat, liga e desliga o GPS e manda a posição; o serviço do ramal a começa
     * e a para. Ela tem um relógio só dela (uma thread própria): um pedido ao chat, que pode esperar a rede por
     * segundos, não segura os avisos das ligações, que vão no [clock].
     */
    val location: LocationController by lazy {
        LocationController(
            chatApi,
            chatLinker,
            chatStore,
            AndroidPositionSource(this),
            AndroidLocationAccess(this),
            DeviceClock(),
            ::note,
        )
    }

    // O cliente HTTP do chat, um só no processo: as conversas, o canal dos eventos e a lista da empresa dividem as
    // conexões dele.
    private val clienteHttpDoChat: OkHttpClient by lazy { clienteDoChat() }

    /** As conversas, as mensagens e os arquivos do chat da empresa, e o bilhete do canal dos eventos. */
    val conversasApi: ConversasApi by lazy {
        OkConversasApi(clienteHttpDoChat, { chatBase }, "$USER_AGENT/${BuildConfig.VERSION_NAME}")
    }

    /**
     * A pasta do chat no cache (cacheDir/chat), separada por pessoa: as miniaturas, os arquivos abertos, as fotos da
     * câmera e os temporários do envio. Ela some na troca de pessoa e no Sair ([PastaDoChat.limparTudo]).
     */
    val pastaDoChat: PastaDoChat by lazy { PastaDoChat(File(cacheDir, "chat")) }

    /** Os anexos do chat: o que a pessoa escolhe nos apps do Android, descrito e preparado para subir. */
    val anexosDoChat: Anexos by lazy { AndroidAnexos(this, pastaDoChat) }

    /**
     * O chat da pessoa da conta, só na memória: o serviço do ramal o começa e o para, e o monitor da rede dele diz
     * quando ela sai e volta. Ele tem um relógio só dele (o estado, numa thread própria) e três threads para a rede
     * ("starsonic-chat-rede"): um pedido ao chat, que pode esperar a rede por segundos, não segura os avisos das
     * ligações nem a localização. Os downloads (os arquivos e as miniaturas) têm duas threads só deles
     * ("starsonic-chat-baixar"): um arquivo de 25 MB numa rede lenta não segura a volta do canal, a lista nem os
     * envios. A ligação em andamento tira o som dos avisos, e o Não perturbe os cala. Os arquivos ficam na
     * [pastaDoChat], que a troca de pessoa e o Sair apagam. Os avisos são as notificações ([AndroidChatAvisos]).
     */
    private val avisosDoChat: AvisosDoChat by lazy {
        AndroidChatAvisos(this) { conversa ->
            val intent = Intent(this, MainActivity::class.java)
                .setAction(MainActivity.ACTION_CONVERSA)
                .putExtra(MainActivity.EXTRA_CONVERSA, conversa)
                .setFlags(MainActivity.NOTIFICATION_FLAGS)   // a tela aberta recebe o toque, sem ser recriada
            PendingIntent.getActivity(
                this, conversa.toInt(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }

    val chat: ChatSessao by lazy {
        val userAgent = "$USER_AGENT/${BuildConfig.VERSION_NAME}"
        val rede = Executors.newFixedThreadPool(3) { tarefa ->
            Thread(tarefa, "starsonic-chat-rede").apply { isDaemon = true }
        }
        val redeDosDownloads = Executors.newFixedThreadPool(2) { tarefa ->
            Thread(tarefa, "starsonic-chat-baixar").apply { isDaemon = true }
        }
        ChatSessao(
            conversasApi,
            OkCanalDeEventos(clienteHttpDoChat, { chatBase }, userAgent),
            chatLinker,
            chatStore,
            store,
            avisosDoChat,
            DeviceClock(),
            rede,
            aleatorio = { Math.random() },
            emLigacao = { calls.state.value != null },
            naoPerturbe = { callSettings.settings.value.doNotDisturb },
            anexos = anexosDoChat,
            pasta = pastaDoChat,
            redeDosDownloads = redeDosDownloads,
            limparArquivos = pastaDoChat::limparTudo,
            note = ::note,
            listaDaEmpresa = { v ->
                if (v == null) agendaDaEmpresa.conferirAgora() else agendaDaEmpresa.avisoDoServidor(v)
            },
        )
    }

    /**
     * A lista da empresa: a lista de contatos que o servidor do chat lê da planilha da empresa, no arquivo
     * lista-da-empresa.json do app (fora do cache). O serviço do ramal a começa e a para, e a volta ao app e a ligação
     * ao chat a conferem; ela sai com a ligação ([chatStore]). Ela tem um relógio só dela (uma thread própria): um
     * pedido ao chat, que pode esperar a rede por segundos, e o disco dela não seguram os avisos das ligações, o chat
     * nem a localização.
     */
    val agendaDaEmpresa: AgendaDaEmpresa by lazy {
        AgendaDaEmpresa(
            OkListaApi(clienteHttpDoChat, { chatBase }, "$USER_AGENT/${BuildConfig.VERSION_NAME}"),
            chatStore,
            ArquivoDaLista { File(filesDir, "lista-da-empresa.json") },
            DeviceClock(),
            core::normalizeDialString,
            ::note,
        )
    }

    /** O chat de teste dos testes do emulador (um servidor no computador do CI), só no build de debug. */
    fun useTestChat(url: String) {
        check(BuildConfig.DEBUG) { "o chat de teste só vale no build de debug" }
        chatBase = url
    }

    /**
     * A queda de teste dos testes do emulador, só no build de debug: o canal do chat cai, e a próxima tentativa só sai
     * depois de [segurarMs].
     */
    fun derrubarChatParaTeste(segurarMs: Long) {
        check(BuildConfig.DEBUG) { "a queda de teste do chat só vale no build de debug" }
        chat.derrubarParaTeste(segurarMs)
    }

    /** Um passo do app no log de diagnóstico (no logcat, só no build de debug). Qualquer thread; não espera o disco. */
    fun note(line: String) {
        diagnostics.append("app: $line")
        if (BuildConfig.DEBUG) Log.i(LOG_TAG_APP, line)
    }

    /** Um problema do app (o Keystore, o disco): no log de diagnóstico e no logcat. Qualquer thread. */
    fun warn(line: String) {
        diagnostics.append("app: $line")
        Log.w(LOG_TAG_APP, line)
    }

    // As linhas do motor vão ao log de diagnóstico em qualquer build e ao logcat só no de debug (os testes no
    // emulador mostram o motor quando falham). Chegam na thread dos eventos do motor: o log não toca o disco aqui.
    private fun log(level: Int, line: String) {
        diagnostics.append("motor: $line")
        if (BuildConfig.DEBUG) Log.println(logPriority(level), LOG_TAG, line)
    }

    private companion object {
        const val USER_AGENT = "Starsonic Phone Android"
        const val LOG_TAG = "StarsonicMotor"
        const val LOG_TAG_APP = "Starsonic"
        const val DIAGNOSTICS_DIR = "diagnostico"   // a pasta que o FileProvider entrega (res/xml/file_paths.xml)

        fun logPriority(level: Int): Int = when (level) {
            1 -> Log.ERROR
            2 -> Log.WARN
            3 -> Log.INFO
            else -> Log.DEBUG
        }
    }
}
