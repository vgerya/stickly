package com.stickly.app.place

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.PointF
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.util.Log
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.stickly.app.R
import com.stickly.core.model.GeoPoint
import com.stickly.ui.place.CameraState
import com.stickly.ui.theme.SticklyTheme
import java.util.Locale
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.log.Logger
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer

private const val STYLES = "https://tiles.openfreemap.org/styles/"
private val STYLE_TIMEOUT = 15.seconds

@Composable
internal fun PlaceMap(camera: CameraState, modifier: Modifier) {
    val context = LocalContext.current
    val dark = SticklyTheme.colors.isDark
    val background = MaterialTheme.colorScheme.background.toArgb()
    val scope = rememberCoroutineScope()
    val holder = remember(context, camera) {
        if (startMapLibre(context)) MapHolder(context, camera, scope, background) else null
    }
    if (holder == null) {
        LaunchedEffect(camera) { camera.failed = true }
        Box(modifier)
        return
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(holder, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> holder.lifecycle.moveTo(event.targetState) }
        lifecycle.addObserver(observer) // сам догонит до текущего состояния
        onDispose { lifecycle.removeObserver(observer) }
    }
    DisposableEffect(holder) {
        holder.open()
        onDispose { holder.close() }
    }
    LaunchedEffect(holder, dark) { holder.show(dark) }
    LaunchedEffect(holder) { snapshotFlow { camera.command }.collect { holder.follow() } }

    Box(modifier) {
        AndroidView({ holder.view }, Modifier.fillMaxSize())
        Attribution(Modifier.align(Alignment.BottomStart))
    }
}

/** Условие OpenStreetMap и OpenFreeMap: видна всегда, нажатие ведёт на описание прав. */
@Composable
private fun Attribution(modifier: Modifier) {
    val context = LocalContext.current
    Text(
        stringResource(R.string.map_attribution),
        modifier.padding(6.dp).clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.8f))
            .clickable {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/copyright"))
                runCatching { context.startActivity(intent) }
            }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** false — карты на этом устройстве не будет: нет библиотеки под процессор или нужной графики. */
private fun startMapLibre(context: Context): Boolean = try {
    val app = context.applicationContext
    val graphics = app.getSystemService(ActivityManager::class.java).deviceConfigurationInfo.reqGlEsVersion
    check(graphics >= GLES_3) { "нужен OpenGL ES 3" }
    MapLibre.getInstance(app)
    // В адресах тайлов видно, куда смотрит пользователь.
    HttpRequestUtil.setLogEnabled(false)
    HttpRequestUtil.setPrintRequestUrlOnFailure(false)
    val debuggable = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    Logger.setVerbosity(if (debuggable) Logger.WARN else Logger.NONE)
    true
} catch (e: Throwable) { // UnsatisfiedLinkError — тоже повод обойтись без карты, а не упасть
    Log.w("Stickly", "Карта недоступна: ${e.javaClass.simpleName}")
    false
}

private const val GLES_3 = 0x30000

/** Шаги жизненного цикла MapView. */
internal interface MapSteps {
    fun create(); fun start(); fun resume(); fun pause(); fun stop(); fun destroy()
}

/** Проводит карту по всем промежуточным шагам в верном порядке; после destroy ничего не делает. */
internal class MapLifecycle(private val steps: MapSteps) {
    private var state = Lifecycle.State.INITIALIZED

    fun moveTo(target: Lifecycle.State) {
        if (state == Lifecycle.State.DESTROYED) return
        // Ещё не созданной карте закрываться незачем, но больше она не откроется.
        if (target == Lifecycle.State.DESTROYED && state == Lifecycle.State.INITIALIZED) { state = target; return }
        while (state < target) up()
        if (target != Lifecycle.State.INITIALIZED) while (state > target) down()
    }

    private fun up() = when (state) {
        Lifecycle.State.INITIALIZED -> { steps.create(); state = Lifecycle.State.CREATED }
        Lifecycle.State.CREATED -> { steps.start(); state = Lifecycle.State.STARTED }
        else -> { steps.resume(); state = Lifecycle.State.RESUMED }
    }

    private fun down() = when (state) {
        Lifecycle.State.RESUMED -> { steps.pause(); state = Lifecycle.State.STARTED }
        Lifecycle.State.STARTED -> { steps.stop(); state = Lifecycle.State.CREATED }
        else -> { steps.destroy(); state = Lifecycle.State.DESTROYED }
    }
}

