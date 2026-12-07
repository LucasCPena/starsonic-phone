package br.com.starsonic.phone.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import br.com.starsonic.phone.App
import br.com.starsonic.phone.R
import br.com.starsonic.phone.main.MainActivity
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * O serviço em primeiro plano que mantém a conta gravada registrada (spec 6.2 e 7.2), com a notificação fixa
 * (canal "conexao", importância baixa): o título é o do status que o app mostra ([App.status]: o da conta, com a
 * ligação e o Não perturbe), e tocar nela abre o app. Os títulos vão na ordem ([ConnectionNotice], R23): a notificação
 * de um startForeground chega à tela depois, pelo ActivityManager, e um título novo espera ela aparecer, para ela não
 * ficar por cima dele.
 *
 * - Começa por [start] (ACTION_START): no fim do Entrar, ao abrir o app com a conta gravada, depois de ligar
 *   o celular e de atualizar o app ([BootReceiver]). O sistema também o recria sozinho depois de fechar o
 *   processo (START_STICKY, com a intent nula), e aí ele faz o mesmo.
 * - Entra em primeiro plano só como specialUse (Android 14+). Durante uma ligação que usa o microfone (a feita
 *   desde o Ligar; a recebida depois de atendida), acrescenta phoneCall e microphone; no fim, volta a só
 *   specialUse. O Android 14+ não deixa acrescentar o microphone com o app em segundo plano: a troca acontece
 *   quando a ligação muda e a cada início do serviço (a tela de chamada o inicia ao aparecer, com o app na
 *   frente); se o Android recusa, o serviço fica com o que ele aceitou e a ligação segue. A recebida que o Atender
 *   automático vai atender (spec 12) acrescenta os tipos antes do atender ([prepareCallMicrophone]): sem o microfone,
 *   ela continua tocando. O serviço compara o que a ligação pede com o tipo que o Android aceitou ([ForegroundReentry],
 *   F1): o microfone recusado ao Atender automático volta quando a pessoa atende à mão, e os tipos da ligação saem
 *   quando a recebida que ele preparou para de tocar sem ser atendida.
 * - Numa thread própria ("starsonic-servico"), lê a conta gravada (Keystore e disco), sobe o motor (uma vez
 *   por processo) e segura a conta ([Connection.adopt]): a que já está no motor (a que a tela Entrar acabou de
 *   registrar, ou a de um início anterior) fica, sem outro REGISTER. Só se a última renovação dela falhou numa falha
 *   que o pjsua repete sozinho, mas até 300 s depois (408, 503 e as outras de [Connection]), a renovação vai na hora,
 *   com rede: abrir o app tenta de novo. Sem conta gravada, sai na hora.
 * - Parar ([stop], o Sair) tira a conta do motor ([Connection.release]); o motor fica de pé.
 * - A localização e o chat da pessoa ([App.chat]) começam e param com o serviço.
 * - O [NetworkMonitor] refaz o registro nas trocas de rede e marca "Sem internet"; com rede (no começo e na volta
 *   dela), a localização consulta o servidor. O chat sabe da rede: sem ela, não tenta conectar.
 * - Com a conta gravada e com rede, segura o processador acordado ([KeepAwake], wake lock parcial
 *   "starsonic:conexao"; spec 7.2, item 6): com a tela apagada, a renovação do registro e o keep-alive não
 *   param. Sem rede, ou depois de parar, solta. Solta também depois de uma recusa do registro que o pjsua não repete
 *   (a senha recusada, 404...): nada a renovar até a rede mudar, o serviço adotar outra conta ou o próximo Entrar (a
 *   conexão avisa na hora: [Connection.claim]).
 * - Se o servidor recusa a senha (401, 403 ou 407 ao renovar), a notificação mostra o aviso do núcleo (o status), a
 *   conta continua gravada e o serviço continua de pé; o app, na frente, abre a tela Entrar ([Connection.refusal]).
 */
class SipService : Service() {
    private val app: App
        get() = application as App

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var worker: ExecutorService
    private lateinit var keepAwake: KeepAwake
    private lateinit var monitor: NetworkMonitor
    private var notifications: Job? = null   // só na thread principal
    private var accepted: Int? = null        // o tipo que o Android aceitou no último início (só na thread principal)
    private var monitoring = false           // só na thread do serviço

