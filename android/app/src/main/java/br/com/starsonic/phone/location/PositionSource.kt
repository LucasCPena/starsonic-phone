package br.com.starsonic.phone.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import java.util.concurrent.Executor

/**
 * Uma posição do celular: [precisao] em metros e [idadeMs], há quanto tempo o celular a tirou (quando ela chegou ao
 * app).
 */
data class Fix(val lat: Double, val lon: Double, val precisao: Double, val idadeMs: Long) {
    /** Sem a posição (o texto pode ir parar num log). */
    override fun toString(): String = "Fix(idadeMs=$idadeMs)"
}

/** Um pedido de posição a caminho. */
fun interface PositionRequest {
    /** Desliga o GPS do pedido na hora: o done dele não vem mais. Depois da resposta, não faz nada. Qualquer thread. */
    fun cancel()
}

/** De onde vem a posição. */
interface PositionSource {
    /**
     * Pede a posição de agora: [done] vem uma vez, em qualquer thread, com null se não há posição (cada provedor tem o
     * tempo de [pedidosDaPosicao]: 50 s no máximo). O pedido devolvido o cancela.
     */
    fun current(done: (Fix?) -> Unit): PositionRequest
}

/** Um pedido a um provedor de posição do Android: o [provedor] e o tempo que ele tem para responder ([tempoMs]). */
internal data class PedidoAoProvedor(val provedor: String, val tempoMs: Long)

/**
 * A quem o celular pede a posição, na ordem, e quanto tempo cada um tem ([usavel]: o provedor existe e está ligado):
 * o primeiro que serve, nesta ordem, o fused (Android 12 ou mais novo), o gps e o network, com 30 s. Quando ele é o
 * gps (no Android 9 a 11, ou num 12 sem o fused) e o network também serve, o network vem depois, com 20 s, se o gps não
 * der a posição (E32): dentro de um depósito, de um prédio ou de uma garagem, o gps não acha posição, e o network acha,
 * como o fused do Android 12. Os dois juntos cabem no [Envios.PERIODO]. Sem nenhum, a lista vazia.
 */
internal fun pedidosDaPosicao(sdk: Int, usavel: (String) -> Boolean): List<PedidoAoProvedor> {
    val primeiro = listOfNotNull(
        if (sdk >= Build.VERSION_CODES.S) LocationManager.FUSED_PROVIDER else null,
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
    ).firstOrNull(usavel) ?: return emptyList()
    val pedidos = listOf(PedidoAoProvedor(primeiro, TEMPO_DO_PRIMEIRO))
    if (primeiro != LocationManager.GPS_PROVIDER || !usavel(LocationManager.NETWORK_PROVIDER)) return pedidos
    return pedidos + PedidoAoProvedor(LocationManager.NETWORK_PROVIDER, TEMPO_DO_NETWORK_DEPOIS)
}

// O tempo do primeiro provedor e o do network depois do gps: os dois juntos cabem no Envios.PERIODO.
private const val TEMPO_DO_PRIMEIRO = 30_000L
private const val TEMPO_DO_NETWORK_DEPOIS = 20_000L

/** O que o Android deixa o app usar agora para a localização. Qualquer thread. */
interface LocationAccess {
    /** A permissão da localização precisa. */
    fun precisa(): Boolean

    /** A permissão da localização o tempo todo (com o app fechado). */
    fun tempoTodo(): Boolean

    /** A localização do próprio celular está ligada. */
    fun ligadaNoCelular(): Boolean
}

/**
 * A posição pelo LocationManager do Android ([LocationManagerCompat.getCurrentLocation]), sem a biblioteca do Google
 * Play. Os provedores e o tempo de cada um vêm de [pedidosDaPosicao]: um de cada vez, até um dar a posição. Vem null
 * sem posição no tempo deles, sem provedor, sem a permissão, e com uma posição sem precisão ou com mais de
 * [Envios.POSICAO_MAIS_VELHA] ms. O pedido cancelado desliga o GPS na hora. A posição não vai a log nenhum.
 */
