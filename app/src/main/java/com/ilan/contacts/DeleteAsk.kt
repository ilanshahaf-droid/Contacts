package com.ilan.contacts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * A contact deleted on the web is not deleted here until you confirm on the phone: a notification asks
 * "delete X?" with מחק / השאר. Keeping it sends the contact back to the web on the next sync.
 */
object DeleteAsk {
    private const val CH = "web_delete"

    fun ask(c: Context, ct: Contact): Boolean {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return false
        nm.createNotificationChannel(NotificationChannel(CH, "מחיקת איש קשר מהאתר", NotificationManager.IMPORTANCE_HIGH))
        val id = 40_000 + (ct.lookup.hashCode() and 0xffff)
        fun pi(action: String, code: Int) = PendingIntent.getBroadcast(c, id * 2 + code,
            Intent(c, DeleteAskReceiver::class.java).setAction(action).putExtra("lookup", ct.lookup).putExtra("id", ct.id).putExtra("nid", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, CH).setSmallIcon(R.drawable.ic_person)
            .setContentTitle("למחוק את \"${ct.name}\"?")
            .setContentText("ביקשת באתר למחוק את איש הקשר. הוא יימחק רק אם תאשר כאן.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("ביקשת באתר המחשב למחוק את \"${ct.name}\" מאנשי הקשר. הוא יימחק מהטלפון רק אם תאשר כאן. אם לא ביקשת — לחץ \"השאר\"."))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(false).setOngoing(false)
            .addAction(0, "מחק", pi("com.ilan.contacts.DEL_YES", 0))
            .addAction(0, "השאר", pi("com.ilan.contacts.DEL_NO", 1))
            .build()
        if (!has(c, Manifest.permission.POST_NOTIFICATIONS) && android.os.Build.VERSION.SDK_INT >= 33) return false
        return runCatching { NotificationManagerCompat.from(c).notify(id, n); true }.getOrDefault(false)
    }
}

class DeleteAskReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val app = ctx.applicationContext
        val lookup = i.getStringExtra("lookup").orEmpty(); val nid = i.getIntExtra("nid", 0)
        NotificationManagerCompat.from(app).cancel(nid)
        Store.init(app)
        val pr = goAsync()
        Thread {
            try {
                val ct = ContactsRepo.load(app).firstOrNull { it.lookup == lookup }
                if (i.action == "com.ilan.contacts.DEL_YES" && ct != null && WebEdits.delete(app, ct)) {
                    mainHandler.post { runCatching { Repo.refresh(app) }; toast(app, "\"${ct.name}\" נמחק") }
                } else CloudSync.resend(app, lookup)     // kept (or the delete failed): back on the web
            } catch (_: Throwable) { } finally { pr.finish() }
        }.start()
    }
}
