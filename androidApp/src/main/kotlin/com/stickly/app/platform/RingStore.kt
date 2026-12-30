package com.stickly.app.platform

import android.content.Context
import com.stickly.core.shade.RingState
import androidx.core.content.edit
import kotlin.time.Instant
import kotlinx.datetime.LocalDateTime

/** Хранилище [RingState] в device-protected storage: доступно и до первой разблокировки. */
class RingStore(context: Context) {
    private val prefs by lazy {
        context.createDeviceProtectedStorageContext().getSharedPreferences("stickly_rings", Context.MODE_PRIVATE)
    }

    fun load(): Map<Long, RingState> = prefs.all.mapNotNull { (key, value) ->
        val id = key.toLongOrNull() ?: return@mapNotNull null
        decode(value as? String ?: return@mapNotNull null)?.let { id to it }
    }.toMap()

    /** Синхронно: процесс приёмника могут убить сразу после возврата. */
    fun save(old: Map<Long, RingState>, new: Map<Long, RingState>) {
        if (old == new) return
        prefs.edit(commit = true) {
            (old.keys - new.keys).forEach { remove(it.toString()) }
            new.forEach { (id, state) -> if (old[id] != state) putString(id.toString(), encode(state)) }
        }
    }

    private fun encode(s: RingState) = listOf(
        s.occurrence.toString(), s.snoozedUntil?.toString().orEmpty(), if (s.pinned) "1" else "0",
        if (s.eventPassed) "1" else "0",
        s.missingSince?.toString().orEmpty(), s.schedule,
    ).joinToString("|") + (s.rangAt?.let { "|$it" } ?: "")

    private fun decode(raw: String): RingState? = runCatching {
        val p = raw.split("|") // в расписании черты не бывает
        RingState(
            occurrence = LocalDateTime.parse(p[0]),
            snoozedUntil = p[1].ifEmpty { null }?.let(Instant::parse),
            pinned = p[2] == "1",
            eventPassed = p[3] == "1",
            missingSince = p[4].ifEmpty { null }?.let(Instant::parse),
            schedule = p[5],
            rangAt = p.getOrNull(6)?.let(Instant::parse),
        )
    }.getOrNull()
}