class AndroidPositionSource(context: Context) : PositionSource {
    private val locationManager: LocationManager? = context.getSystemService(LocationManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    override fun current(done: (Fix?) -> Unit): PositionRequest {
        val manager = locationManager
        val pedidos = try {
            manager?.let { m -> pedidosDaPosicao(Build.VERSION.SDK_INT) { usavel(m, it) } }.orEmpty()
        } catch (e: RuntimeException) {
            emptyList()
        }
        if (manager == null || pedidos.isEmpty()) {
            done(null)
            return PositionRequest {}
        }
        return Pedido(manager, pedidos, done).also { it.seguinte() }
    }

    // O provedor existe e está ligado.
    private fun usavel(manager: LocationManager, provider: String): Boolean =
        LocationManagerCompat.hasProvider(manager, provider) && manager.isProviderEnabled(provider)

    // A idade vem do relógio que não para quando o celular dorme (elapsedRealtimeNanos).
    private fun fix(location: Location): Fix? {
        if (!location.hasAccuracy()) return null
        val idadeNanos = SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
        val idadeMs = (idadeNanos / 1_000_000).coerceAtLeast(0)
        if (idadeMs > Envios.POSICAO_MAIS_VELHA) return null
        return Fix(location.latitude, location.longitude, location.accuracy.toDouble(), idadeMs)
    }

    /**
     * Um pedido de posição: os [pedidos] na ordem, um de cada vez, até um dar a posição, e o [done] uma vez só (null
     * quando a lista acaba sem posição). O tempo de cada provedor é o nosso, e não só o do Android: passado o tempo, o
     * pedido a ele é cancelado e vale como sem posição. As respostas chegam em qualquer thread; o estado fica sob a
     * [lock], e o Android é chamado fora dela.
     */
    private inner class Pedido(
        private val manager: LocationManager,
        private val pedidos: List<PedidoAoProvedor>,
        private val done: (Fix?) -> Unit,
    ) : PositionRequest {
        private val lock = Any()
        private var vez = -1                         // o pedido de agora, em [pedidos]
        private var acabou = false                   // o done já veio, ou o pedido foi cancelado
        private var sinal: CancellationSignal? = null
        private var limite: Runnable? = null

        // Pede ao provedor seguinte da lista; sem ele, a resposta é null. Quem pede confere a permissão antes
        // (LocationAccess); se ela sumiu no meio, o SecurityException vale como sem posição.
        @SuppressLint("MissingPermission")
        fun seguinte() {
            val esta: Int
            val pedido: PedidoAoProvedor?
            val esteSinal = CancellationSignal()
            synchronized(lock) {
                if (acabou) return
                esta = ++vez
                pedido = pedidos.getOrNull(esta)
                if (pedido == null) {
                    acabou = true
                } else {
                    sinal = esteSinal
                    limite = Runnable { respondeu(esta, null) }.also { main.postDelayed(it, pedido.tempoMs) }
                }
            }
            if (pedido == null) return done(null)
            try {
                LocationManagerCompat.getCurrentLocation(manager, pedido.provedor, esteSinal, DIRETO) { location ->
                    respondeu(esta, location?.let(::fix))
                }
            } catch (e: RuntimeException) {
                // SecurityException (a permissão saiu) e IllegalArgumentException (o provedor sumiu): sem posição.
                respondeu(esta, null)
            }
        }

        // O provedor da vez [esta] respondeu (null: sem posição, ou o tempo dele passou): a posição acaba o pedido, e
        // sem ela vem o provedor seguinte. A resposta de uma vez que já passou não vale.
        private fun respondeu(esta: Int, fix: Fix?) {
            val (esteSinal, esteLimite) = synchronized(lock) {
                if (acabou || esta != vez) return
                if (fix != null) acabou = true
                (sinal to limite).also {
                    sinal = null
                    limite = null
                }
            }
            esteLimite?.let(main::removeCallbacks)
            esteSinal?.cancel()   // depois da resposta, não faz nada; depois do tempo, cancela o pedido ao provedor
            if (fix != null) done(fix) else seguinte()
        }

        override fun cancel() {
            val (esteSinal, esteLimite) = synchronized(lock) {
                if (acabou) return
                acabou = true
                (sinal to limite).also {
                    sinal = null
                    limite = null
                }
            }
            esteLimite?.let(main::removeCallbacks)
            esteSinal?.cancel()
        }
    }

    private companion object {
        // A resposta do Android vem na thread dele.
        val DIRETO = Executor { it.run() }
    }
}

/**
 * As permissões e a localização do celular, pelo Android: a precisa é a ACCESS_FINE_LOCATION, e a do tempo todo é a
 * ACCESS_BACKGROUND_LOCATION. O Android 9 não separa a do tempo todo, e lá ela é a precisa. Não toca o disco.
 */
class AndroidLocationAccess(private val context: Context) : LocationAccess {
    override fun precisa(): Boolean = permitida(Manifest.permission.ACCESS_FINE_LOCATION)

    override fun tempoTodo(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            permitida(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else {
            precisa()
        }

    override fun ligadaNoCelular(): Boolean =
        context.getSystemService(LocationManager::class.java)?.let(LocationManagerCompat::isLocationEnabled) ?: false

    private fun permitida(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
