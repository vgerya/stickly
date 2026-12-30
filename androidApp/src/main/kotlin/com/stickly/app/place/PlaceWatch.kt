package com.stickly.app.place

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailabilityLight
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.stickly.app.AppGraph
import com.stickly.app.receiver.GraphReceiver
import com.stickly.core.model.PlaceTrigger
import com.stickly.core.model.Reminder

/**
 * Геозоны служб Google: следит за ними сама система, координаты приложению не приходят — только «вошёл» или «вышел».
 * После перезагрузки система геозоны забывает, поэтому в памяти хранится и номер загрузки.
 */
class PlaceWatch(private val context: Context) {
    private val prefs by lazy { context.createDeviceProtectedStorageContext().getSharedPreferences("stickly_places", Context.MODE_PRIVATE) }

    val supported: Boolean by lazy {
        runCatching { GoogleApiAvailabilityLight.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS }.getOrDefault(false)
    }

    fun allowed(): Boolean = granted(Manifest.permission.ACCESS_FINE_LOCATION) &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION))

    private fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Привести геозоны в соответствие со списком ждущих. Дёшево, если ничего не изменилось. */
    @SuppressLint("MissingPermission")
    fun update(waiting: List<Reminder>) {
        val wanted = waiting.take(LIMIT).associate { r ->
            val point = r.place!!.point!!
            "${r.id}" to "${r.placeTrigger!!.name}|${point.lat}|${point.lon}"
        }
        if (wanted.isEmpty() && prefs.all.isEmpty()) return
        if (!allowed() || !supported) { if (prefs.all.isNotEmpty()) prefs.edit(commit = true) { clear() }; return }
        val boot = android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, 0).toString()
        val known = if (prefs.getString(BOOT, null) == boot) prefs.all.filterKeys { it != BOOT } else emptyMap()
        if (known == wanted) return
        val client = LocationServices.getGeofencingClient(context)
        (known.keys - wanted.keys).toList().takeIf { it.isNotEmpty() }?.let(client::removeGeofences)
        val fresh = wanted.filter { known[it.key] != it.value }
        fun remember() = prefs.edit(commit = true) { clear(); putString(BOOT, boot); wanted.forEach { putString(it.key, it.value) } }
        if (fresh.isEmpty()) { remember(); return }
        val request = GeofencingRequest.Builder()
            // Уже стоим в этом месте: «когда приду» значит в следующий раз.
            .setInitialTrigger(0)
            .addGeofences(fresh.map { (id, value) -> geofence(id, value) }).build()
        client.addGeofences(request, operation())
            .addOnSuccessListener { remember() }
            .addOnFailureListener { Log.w("Stickly", "Геозоны не поставлены: ${it.javaClass.simpleName} ${it.message}") }
    }

    private fun geofence(id: String, value: String): Geofence {
        val (trigger, lat, lon) = value.split('|')
        val kind = if (trigger == PlaceTrigger.ARRIVE.name) Geofence.GEOFENCE_TRANSITION_ENTER else Geofence.GEOFENCE_TRANSITION_EXIT
        return Geofence.Builder().setRequestId(id).setCircularRegion(lat.toDouble(), lon.toDouble(), RADIUS_M)
            .setExpirationDuration(Geofence.NEVER_EXPIRE).setTransitionTypes(kind).setNotificationResponsiveness(60_000).build()
    }

    /** Изменяемый: сведения о событии вписывают службы Google. Компонент задан явно и закрыт для других. */
    private fun operation(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, PlaceReceiver::class.java).setAction(ACTION).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
    )

    companion object {
        const val RADIUS_M = 150f
        private const val LIMIT = 90 // у служб Google предел — 100 на приложение
        private const val ACTION = "com.stickly.app.action.PLACE"
        private const val BOOT = "boot"
    }
}

/** «Вошёл» или «вышел». */
class PlaceReceiver : GraphReceiver() {
    override suspend fun AppGraph.handle(intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent)?.takeIf { !it.hasError() } ?: return service.resync()
        val ids = event.triggeringGeofences.orEmpty().mapNotNull { it.requestId.toLongOrNull() }
        val trigger = if (event.geofenceTransition == Geofence.GEOFENCE_TRANSITION_EXIT) PlaceTrigger.LEAVE else PlaceTrigger.ARRIVE
        service.reachPlace(ids, trigger)
    }
}
