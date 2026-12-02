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
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Uma posição do celular: [precisao] em metros e [idadeMs], há quanto tempo o celular a tirou (quando ela chegou ao
 * app).
 */
data class Fix(val lat: Double, val lon: Double, val precisao: Double, val idadeMs: Long) {
    /** Sem a posição (o texto pode ir parar num log). */
    override fun toString(): String = "Fix(idadeMs=$idadeMs)"
}

/** De onde vem a posição. */
interface PositionSource {
    /** Pede a posição de agora: [done] vem uma vez, em qualquer thread, com null se não há posição em 30 s. */
    fun current(done: (Fix?) -> Unit)
}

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
 * Play. O provedor é o primeiro que existe e está ligado, nesta ordem: o fused (Android 12 ou mais novo), o gps e o
 * network. Vem null sem posição em 30 s, sem provedor, sem a permissão, e com uma posição sem precisão ou com mais de
 * [Envios.POSICAO_MAIS_VELHA] ms. A posição não vai a log nenhum.
 */
class AndroidPositionSource(context: Context) : PositionSource {
    private val locationManager: LocationManager? = context.getSystemService(LocationManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    // Quem pede confere a permissão antes (LocationAccess); se ela sumiu no meio, o SecurityException vira null.
    @SuppressLint("MissingPermission")
    override fun current(done: (Fix?) -> Unit) {
        val answered = AtomicBoolean(false)
        fun answer(fix: Fix?) {
            if (answered.compareAndSet(false, true)) done(fix)
        }
        val cancel = CancellationSignal()
        // O tempo do pedido é o nosso, e não só o do Android: depois de 30 s, null, e o pedido é cancelado.
        val timeout = Runnable {
            cancel.cancel()
            answer(null)
        }
        try {
            val manager = locationManager
            val provider = manager?.let(::provider)
            if (manager == null || provider == null) {
                answer(null)
                return
            }
            main.postDelayed(timeout, TEMPO_DO_PEDIDO)
            LocationManagerCompat.getCurrentLocation(manager, provider, cancel, Executor { it.run() }) { location ->
                main.removeCallbacks(timeout)
                answer(location?.let(::fix))
            }
        } catch (e: RuntimeException) {
            // SecurityException (a permissão saiu) e IllegalArgumentException (o provedor sumiu): sem posição.
            main.removeCallbacks(timeout)
            answer(null)
        }
    }

    private fun provider(manager: LocationManager): String? =
        listOfNotNull(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LocationManager.FUSED_PROVIDER else null,
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
        ).firstOrNull { LocationManagerCompat.hasProvider(manager, it) && manager.isProviderEnabled(it) }

    // A idade vem do relógio que não para quando o celular dorme (elapsedRealtimeNanos).
    private fun fix(location: Location): Fix? {
        if (!location.hasAccuracy()) return null
        val idadeNanos = SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
        val idadeMs = (idadeNanos / 1_000_000).coerceAtLeast(0)
        if (idadeMs > Envios.POSICAO_MAIS_VELHA) return null
        return Fix(location.latitude, location.longitude, location.accuracy.toDouble(), idadeMs)
    }

    private companion object {
        const val TEMPO_DO_PEDIDO = 30_000L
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
