package com.ilan.contacts

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews

private fun openIntent(ctx: Context, action: String) = Intent(ctx, MainActivity::class.java).setAction(action)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

private fun openPending(ctx: Context, action: String, code: Int) =
    PendingIntent.getActivity(ctx, code, openIntent(ctx, action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

/** Quick Settings tile (pull down the notification shade): opens the voice command */
class VoiceTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply { state = Tile.STATE_INACTIVE; label = "פקודה קולית"; updateTile() }
    }

    override fun onClick() {
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(openPending(this, "com.ilan.contacts.VOICE", 10))
        else @Suppress("DEPRECATION") startActivityAndCollapse(openIntent(this, "com.ilan.contacts.VOICE"))
    }
}

/** Home-screen widget: mic (voice command) + keypad */
class VoiceWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) {
            val v = RemoteViews(ctx.packageName, R.layout.widget_voice)
            v.setOnClickPendingIntent(R.id.w_voice, openPending(ctx, "com.ilan.contacts.VOICE", 11))
            v.setOnClickPendingIntent(R.id.w_keypad, openPending(ctx, "com.ilan.contacts.KEYPAD", 12))
            mgr.updateAppWidget(id, v)
        }
    }
}
