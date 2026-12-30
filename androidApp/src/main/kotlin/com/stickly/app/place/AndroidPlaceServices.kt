package com.stickly.app.place

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.stickly.app.platform.ActivityGate
import com.stickly.core.model.GeoPoint
import com.stickly.core.model.Place
import com.stickly.ui.place.CameraState
import com.stickly.ui.place.LocateResult
import com.stickly.ui.place.PlaceServices
import com.stickly.ui.place.SearchResult
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Карта MapLibre, системный поиск адресов и геолокация. Создание ничего не запускает: библиотека карты
 * загружается, только когда [Map] впервые попадает на экран. Адреса и координаты в журнал не пишем.
 */
class AndroidPlaceServices(
    context: Context,
    private val permission: LocationPermission,
    private val geocoding: Geocoding = if (SystemGeocoding.isPresent()) SystemGeocoding(context)
    else PhotonGeocoding(userAgent(context)),
    private val finder: LocationFinder = LocationFinder(context.applicationContext),
    private val timeout: Duration = 8.seconds,
    private val watch: PlaceWatch? = null,
    private val gate: ActivityGate? = null,
) : PlaceServices {
    private val context = context.applicationContext

    override suspend fun search(query: String, near: GeoPoint?): SearchResult {
        val text = query.trim()
        if (text.isEmpty()) return SearchResult.Found(emptyList())
        return guarded { geocoding.search(text, near?.takeIf { it.isValid }) }?.let(SearchResult::Found)
            ?: SearchResult.Unavailable
    }

    override suspend fun describe(point: GeoPoint): Place? = if (!point.isValid) null else guarded { geocoding.describe(point) }

    /** null — не ответили вовремя, нет сети или служба поиска сломана. Отмену пропускаем насквозь. */
    private suspend fun <T> guarded(block: suspend () -> T?): T? = try {
        withTimeoutOrNull(timeout) { block() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e !is IOException) Log.w("Stickly", "Поиск мест: ${e.javaClass.simpleName}")
        null
    }

    override suspend fun locate(): LocateResult = withContext(Dispatchers.Main.immediate) {
        if (permission.ensure()) finder.find() else LocateResult.Denied
    }

    @Composable
    override fun Map(camera: CameraState, modifier: Modifier) = PlaceMap(camera, modifier)

    override fun openInMaps(place: Place): Boolean = GeoLinks.of(place).any { uri ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: RuntimeException) { // нет приложения или оно закрыто для нас
            false
        }
    }

    override val canWatch: Boolean get() = watch?.supported == true
    override fun watchAllowed(): Boolean = watch?.allowed() == true

    /** Сначала точная при открытом приложении, потом «Всегда»: вместе Android не разрешает. */
    override suspend fun allowWatch(): Boolean = withContext(Dispatchers.Main.immediate) {
        val gate = gate ?: return@withContext false
        gate.ask(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || gate.ask(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
    }

    override fun openPermissions() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private companion object {
        fun userAgent(context: Context): String {
            val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
            return "Stickly/${version ?: "dev"} (+https://github.com/vgerya/stickly)"
        }
    }
}