    // A volta ao primeiro plano quando a ligação muda (só na thread principal).
    private val reentry = ForegroundReentry({ typesFor(call = true) }, { typesFor(call = false) })

    // Se o último primeiro plano pediu o tipo da localização (só na thread principal): a volta ao primeiro plano
    // quando o celular começa ou deixa de localizar compara com ele.
    private var enteredLocating = false

    // O título da notificação fixa, na ordem (R23): o notify de cada título novo, e a conferência da tela até a
    // notificação mandada aparecer. Só na thread principal.
    private var noticeWatch: Job? = null
    private var noticeSentAt = 0L   // quando foi a última mandada (início ou notify)
    private val notice = ConnectionNotice { title, text, seq ->
        noticeSentAt = SystemClock.uptimeMillis()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(title, text, seq))
        watchNotice()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        current = app.connection
        instance = this   // na thread principal, como o prepareCallMicrophone
        worker = Executors.newSingleThreadExecutor { task -> Thread(task, "starsonic-servico") }
        keepAwake = KeepAwake(cpuLock())
        // A localização do motorista vive com o serviço (spec 4.2): o Sair para o serviço, e a conta gravada o inicia.
        // O processador fica acordado enquanto o celular localiza (o ciclo de cada minuto), com ou sem registro.
        app.location.start()
        scope.launch { app.location.ui.map { it.localizando }.distinctUntilChanged().collect(keepAwake::setLocating) }
        // O chat da pessoa também (spec 4.2 do chat): as mensagens chegam com o app fechado enquanto há uma conta.
        app.chat.start()
        // E a lista da empresa (spec 6.2 da agenda no celular): confere o servidor do chat agora e de hora em hora.
        app.agendaDaEmpresa.comecar()
        // Na hora, na thread que mudou o estado: depois de uma recusa que o pjsua não repete, o processador dorme; com
        // um REGISTER novo a caminho (a troca de rede, outra conta), acorda antes de o motor mandá-lo.
        app.connection.claim(this, keepAwake::setRenewing)
        // Na hora, dentro do aviso do Android: na volta da rede, o processador fica acordado antes de o motor
        // registrar de novo, e a localização consulta o servidor (E38): os avisos dela só contam o tempo acordado, e
        // uma noite sem rede atrasaria o começo do expediente (ou um Retomar) até a consulta da hora. O chat não tenta
        // sem rede e tenta logo na volta dela.
        monitor = NetworkMonitor(app.connection) { online ->
            keepAwake.setOnline(online)
            app.connection.setOnline(this, online)
            if (online) app.location.consultarAgora()
            app.chat.redeMudou(online)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // intent nula: o sistema recriou o serviço depois de fechar o processo (START_STICKY); vale como
        // ACTION_START. Quem começa com startForegroundService precisa entrar em primeiro plano já, mesmo que
        // saia em seguida (sem conta gravada).
        startCommands++
        val foreground = enterForeground(typesFor(call = app.calls.state.value?.usesMicrophone == true)) != null
        // Este pedido chegou (e o serviço entrou em primeiro plano, ou o Android não deixou): um stop() que esperava
        // por ele já pode parar o serviço.
        if (intent?.action == ACTION_START) pendingStarts.decrementAndGet()
        if (!foreground) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (notifications == null) {
            // O título (o status) e o texto (a localização ligada) são um aviso só: o par vai na ordem (R23).
            notifications = scope.launch {
                combine(app.status.map { it.notificationTitle }.distinctUntilChanged(), locatingText()) { title, text ->
                    title to text
                }.distinctUntilChanged().collect { (title, text) -> notice.titleChanged(title, text) }
            }
            // O tipo da localização entra e sai com ela: o serviço volta ao primeiro plano com os tipos de agora, os
            // que a ligação deixaria ([ForegroundReentry.typesNow]): a recebida que o Atender automático vai atender
            // fica com o microfone que ele pôs.
            scope.launch {
                app.location.ui.map { it.localizando }.distinctUntilChanged().collect { locating ->
                    if (locating != enteredLocating) enterForeground(reentry.typesNow(app.calls.state.value, accepted))
                }
            }
            // Os tipos da ligação entram e saem com ela ([ForegroundReentry]).
            scope.launch {
                app.calls.state.collect { call -> reentry.onCall(call, accepted)?.let(::enterForeground) }
            }
        }
        worker.execute { connect(startId) }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()   // nenhuma notificação depois daqui
        keepAwake.close()   // o processador volta a dormir (de vez para este serviço)
        app.connection.release(this)
        app.location.stop()   // as consultas e o GPS param com o serviço
        app.chat.stop()   // o canal fecha, e a memória e os avisos do chat somem
        app.agendaDaEmpresa.parar()   // as conferências de hora em hora param; a lista fica
        worker.execute { monitor.stop() }   // na mesma thread que o ligou, depois dele
        worker.shutdown()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        current = null
        instance = null
        running = false
        super.onDestroy()
    }

