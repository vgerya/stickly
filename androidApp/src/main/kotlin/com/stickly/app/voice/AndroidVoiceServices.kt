package com.stickly.app.voice

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import com.stickly.app.R
import com.stickly.app.platform.ActivityGate
import com.stickly.app.platform.textLocale
import com.stickly.ui.voice.VoiceServices

class AndroidVoiceServices(private val context: Context, private val gate: ActivityGate) : VoiceServices {
    override val available: Boolean by lazy {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(context.packageManager) != null
    }

    override suspend fun listen(): String? {
        val answer = gate.open(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, context.textLocale.toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.voice_prompt)),
        )
        if (answer?.code != Activity.RESULT_OK) return null
        return answer.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()?.ifEmpty { null }
    }
}
