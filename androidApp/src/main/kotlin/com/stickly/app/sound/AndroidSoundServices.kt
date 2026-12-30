package com.stickly.app.sound

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Log
import com.stickly.app.platform.ReminderNotifications
import com.stickly.app.platform.SoundStore
import com.stickly.core.model.ReminderSound
import com.stickly.ui.sound.SoundPick
import com.stickly.ui.sound.SoundServices
import com.stickly.ui.sound.SoundSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Живёт вместе с процессом: пока открыт выбор мелодии, экран могут пересоздать. Вызывать на главном потоке. */
class AndroidSoundServices(private val context: Context, private val onDefaultChanged: () -> Unit) : SoundServices {
    private val store = SoundStore(context)
    private val current = MutableStateFlow(store.default)
    private var player: MediaPlayer? = null

    private var owner: Any? = null
    private var launch: ((Intent) -> Unit)? = null
    private var pending: CompletableDeferred<Intent?>? = null

    override val default: StateFlow<ReminderSound> get() = current

    override fun setDefault(sound: ReminderSound) {
        if (sound == current.value) return
        store.default = sound
        current.value = sound
        onDefaultChanged()
    }

    override val muted: Boolean
        get() = context.getSystemService(AudioManager::class.java).let {
            it.ringerMode != AudioManager.RINGER_MODE_NORMAL || it.getStreamVolume(AudioManager.STREAM_NOTIFICATION) == 0
        }

    override fun play(sound: ReminderSound) {
        stop()
        val uri = when (sound) {
            ReminderSound.Silent -> null
            // Звук канала могли сменить в настройках телефона.
            ReminderSound.Phone -> context.getSystemService(NotificationManager::class.java)
                .getNotificationChannel(ReminderNotifications.CHANNEL).let { if (it == null) Settings.System.DEFAULT_NOTIFICATION_URI else it.sound }
            else -> store.uri(sound)
        } ?: return
        val next = MediaPlayer()
        player = next
        try {
            next.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            next.setOnPreparedListener { if (player === it) it.start() }
            next.setOnCompletionListener { if (player === it) stop() }
            next.setOnErrorListener { it, _, _ -> if (player === it) stop(); true }
            next.setDataSource(context, uri)
            next.prepareAsync()
        } catch (e: Exception) { // IOException, SecurityException и сбои прошивок: прослушивание не важнее экрана
            Log.w("Stickly", "Не проиграть $uri", e)
            stop()
        }
    }

    override fun stop() {
        player?.release()
        player = null
    }

    fun attach(owner: Any, launch: (Intent) -> Unit) {
        this.owner = owner
        this.launch = launch
    }

    fun detach(owner: Any, forever: Boolean) {
        if (this.owner !== owner) return
        this.owner = null
        launch = null
        if (forever) onAnswer(null)
    }

    fun onAnswer(data: Intent?) {
        pending?.complete(data)
        pending = null
    }

    override suspend fun pick(source: SoundSource, current: ReminderSound): SoundPick {
        val show = launch ?: return SoundPick.Failed
        val answer = CompletableDeferred<Intent?>()
        pending?.complete(null)
        pending = answer
        try {
            show(intent(source, current))
        } catch (e: RuntimeException) { // нет такого экрана
            Log.w("Stickly", "Не открыть выбор мелодии", e)
            pending = null
            return SoundPick.Failed
        }
        val data = answer.await() ?: return SoundPick.Cancelled
        val uri = if (source == SoundSource.FILES) data.data ?: return SoundPick.Cancelled else {
            if (!data.hasExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)) return SoundPick.Cancelled
            @Suppress("DEPRECATION")
            data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI) as Uri? ?: return SoundPick.Picked(ReminderSound.Silent)
        }
        // «Стандартный звук»: он и дальше должен меняться вместе с настройкой телефона, поэтому не копируем.
        if (uri == Settings.System.DEFAULT_NOTIFICATION_URI) return SoundPick.Picked(ReminderSound.Phone)
        return withContext(Dispatchers.IO) { store.import(uri, title(uri, source)) }?.let(SoundPick::Picked) ?: SoundPick.Failed
    }

    private fun intent(source: SoundSource, current: ReminderSound) = when (source) {
        SoundSource.PHONE -> Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_NOTIFICATION_URI)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            .putExtra(
                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                when (current) {
                    ReminderSound.Silent -> null
                    is ReminderSound.Custom -> store.source(current)
                    else -> Settings.System.DEFAULT_NOTIFICATION_URI
                },
            )
        SoundSource.FILES -> Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
    }

    private fun title(uri: Uri, source: SoundSource): String = runCatching {
        if (source == SoundSource.PHONE) RingtoneManager.getRingtone(context, uri)?.getTitle(context)
        else context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.') else null
        }
    }.getOrNull().orEmpty()
}
