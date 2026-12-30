package com.stickly.core

import com.stickly.core.model.BuiltInSound
import com.stickly.core.model.ReminderSound
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReminderSoundTest {
    @Test fun roundTrip() {
        val all = BuiltInSound.entries.map(ReminderSound::BuiltIn) + ReminderSound.Phone + ReminderSound.Silent + ReminderSound.Custom("ab12.mp3", "a|b") + ReminderSound.Custom("ab12.ogg", "")
        for (sound in all) assertEquals(sound, ReminderSound.decode(sound.encode()))
    }

    @Test fun garbage() {
        for (bad in listOf(null, "", "built:", "built:NEW", "file:", "file:|x", "file:../x|t", "file:a/b|t", "file:..|t", "other")) assertNull(ReminderSound.decode(bad), bad)
    }
}