private class MapHolder(private val context: Context, private val camera: CameraState, scope: CoroutineScope, background: Int) {
    // TextureView: в отличие от SurfaceView двигается и растворяется вместе с экраном Compose.
    val view = MapView(
        context,
        MapLibreMapOptions.createFromAttributes(context).textureMode(true).foregroundLoadColor(background)
            .logoEnabled(false).attributionEnabled(false).compassEnabled(false).tiltGesturesEnabled(false),
    ).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }

    val lifecycle = MapLifecycle(object : MapSteps {
        override fun create() = view.onCreate(null)
        override fun start() = view.onStart()
        override fun resume() = view.onResume()
        override fun pause() = view.onPause()
        override fun stop() = view.onStop()
        override fun destroy() = view.onDestroy()
    })
    private val sync = CameraSync(camera, scope)
    private var map by mutableStateOf<MapLibreMap?>(null)
    private var closed = false
    private var dark: Boolean? = null
    private var loads by mutableStateOf(0)
    private var loaded = false
    private var followed = -1

    private val memory = object : ComponentCallbacks2 {
        override fun onConfigurationChanged(newConfig: Configuration) = Unit
        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = view.onLowMemory()
        override fun onTrimMemory(level: Int) = Unit
    }
    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { view.post { if (!closed && !loaded && dark != null) loads++ } }
    }

    fun open() {
        context.registerComponentCallbacks(memory)
        // Слушатель сети — удобство, а не необходимость: у системы бывает и предел на их число.
        runCatching { connectivity()?.registerDefaultNetworkCallback(network) }
        view.addOnDidFailLoadingMapListener { if (!closed && !loaded) camera.failed = true }
        view.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            // Клавиатура поменяла высоту: под булавкой должна остаться та же точка.
            if (or > ol && ob > ot && (r - l != or - ol || b - t != ob - ot) && !camera.moving) view.post { if (!camera.moving) jump() }
        }
        view.getMapAsync { ready ->
            if (closed) return@getMapAsync
            ready.uiSettings.apply {
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = false
                isCompassEnabled = false
            }
            ready.setMinZoomPreference(1.0)
            ready.setMaxZoomPreference(20.0)
            ready.addOnCameraMoveStartedListener {
                sync.moveStarted(it == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE)
            }
            val position = { ready.center() to ready.cameraPosition.zoom }
            var width = 0; var height = 0
            ready.addOnCameraMoveListener { sync.moved(ready.center(), ready.cameraPosition.zoom) }
            ready.addOnCameraIdleListener { width = view.width; height = view.height; sync.idle(position) }
            // Новый размер (клавиатура, поворот) тоже двигает камеру; точку тогда вернёт jump().
            val late = { if (!closed && view.width == width && view.height == height) sync.changed(position) }
            view.addOnCameraIsChangingListener { late() }
            view.addOnCameraDidChangeListener { late() }
            map = ready
            followed = camera.command
            jump()
        }
    }

    fun close() {
        closed = true
        context.unregisterComponentCallbacks(memory)
        runCatching { connectivity()?.unregisterNetworkCallback(network) }
        lifecycle.moveTo(Lifecycle.State.DESTROYED)
    }

    /** Грузит стиль; не вышло — сообщает экрану и пробует снова сам, при появлении сети — сразу. */
    suspend fun show(dark: Boolean) {
        this.dark = dark
        loaded = false
        snapshotFlow { map to loads }.collectLatest { (ready, _) ->
            if (ready == null) return@collectLatest
            var pause = STYLE_TIMEOUT
            while (!closed && !loaded) {
                ready.setStyle(STYLES + if (dark) "dark" else "liberty") { style ->
                    if (closed || this.dark != dark) return@setStyle
                    loaded = true
                    camera.failed = false
                    localize(style, Locale.getDefault().language)
                }
                delay(pause)
                if (!loaded) camera.failed = true
                pause = (pause * 2).coerceAtMost(60.seconds)
            }
        }
    }

    /** Едет к [CameraState.center] после moveTo. */
    fun follow() {
        val ready = map ?: return // карта ещё создаётся и сразу откроется в нужной точке
        if (followed == camera.command) return
        followed = camera.command
        val number = sync.commandStarted()
        ready.animateCamera(target(), MOVE_MS, object : MapLibreMap.CancelableCallback {
            override fun onCancel() = sync.commandEnded(number)
            override fun onFinish() = sync.commandEnded(number)
        })
    }

    private fun jump() {
        val ready = map?.takeIf { !closed } ?: return
        val number = sync.commandStarted()
        ready.moveCamera(target(), object : MapLibreMap.CancelableCallback {
            override fun onCancel() = sync.commandEnded(number)
            override fun onFinish() = sync.commandEnded(number)
        })
    }

    private fun target() = CameraUpdateFactory.newLatLngZoom(LatLng(camera.center.lat, camera.center.lon), camera.zoom)

    /** Точка под булавкой. Спрашиваем проекцию: cameraPosition отдаёт запомненное значение и после броска отстаёт. */
    private fun MapLibreMap.center(): GeoPoint {
        val target = (if (closed || view.width == 0 || view.height == 0) null
            else projection.fromScreenLocation(PointF(view.width / 2f, view.height / 2f))) ?: return camera.center
        return GeoPoint(target.latitude, wrapLongitude(target.longitude))
    }

    private fun connectivity() = context.getSystemService(ConnectivityManager::class.java)

    private companion object { const val MOVE_MS = 700 }
}

/** Карта прокручивается по кругу, а долгота у места одна. */
internal fun wrapLongitude(lon: Double): Double = if (lon in -180.0..180.0) lon else ((lon + 180.0) % 360.0 + 360.0) % 360.0 - 180.0

/**
 * Стиль подписывает всё латиницей. Меняем на язык устройства, потом местное название, потом латиницу;
 * номера дорог и домов (поля без name) не трогаем.
 */
private fun localize(style: Style, language: String) {
    val text = Expression.coalesce(Expression.get("name:$language"), Expression.get("name"), Expression.get("name:latin"))
    for (layer in style.layers) {
        if (layer !is SymbolLayer) continue
        runCatching {
            val field = layer.textField
            val source = if (field.isExpression) field.expression.toString() else field.value.toString()
            if ("name" in source) layer.setProperties(PropertyFactory.textField(text))
        }
    }
}
