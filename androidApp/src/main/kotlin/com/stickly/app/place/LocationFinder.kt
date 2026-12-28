package com.stickly.app.place

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.location.LocationManagerCompat
import com.stickly.core.model.GeoPoint
import com.stickly.ui.place.LocateResult
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Запрос приблизительной геолокации. Живёт вместе с процессом: пока открыт системный диалог, экран могут
 * пересоздать (поворот), и ответ придёт уже новой активности.
 */
class LocationPermission(private val context: Context) {
    private var owner: Any? = null
    private var launch: (() -> Unit)? = null
    private var pending: CompletableDeferred<Unit>? = null

    fun attach(owner: Any, launch: () -> Unit) {
        this.owner = owner
        this.launch = launch
    }

    /** [forever] — экран закрыли совсем, ответа не будет. */
    fun detach(owner: Any, forever: Boolean) {
        if (this.owner !== owner) return
        this.owner = null
        launch = null
        if (forever) onAnswer()
    }

    fun onAnswer() {
        pending?.complete(Unit)
        pending = null
    }

    fun isGranted(): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Вызывать на главном потоке. Второй запрос во время первого ждёт того же ответа. */
    suspend fun ensure(): Boolean {
        if (isGranted()) return true
        val answer = pending ?: CompletableDeferred<Unit>().also {
            val show = launch ?: return false
            pending = it
            show()
        }
        answer.await()
        return isGranted()
    }
}

/** Где мы, без Play Services: свежая известная точка или один запрос. */
class LocationFinder(private val context: Context, private val timeout: Duration = 10.seconds) {
    private val manager = context.getSystemService(LocationManager::class.java)

    suspend fun find(): LocateResult {
        val providers = providers()
        if (providers.isEmpty()) return LocateResult.Unavailable
        val known = providers.mapNotNull(::lastKnown).minByOrNull { it.age() }
        val found = known?.takeIf { it.age() < FRESH } ?: request(providers) ?: known?.takeIf { it.age() < USABLE }
        return found?.let { LocateResult.Here(GeoPoint(it.latitude, it.longitude)) } ?: LocateResult.Unavailable
    }

    private fun providers(): List<String> = listOfNotNull(
        LocationManager.FUSED_PROVIDER.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S },
        LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER,
    ).filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }

    /** GPS до Android 12 требует точную геолокацию, которой мы не просим: SecurityException — просто «нет». */
    @SuppressLint("MissingPermission")
    private fun lastKnown(provider: String): Location? = runCatching { manager.getLastKnownLocation(provider) }.getOrNull()

    /** Все источники сразу; побеждает первый ответ. */
    private suspend fun request(providers: List<String>): Location? = withTimeoutOrNull(timeout) {
        coroutineScope {
            val answers = Channel<Location?>(providers.size)
            providers.forEach { launch { answers.send(current(it)) } }
            var found: Location? = null
            for (i in providers.indices) {
                found = answers.receive()
                if (found != null) break
            }
            coroutineContext.cancelChildren()
            found
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun current(provider: String): Location? = suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        try {
            LocationManagerCompat.getCurrentLocation(manager, provider, signal, Runnable::run) {
                if (continuation.isActive) continuation.resume(it)
            }
        } catch (_: RuntimeException) { // нет права на этот источник или он исчез
            if (continuation.isActive) continuation.resume(null)
        }
    }

    private fun Location.age(): Duration = (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos).nanoseconds

    private companion object {
        val FRESH = 5.minutes
        val USABLE = 1.hours
    }
}
