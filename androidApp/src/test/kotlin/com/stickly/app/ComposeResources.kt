package com.stickly.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider

/**
 * В Robolectric ContentProvider ресурсов Compose не поднимается; класс internal, поэтому рефлексия.
 * Вызывать в @Before любого теста, который рисует экраны.
 */
fun initComposeResources() {
    val provider = Class.forName("org.jetbrains.compose.resources.AndroidContextProvider")
    provider.getDeclaredField("ANDROID_CONTEXT").apply { isAccessible = true }
        .set(null, ApplicationProvider.getApplicationContext<Context>())
}
