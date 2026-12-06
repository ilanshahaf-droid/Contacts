package com.ilan.contacts

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * WhatsApp voice / video calls, shown in our call log.
 * WhatsApp doesn't write to the phone's call log and has no API, so the calls are rebuilt from its notifications:
 * ringing (incoming) or "calling…" (outgoing) -> ongoing with a timer (answered) -> removed (ended); or a "missed call" notification.
 * Kept in our own file only, never in the phone's call log. Off unless turned on in settings.
 */
object WaCalls {
    val PKGS = setOf("com.whatsapp", "com.whatsapp.w4b")
    private const val FILE = "wa_calls.json"
    private const val MAX = 1500
    private val lock = Any()

    fun granted(c: Context) = NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName)
    fun rebind(c: Context) = runCatching { NotificationListenerService.requestRebind(ComponentName(c, WaListener::class.java)) }

    private fun read(c: Context): JSONArray = runCatching { JSONArray(File(c.filesDir, FILE).readText()) }.getOrDefault(JSONArray())

    /** type: CallLog.Calls.INCOMING_TYPE / OUTGOING_TYPE / MISSED_TYPE; video: 2 = video call, 1 = voice */
    fun add(c: Context, at: Long, type: Int, durSec: Long, video: Boolean, title: String) {
        val app = c.applicationContext
        val number = numberFor(app, title)
        synchronized(lock) {
            val a = read(app)
            for (i in 0 until a.length()) {      // same call seen twice (a notification posted again)
                val o = a.getJSONObject(i)
                if (o.optString("t") == title && o.optInt("type") == type && kotlin.math.abs(o.optLong("at") - at) < 90_000) return
            }
            a.put(JSONObject().put("at", at).put("type", type).put("dur", durSec).put("v", if (video) 2 else 1).put("t", title).put("n", number))
            val keep = JSONArray(); val from = maxOf(0, a.length() - MAX)
            for (i in from until a.length()) keep.put(a.get(i))
            runCatching { File(app.filesDir, FILE).writeText(keep.toString()) }
        }
        mainHandler.post { runCatching { Repo.refresh(app) } }
        Thread { runCatching { Bridge.callsChanged(app) } }.start()
        runCatching { CloudSync.soon(app) }
    }

    fun load(c: Context): List<Call> {
        if (!Store.settings.waCalls) return emptyList()
        val a = synchronized(lock) { read(c) }
        val out = ArrayList<Call>(a.length())
        val ids = HashSet<Long>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val at = o.optLong("at"); val num = o.optString("n")
            var id = -at; while (!ids.add(id)) id--          // negative ids: never clash with the phone's call log
            out += Call(id, num, norm(num), o.optString("t").ifBlank { null }, o.optInt("type"), at, o.optLong("dur"), o.optInt("v", 1))
        }
        return out
    }

    /** WhatsApp shows the name as saved in the phone's contacts, or the number when it isn't saved */
    private fun numberFor(c: Context, title: String): String {
        val digits = title.filter { it.isDigit() }
        if (digits.length >= 7 && title.none { it.isLetter() }) return title.trim()
        if (!has(c, android.Manifest.permission.READ_CONTACTS)) return ""
        return runCatching {
            c.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} = ?", arrayOf(title.trim()), null)?.use { cur ->
                var best = ""; var score = -1
                while (cur.moveToNext()) {
                    val n = cur.getString(0) ?: continue
                    val s = (if (cur.getInt(2) == 1) 4 else 0) + (if (cur.getInt(1) == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE) 2 else 0) +
                        (if (norm(n).startsWith("5")) 1 else 0)
                    if (s > score) { score = s; best = n }
                }
                best
            } ?: ""
        }.getOrDefault("")
    }
}

fun waLabel(c: Call): String = when (c.wa) { 2 -> "וואטסאפ וידאו"; 1 -> "וואטסאפ"; else -> "" }

class WaListener : NotificationListenerService() {
    private class Session(var title: String, var video: Boolean, var incoming: Boolean, var start: Long, var connectedAt: Long = 0)

    private val sessions = HashMap<String, Session>()
    private val lastMissed = HashMap<String, Long>()       // title -> when we logged a missed call for it
    private val seenMissed = HashSet<String>()             // key|when of missed-call notifications already handled
    private val h = Handler(Looper.getMainLooper())

