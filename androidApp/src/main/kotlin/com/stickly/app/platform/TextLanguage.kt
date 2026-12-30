package com.stickly.app.platform

import android.content.Context
import com.stickly.app.R
import java.util.Locale

/**
 * Язык, на котором приложение сейчас говорит. Не язык телефона: на немецком телефоне тексты английские,
 * и даты рядом с ними должны быть английскими.
 */
internal val Context.textLocale: Locale get() = Locale.forLanguageTag(getString(R.string.text_language))