    // Na thread do serviço: a conta gravada, o motor e a rede. A conta lida aqui pode ficar velha (a tela Entrar
    // grava outra logo depois): a conexão não a põe por cima de uma conta da tela Entrar, e o início do serviço
    // que vem depois do Entrar lê a nova. Cada início (a volta ao app) também renova na hora a conta que está no motor
    // com uma falha que o pjsua só repetiria mais tarde (Connection.adopt).
    private fun connect(startId: Int) {
        val account = app.store.load()
        if (account == null) {
            // Sem conta gravada (ou a senha não abre): nada a manter, e o serviço sai (se nenhum outro pedido
            // chegou depois deste).
            main.post { stopSelf(startId) }
            return
        }
        // O processador fica acordado já no registro (que a adoção pode fazer); só o serviço que parou no meio solta
        // (recusada pelo motor, a conta continua do serviço: ver KeepAwake.setAdoption).
        keepAwake.setAccount(true)
        val adoption = app.connection.adopt(this, account)
        keepAwake.setAdoption(adoption)
        if (adoption == Adoption.STOPPED) return
        if (!monitoring) {
            monitoring = true
            monitor.start(this)   // o começo já diz se há rede (Connection e KeepAwake)
        }
    }

    // O wake lock parcial da conexão, sem contagem (pegar duas vezes é pegar uma).
    private fun cpuLock(): CpuLock {
        val wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
            .apply { setReferenceCounted(false) }
        return object : CpuLock {
            // Sem prazo, de propósito: fica preso enquanto a conta está conectada (decisão 6 da spec) e sai
            // pelo KeepAwake (sem rede, numa recusa que o pjsua não repete, ou quando o serviço para).
            @SuppressLint("WakelockTimeout")
            override fun acquire() = wakeLock.acquire()

            override fun release() = wakeLock.release()
        }
    }

    // Na thread principal: entra (ou continua) em primeiro plano com o primeiro dos [types] ([foregroundTypes]: os de
    // uma ligação, do mais completo ao só specialUse, ou só os de sempre) que o Android aceitar; devolve o aceito, que
    // fica em [accepted] (null: nem o specialUse, e o serviço fica como estava).
    private fun enterForeground(types: List<Int>): Int? {
        enteredLocating = types.first() and LOCATION != 0
        // O texto vem do que o celular faz (localizando), o mesmo de [locatingText]: o início e o aviso concordam.
        val text = if (app.location.ui.value.localizando) LOCATING_TEXT else null
        val got = tryTypes(types, text)
        // O controlador vê a posição falhar e manda o semLocalizacao; aqui só o motivo, uma vez, sem posição. Um
        // microfone recusado, com a localização aceita, não entra.
        if (locationLost(types, got)) app.note("primeiro plano: o Android não deixou o tipo da localização")
        return got
    }

