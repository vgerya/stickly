package com.stickly.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import com.stickly.app.platform.ActivityGate
import com.stickly.app.platform.Intents
import com.stickly.app.platform.SharedContent
import com.stickly.ui.photo.MAX_PHOTOS
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.stickly.ui.DeepLink
import com.stickly.ui.SticklyApp

class MainActivity : ComponentActivity() {
    private val app get() = application as SticklyApplication

    /** Ещё не обработанная ссылка. */
    internal var deepLink by mutableStateOf<DeepLink?>(null)
        private set

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) app.resync() }

    private val location =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { app.locationPermission.onAnswer() }

    private val sound = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { app.sounds.onAnswer(it.data) }

    private val screen = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        app.gate.onAnswer(ActivityGate.Answer(it.resultCode, it.data))
    }

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { app.gate.onPermission() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // При пересоздании исходный intent уже отработал; восстанавливаем только недообработанную ссылку.
        deepLink = when {
            savedInstanceState != null ->
                @Suppress("DEPRECATION")
                Intents.deepLink(savedInstanceState.getParcelable(STATE_LINK) as Intent?)
            intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0 -> null
            else -> Intents.deepLink(intent)
        }
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) receive(intent)
        app.locationPermission.attach(this) { location.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
        app.sounds.attach(this) { sound.launch(it) }
        app.gate.attach(this, { screen.launch(it) }, { permissions.launch(it) })
        val bridge = AndroidPlatformBridge(this, ::requestNotifications)
        setContent {
            SticklyApp(app.graph.service, bridge, deepLink, onDeepLinkHandled = ::consumeDeepLink)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Intents.deepLink(intent)?.let { deepLink = it }
        receive(intent)
    }

    /** «Поделиться». Копируем в области приложения: доступ к чужим фото живёт, пока жив процесс. */
    private fun receive(intent: Intent) {
        val shared = SharedContent.of(intent, packageName) ?: return
        lifecycleScope.launch {
            val names = withContext(app.scope.coroutineContext) { app.photos.import(shared.pictures.take(MAX_PHOTOS)) }
            deepLink = DeepLink.New(draft = shared.draft(names.orEmpty()))
        }
    }

    override fun onStart() {
        super.onStart()
        app.resync()
        app.refresh()
    }

    override fun onDestroy() {
        app.locationPermission.detach(this, forever = isFinishing)
        app.gate.detach(this, forever = isFinishing)
        app.sounds.detach(this, forever = isFinishing)
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        deepLink?.let { outState.putParcelable(STATE_LINK, Intents.activityIntent(this, it)) }
    }

    internal fun consumeDeepLink() {
        deepLink = null
    }

    /** false — системный диалог не нужен или больше не показывается, остаются только настройки. */
    internal fun requestNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return false
        if (askedBefore() && !shouldShowRequestPermissionRationale(permission)) return false
        prefs().edit { putBoolean(KEY_ASKED, true) }
        notificationPermission.launch(permission)
        return true
    }

    private fun askedBefore() = prefs().getBoolean(KEY_ASKED, false)

    private fun prefs() = getSharedPreferences("stickly_ui", MODE_PRIVATE)

    private companion object {
        const val STATE_LINK = "stickly.deepLink"
        const val KEY_ASKED = "notifications_asked"
    }
}
