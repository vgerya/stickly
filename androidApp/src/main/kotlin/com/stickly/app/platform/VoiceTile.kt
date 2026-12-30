package com.stickly.app.platform

import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.TileService
import com.stickly.ui.DeepLink
import com.stickly.ui.NewDraft

/** Плитка в шторке: сказать напоминание, не ища приложение. */
class VoiceTile : TileService() {
    @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val intent = Intents.activityIntent(this, DeepLink.New(draft = NewDraft(listen = true)))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 2, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else startActivityAndCollapse(intent)
    }
}