    private fun tryTypes(types: List<Int>, text: String?): Int? {
        for (type in types) {
            try {
                val title = app.status.value.notificationTitle
                val seq = notice.nextSeq()
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(title, text, seq), type)
                // A notificação do início chega à tela depois, pelo ActivityManager: até ela aparecer, os títulos
                // novos esperam (R23).
                notice.started(seq, title, text)
                noticeSentAt = SystemClock.uptimeMillis()
                watchNotice()
                accepted = type
                return type
            } catch (e: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException: recriado em segundo plano sem poder (Android 12+).
                Log.w(TAG, "o serviço não entrou em primeiro plano (tipos $type)", e)
            } catch (e: SecurityException) {
                // O microfone com o app em segundo plano (Android 14+), ou uma permissão que falta.
                Log.w(TAG, "o serviço não entrou em primeiro plano (tipos $type)", e)
            }
        }
        return null
    }

    // Na thread principal: os tipos da ligação já, para a recebida que o Atender automático vai atender (spec 12). true
    // se o Android deixou o microfone, ou se ele nem estava entre os tipos (sem a permissão do microfone, ou antes do
    // Android 11: a ligação fica como a atendida à mão).
    private fun enterForCall(): Boolean {
        val types = typesFor(call = true)
        val got = enterForeground(types)
        return types.first() and MICROPHONE == 0 || got != null && got and MICROPHONE != 0
    }

    // Os tipos a tentar, em ordem ([foregroundTypes]): com a ligação, phoneCall e microphone (só com a permissão do
    // microfone), depois só phoneCall; por último, os de sempre. Enquanto o celular localiza, cada opção vem antes com
    // o tipo da localização. Só na thread principal.
    private fun typesFor(call: Boolean): List<Int> {
        return foregroundTypes(
            sdk = Build.VERSION.SDK_INT,
            call = call,
            microphone = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
            location = app.location.ui.value.localizando,
        )
    }

    // O texto da notificação fixa: o aviso de que localiza, enquanto o celular localiza (null: sem texto).
    private fun locatingText(): Flow<String?> =
        app.location.ui.map { if (it.localizando) LOCATING_TEXT else null }.distinctUntilChanged()

    // Confere a tela até a notificação mandada aparecer (R23): a de um início chega pelo ActivityManager, depois do que
    // foi direto; a que não aparece em NOTICE_WAIT_MILLIS vai de novo, até NOTICE_RETRIES vezes (e o log de diagnóstico
    // anota se nem assim). Só enquanto há uma a caminho: em geral, uma ou duas conferências.
    private fun watchNotice() {
        if (noticeWatch?.isActive == true) return
        noticeWatch = scope.launch {
            val manager = getSystemService(NotificationManager::class.java)
            var retries = 0
            while (notice.waiting) {
                delay(NOTICE_CHECK_MILLIS)
                notice.shown(shownSeq(manager))
                if (!notice.waiting || SystemClock.uptimeMillis() - noticeSentAt < NOTICE_WAIT_MILLIS) continue
                if (retries++ == NOTICE_RETRIES) {
                    app.note("notificação fixa: o título \"${app.status.value.notificationTitle}\" não apareceu")
                    break
                }
                noticeSentAt = SystemClock.uptimeMillis()
                notice.timedOut()
            }
        }
    }

    // O número de ordem da notificação fixa na tela agora (null: nenhuma, ou uma sem ele).
    private fun shownSeq(manager: NotificationManager): Long? =
        manager.activeNotifications.firstOrNull { it.id == NOTIFICATION_ID && it.notification.channelId == CHANNEL_ID }
            ?.notification?.extras?.takeIf { it.containsKey(EXTRA_SEQ) }?.getLong(EXTRA_SEQ)

    // A notificação fixa com o [title], o [text] (null: sem texto) e o número de ordem [seq] (R23), nos extras.
    private fun notification(title: String, text: String?, seq: Long): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_starsonic)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addExtras(Bundle().apply { putLong(EXTRA_SEQ, seq) })
            .build()
    }

    companion object {
        /** O pedido para o serviço começar: o fim do Entrar, a abertura do app, o boot e a atualização. */
        const val ACTION_START = "br.com.starsonic.phone.action.START"

        /** O canal da notificação fixa. */
        const val CHANNEL_ID = "conexao"
        private const val CHANNEL_NAME = "Conexão"
        private const val NOTIFICATION_ID = 1
        private const val TAG = "SipService"

        /** A etiqueta do wake lock da conexão (aparece no dumpsys power; o CI confere). */
        const val WAKE_LOCK_TAG = "starsonic:conexao"

        /** O serviço está de pé (de onCreate a onDestroy). */
        @Volatile
        var running = false
            private set

        /** Quantos pedidos para começar o serviço recebeu neste processo (os testes esperam um). */
        @Volatile
        var startCommands = 0
            private set

        // A conexão do serviço de pé (de onCreate a onDestroy), para o reregister().
        @Volatile
        private var current: Connection? = null

        // O serviço de pé (de onCreate a onDestroy), para o prepareCallMicrophone(). Só na thread principal.
        private var instance: SipService? = null

        /** O texto da notificação fixa enquanto o celular localiza. */
        const val LOCATING_TEXT = "Localização ligada no expediente"

        // O tipo da localização (Android 10+; os tipos de antes não o têm, e o número só é comparado).
        @SuppressLint("InlinedApi")
        private const val LOCATION = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION

        // O tipo do microfone (Android 11+; os tipos de antes não o têm, e o número só é comparado).
        @SuppressLint("InlinedApi")
        private const val MICROPHONE = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE

        /**
         * Na thread principal: a recebida que o Atender automático vai atender já põe o serviço em primeiro plano com os
         * tipos da ligação, o microfone com eles (spec 12: com o app fechado, o Android 14+ pode não deixar). false se o
         * Android não deixou o microfone: ela continua tocando. Sem o serviço de pé, ou sem o microfone entre os tipos
         * (sem a permissão dele), true: a ligação fica como a atendida à mão.
         */
        fun prepareCallMicrophone(): Boolean = instance?.enterForCall() ?: true

        // Os pedidos de início que o Android aceitou e que ainda não chegaram ao serviço (cada um, ao chegar, põe o
        // serviço em primeiro plano).
        private val pendingStarts = AtomicInteger()
        private val mainThread = Handler(Looper.getMainLooper())

        /**
         * Inicia o serviço em primeiro plano. false se o Android não deixa agora (Android 12+, com o app em
         * segundo plano e sem uma das exceções, como a isenção de bateria ou o BOOT_COMPLETED).
         */
        fun start(context: Context): Boolean {
            pendingStarts.incrementAndGet()
            return try {
                ContextCompat.startForegroundService(context, Intent(context, SipService::class.java).setAction(ACTION_START))
                true
            } catch (e: IllegalStateException) {
                pendingStarts.decrementAndGet()
                Log.w(TAG, "o serviço não pôde começar", e)
                false
            } catch (e: SecurityException) {
                pendingStarts.decrementAndGet()
                Log.w(TAG, "o serviço não pôde começar", e)
                false
            }
        }

        /**
         * Renova agora o registro da conta do serviço, como a renovação de cada 300 s (os testes: a senha trocada no
         * servidor). false se o serviço não está de pé. Qualquer thread; o resultado chega pelo status.
         */
        fun reregister(): Boolean {
            val connection = current ?: return false
            connection.reregister()
            return true
        }

        /**
         * Para o serviço (Sair): a conta sai do motor ([Connection.release]). O Android derruba o app que para um
         * serviço iniciado com startForegroundService antes de ele entrar em primeiro plano: com um início que
         * ainda não chegou ao serviço, a parada espera ele chegar (na thread principal, por até alguns segundos).
         * Qualquer thread; volta na hora.
         */
        fun stop(context: Context) {
            stopWhenStarted(context.applicationContext, SystemClock.uptimeMillis() + STOP_WAIT_MILLIS)
        }

        private fun stopWhenStarted(context: Context, deadline: Long) {
            if (pendingStarts.get() > 0 && SystemClock.uptimeMillis() < deadline) {
                mainThread.postDelayed({ stopWhenStarted(context, deadline) }, STOP_RETRY_MILLIS)
                return
            }
            context.stopService(Intent(context, SipService::class.java))
        }

        private const val STOP_WAIT_MILLIS = 10_000L
        private const val STOP_RETRY_MILLIS = 50L

        // A conferência da notificação fixa na tela (R23): o número de ordem dela, de quanto em quanto tempo a tela é
        // conferida, quanto a mandada pode demorar a aparecer antes de ir de novo e quantas vezes vai de novo.
        private const val EXTRA_SEQ = "br.com.starsonic.phone.extra.ORDEM"
        private const val NOTICE_CHECK_MILLIS = 100L
        private const val NOTICE_WAIT_MILLIS = 3_000L
        private const val NOTICE_RETRIES = 3
    }
}
