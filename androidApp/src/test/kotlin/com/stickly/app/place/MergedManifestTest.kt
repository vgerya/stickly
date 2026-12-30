package com.stickly.app.place

import android.content.pm.PackageManager
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Слитый манифест: библиотека не должна незаметно принести разрешение, службу или работу до старта приёмников. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MergedManifestTest {
    private val app = RuntimeEnvironment.getApplication()
    private fun info(flags: Int) = app.packageManager.getPackageInfo(app.packageName, flags)

    @Test fun permissions() = assertEquals(
        listOf(
            "android.permission.ACCESS_BACKGROUND_LOCATION", "android.permission.ACCESS_COARSE_LOCATION", "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_NETWORK_STATE", "android.permission.INTERNET",
            "android.permission.POST_NOTIFICATIONS", "android.permission.READ_CALENDAR", "android.permission.RECEIVE_BOOT_COMPLETED",
            // SCHEDULE_EXACT_ALARM здесь нет: maxSdkVersion=32, а тест идёт на 35.
            "android.permission.USE_EXACT_ALARM", "android.permission.VIBRATE",
            "com.stickly.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        ),
        info(PackageManager.GET_PERMISSIONS).requestedPermissions!!.sorted(),
    )

    @Test fun providersAndServices() {
        // Выполняются до любого приёмника и задержали бы возврат уведомления.
        assertEquals(
            // SoundProvider и FileProvider при старте ничего не делают: только отдают файл по запросу системы.
            listOf("androidx.core.content.FileProvider", "androidx.startup.InitializationProvider", "com.stickly.app.platform.SoundProvider", "org.jetbrains.compose.resources.AndroidContextProvider"),
            info(PackageManager.GET_PROVIDERS).providers!!.map { it.name }.sorted(),
        )
        assertEquals(
            listOf("androidx.core.widget.RemoteViewsCompatService", "com.stickly.app.calendar.CalendarJob", "com.stickly.app.platform.VoiceTile"),
            info(PackageManager.GET_SERVICES).services.orEmpty().map { it.name }.sorted(),
        )
        val startup = app.packageManager.getProviderInfo(
            android.content.ComponentName(app, "androidx.startup.InitializationProvider"), PackageManager.GET_META_DATA,
        ).metaData.keySet().filter { "nitializer" in it }
        assertEquals(listOf("androidx.profileinstaller.ProfileInstallerInitializer"), startup)
    }

    @Test fun featuresAreOptional() =
        assertEquals(emptyList(), info(PackageManager.GET_CONFIGURATIONS).reqFeatures.orEmpty().filter { it.flags and 1 != 0 }.map { it.name })

    @Test fun cleartextIsForbidden() = assertFalse(app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC != 0)
}