    private val reMissed = Regex("שלא נענ|missed", RegexOption.IGNORE_CASE)
    private val reVideo = Regex("וידאו|וידיאו|video", RegexOption.IGNORE_CASE)
    private val reOngoing = Regex("מתמשכת|פעילה|ongoing", RegexOption.IGNORE_CASE)
    private val reIncoming = Regex("נכנסת|incoming", RegexOption.IGNORE_CASE)

    override fun onCreate() { super.onCreate(); Store.init(this) }

    private fun on() = runCatching { Store.settings.waCalls }.getOrDefault(false)

    private fun titleOf(n: Notification): String {
        val ex = n.extras
        val t = (ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: ex.getCharSequence(Notification.EXTRA_TITLE))?.toString()?.trim() ?: ""
        return t.replace("‎", "").replace("‏", "").trim()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in WaCalls.PKGS || !on()) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = n.extras
        val title = titleOf(n)
        val text = listOf(ex.getCharSequence(Notification.EXTRA_TEXT), ex.getCharSequence(Notification.EXTRA_SUB_TEXT), ex.getCharSequence(Notification.EXTRA_BIG_TEXT))
            .joinToString(" ") { it?.toString() ?: "" }
        if (title.isBlank() || title.equals("WhatsApp", true) || title.equals("WhatsApp Business", true)) return
        val now = System.currentTimeMillis()
        val callType = ex.getInt("android.callType", 0)          // CallStyle: 1 incoming, 2 ongoing, 3 screening
        val isCall = n.category == Notification.CATEGORY_CALL || callType != 0
        val isMissed = n.category == Notification.CATEGORY_MISSED_CALL || (!(callType == 1 || callType == 2) && reMissed.containsMatchIn(text) && (isCall || reVideo.containsMatchIn(text) || text.contains("שיח") || text.contains("call", true)))

        if (isMissed) {
            val k = sbn.key + "|" + n.`when`
            if (!seenMissed.add(k)) return
            val last = lastMissed[title] ?: 0
            if (now - last < 5 * 60_000) return                 // already logged when the ringing stopped
            lastMissed[title] = now
            val at = n.`when`.takeIf { it in (now - 24 * 3600_000)..(now + 60_000) } ?: now
            WaCalls.add(this, at, CallLog.Calls.MISSED_TYPE, 0, reVideo.containsMatchIn(text), title)
            return
        }
        if (!isCall) return
        val chrono = ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val connected = callType == 2 || chrono || reOngoing.containsMatchIn(text)
        val ringingIn = callType == 1 || (!connected && (n.fullScreenIntent != null || reIncoming.containsMatchIn(text)))
        val s = sessions.getOrPut(sbn.key) {
            // WhatsApp sometimes replaces the ringing notification with a new one: carry the call over
            val prev = sessions.entries.firstOrNull { it.value.title == title }
            if (prev != null) { sessions.remove(prev.key); prev.value } else Session(title, false, ringingIn, now)
        }
        if (ringingIn && s.connectedAt == 0L) s.incoming = true
        if (reVideo.containsMatchIn(text)) s.video = true
        if (connected && s.connectedAt == 0L) s.connectedAt = if (chrono && n.`when` in (now - 3600_000)..(now + 5_000)) n.`when` else now
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName !in WaCalls.PKGS) return
        val s = sessions.remove(sbn.key) ?: return
        val ended = System.currentTimeMillis()
        // wait a moment: if WhatsApp just swapped the notification, the call continues under the new one
        h.postDelayed({
            val next = sessions.values.firstOrNull { it.title == s.title }
            if (next != null) {
                if (s.incoming) next.incoming = true
                next.start = minOf(next.start, s.start); next.video = next.video || s.video
                if (s.connectedAt != 0L && (next.connectedAt == 0L || s.connectedAt < next.connectedAt)) next.connectedAt = s.connectedAt
                return@postDelayed
            }
            if (!on()) return@postDelayed
            when {
                s.connectedAt != 0L -> WaCalls.add(this, s.start, if (s.incoming) CallLog.Calls.INCOMING_TYPE else CallLog.Calls.OUTGOING_TYPE,
                    ((ended - s.connectedAt) / 1000).coerceAtLeast(1), s.video, s.title)
                s.incoming -> { lastMissed[s.title] = System.currentTimeMillis(); WaCalls.add(this, s.start, CallLog.Calls.MISSED_TYPE, 0, s.video, s.title) }
                else -> WaCalls.add(this, s.start, CallLog.Calls.OUTGOING_TYPE, 0, s.video, s.title)
            }
        }, 2500)
    }
}
