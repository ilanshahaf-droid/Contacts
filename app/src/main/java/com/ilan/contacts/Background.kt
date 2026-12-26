package com.ilan.contacts

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.Telephony
import android.telecom.CallScreeningService
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.Calendar

// ====================================================================== incoming-call card

data class CallerInfo(val title: String, val spam: Boolean, val tags: List<String>, val note: String, val last: String, val meeting: String, val number: String = "")

object Caller {
    /** what we know about this number; null when there is nothing worth showing (the phone already shows the name) */
    fun build(ctx: Context, number: String): CallerInfo? {
        Store.init(ctx)
        val n = norm(number)
        val spam = Store.isSpam(n)
        var name: String? = null
        var lookup: String? = null
        if (has(ctx, Manifest.permission.READ_CONTACTS) && number.isNotBlank()) runCatching {
            ctx.contentResolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.LOOKUP_KEY), null, null, null)?.use { c ->
                if (c.moveToFirst()) { name = c.getString(0); lookup = c.getString(1) }
            }
        }
        val lk = lookup
        val tags = lk?.let { Store.tagsOf(it).toList() } ?: emptyList()
        val note = lk?.let { Store.note(it) } ?: ""
        val last = Store.lastCallNote(n)?.let { (t, txt) -> "${dayLabel(t)}: ${txt.removePrefix("🎙️ תמלול:").trim()}" } ?: ""
        val nm = name?.trim().orEmpty()
        val meeting = if (nm.length < 2) "" else CalRepo.today(ctx).firstOrNull { e ->
            e.title.contains(nm) || nm.substringBefore(' ').let { f -> f.length >= 3 && Regex("(^|[^\\p{L}])[והלבמש]?" + Regex.escape(f) + "($|[^\\p{L}])").containsMatchIn(e.title) }
        }?.let { (if (it.allDay) "היום" else hm(it.begin)) + " · " + it.title } ?: ""
        val empty = !spam && tags.isEmpty() && note.isBlank() && last.isBlank() && meeting.isBlank()
        // with quick replies on, the card is shown on every call (it carries the reply buttons)
        if (empty && !(Store.settings.quickReply && number.isNotBlank())) return null
        return CallerInfo(name ?: fmtNum(number).trim('⁦', '⁩'), spam, tags, note, last, meeting, number)
    }
}

object CardOverlay {
    const val NOTIF_ID = 7001
    private var view: View? = null

    fun show(ctx: Context, info: CallerInfo) {
        val onlyReply = !info.spam && info.tags.isEmpty() && info.note.isBlank() && info.last.isBlank() && info.meeting.isBlank()
        if (!Settings.canDrawOverlays(ctx)) { if (!onlyReply) Notifs.caller(ctx, info); return }
        hide(ctx)
        runCatching {
            val wm = ctx.getSystemService(WindowManager::class.java)
            val dm = ctx.resources.displayMetrics
            fun d(v: Int) = (v * dm.density).toInt()
            val dark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val fg = if (dark) 0xFFF3F4F6.toInt() else 0xFF111318.toInt()
            val sub = if (dark) 0xFFB0B6C0.toInt() else 0xFF5B6270.toInt()
            val root = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(d(18), d(14), d(18), d(12))
                background = GradientDrawable().apply { cornerRadius = d(26).toFloat(); setColor(if (dark) 0xF2202126.toInt() else 0xF7FFFFFF.toInt()) }
                elevation = d(10).toFloat()
            }
            fun tv(text: String, size: Float, color: Int, bold: Boolean = false, lines: Int = 3) = TextView(ctx).apply {
                this.text = text; textSize = size; setTextColor(color); maxLines = lines
                ellipsize = android.text.TextUtils.TruncateAt.END; textDirection = View.TEXT_DIRECTION_RTL
                if (bold) setTypeface(typeface, Typeface.BOLD)
                setPadding(0, d(3), 0, d(3))
            }
            root.addView(tv(info.title, 19f, fg, bold = true, lines = 1))
            if (info.spam) root.addView(tv("⚠️ המספר סומן כספאם", 15f, 0xFFE5483E.toInt(), bold = true))
            if (info.tags.isNotEmpty()) root.addView(tv("🏷️ " + info.tags.joinToString(" · "), 14f, 0xFF3D63FF.toInt(), lines = 1))
            if (info.meeting.isNotBlank()) root.addView(tv("📅 " + info.meeting, 14f, 0xFFB87306.toInt(), lines = 1))
            if (info.note.isNotBlank()) root.addView(tv(info.note, 15f, fg))
            if (info.last.isNotBlank()) root.addView(tv("📝 שיחה אחרונה — " + info.last, 14f, sub))
            if (Store.settings.quickReply && info.number.isNotBlank()) {
                // decline with a message, like the phone's own "reject with message"
                val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
                fun pill(text: String, bg: Int, color: Int) = TextView(ctx).apply {
                    this.text = text; textSize = 15f; setTextColor(color); gravity = Gravity.CENTER
                    setPadding(d(14), d(9), d(14), d(9)); textDirection = View.TEXT_DIRECTION_RTL
                    background = GradientDrawable().apply { cornerRadius = d(20).toFloat(); setColor(bg) }
                }
                val toggle = pill("💬  דחה עם הודעה", if (dark) 0xFF2E3550.toInt() else 0xFFE3E8FF.toInt(), if (dark) 0xFFB9C6FF.toInt() else 0xFF3D63FF.toInt())
                toggle.setOnClickListener { list.visibility = if (list.visibility == View.GONE) View.VISIBLE else View.GONE }
                root.addView(toggle, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = d(8) })
                val itemBg = if (dark) 0xFF2A2B31.toInt() else 0xFFF2F3F7.toInt()
                // send as: a text (through "ההודעות שלי") or WhatsApp — the last choice is remembered
                var via = Store.settings.quickVia
                val viaRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                val onBg = if (dark) 0xFF3D63FF.toInt() else 0xFF3D63FF.toInt(); val waBg = 0xFF1FA463.toInt()
                val bSms = pill("💬  הודעה", itemBg, fg); val bWa = pill("וואטסאפ", itemBg, fg)
                fun paint() {
                    (bSms.background as GradientDrawable).setColor(if (via == "sms") onBg else itemBg); bSms.setTextColor(if (via == "sms") 0xFFFFFFFF.toInt() else fg)
                    (bWa.background as GradientDrawable).setColor(if (via == "wa") waBg else itemBg); bWa.setTextColor(if (via == "wa") 0xFFFFFFFF.toInt() else fg)
                }
                fun pick(v: String) { via = v; paint(); Store.setSettings(Store.settings.copy(quickVia = v)) }
                bSms.setOnClickListener { pick("sms") }; bWa.setOnClickListener { pick("wa") }; paint()
                viaRow.addView(bSms, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = d(6) })
                viaRow.addView(bWa, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                list.addView(viaRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = d(8) })
                Store.templates().forEach { t ->
                    list.addView(pill(t, itemBg, fg).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START
                        setOnClickListener { if (via == "wa") QuickReply.whatsapp(ctx, info.number, t) else QuickReply.send(ctx, info.number, t) } },
                        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = d(6) })
                }
                list.addView(pill("✏️  הודעה אחרת…", itemBg, sub).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START
                    setOnClickListener { if (via == "wa") QuickReply.whatsapp(ctx, info.number, "") else QuickReply.compose(ctx, info.number) } },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = d(6) })
                root.addView(list)
            }
            root.addView(tv("אנשי הקשר שלי · הקש כדי להסתיר", 11f, sub, lines = 1).apply { setPadding(0, d(6), 0, 0) })
            root.setOnClickListener { hide(ctx) }
            @Suppress("DEPRECATION")
            val lp = WindowManager.LayoutParams(dm.widthPixels - d(28), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED, PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = (dm.heightPixels * 0.40).toInt()
            }
            wm.addView(root, lp)
            view = root
            mainHandler.postDelayed({ hide(ctx) }, 60_000)
        }.onFailure { Notifs.caller(ctx, info) }
    }

    fun hide(ctx: Context) {
        view?.let { v -> runCatching { ctx.getSystemService(WindowManager::class.java).removeViewImmediate(v) } }
        view = null
        runCatching { NotificationManagerCompat.from(ctx).cancel(NOTIF_ID) }
    }
}

/** ringing -> show the card; answered / ended -> hide it */
class PhoneStateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val app = ctx.applicationContext
        when (i.getStringExtra(TelephonyManager.EXTRA_STATE)) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                @Suppress("DEPRECATION") val num = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) ?: return
                Store.init(app)
                val pr = goAsync()
                Thread {
                    val info = if (Store.settings.callCard) runCatching { Caller.build(app, num) }.getOrNull() else null
                    mainHandler.post {
                        if (info != null) CardOverlay.show(app, info)
                        Announcer.announce(app, num) { pr.finish() }     // in the car: say who is calling
                    }
                }.start()
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                CardOverlay.hide(app)
                // the call ended: a moment later the call log has it -> update our missed-calls notification + icon badge
                val pr = goAsync()
                Thread { try { Thread.sleep(2500); Notifs.missed(app); Bridge.callsChanged(app); CloudSync.now(app) } catch (_: Throwable) { } finally { pr.finish() } }.start()
            }
            else -> CardOverlay.hide(app)
        }
    }
}

// ====================================================================== spam blocking

fun screeningActive(ctx: Context): Boolean = Build.VERSION.SDK_INT >= 29 &&
    runCatching { ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING) }.getOrDefault(false)

/** the phone asks us about incoming calls from numbers that are not in the contacts; spam ones are rejected */
class SpamScreeningService : CallScreeningService() {
    override fun onScreenCall(details: android.telecom.Call.Details) {
        Store.init(this)
        val num = details.handle?.schemeSpecificPart ?: ""
        val incoming = Build.VERSION.SDK_INT < 29 || details.callDirection == android.telecom.Call.Details.DIRECTION_INCOMING
        val block = incoming && Store.settings.blockSpam && Store.isSpam(norm(num))
        val r = CallResponse.Builder().apply {
            if (block) { setDisallowCall(true); setRejectCall(true); setSkipNotification(true); setSkipCallLog(false) }
        }.build()
        respondToCall(details, r)
        if (block) Notifs.blocked(this, num)
    }
}

// ====================================================================== transcript from "סדר יום"

/** the transcript of a call recording arrives here and is saved as that call's summary */
/** a call's transcript handed back by "סדר יום" (through InfoProvider.call, only from allowed apps) */
object Transcripts {
    fun save(ctx: Context, key: String, text0: String) {
        val text = text0.trim()
        if (key.isEmpty() || text.isEmpty()) return
        Store.init(ctx.applicationContext)
        val old = Store.callNoteByKey(key)
        val mark = "🎙️ תמלול:"
        val mine = old.substringBefore(mark).trim()       // what the user wrote himself stays on top
        Store.setCallNoteKey(key, if (mine.isEmpty()) "$mark\n$text" else "$mine\n\n$mark\n$text")
    }
}

// ====================================================================== last SMS

object SmsRepo {
    data class Msg(val body: String, val date: Long, val sent: Boolean)

    fun last(ctx: Context, numbers: List<String>): Msg? {
        if (!has(ctx, Manifest.permission.READ_SMS) || numbers.isEmpty()) return null
        val variants = numbers.flatMap { n ->
            val nn = norm(n)
            listOf(n, n.filter { it.isDigit() || it == '+' }, "+972$nn", "0$nn", "972$nn").filter { it.length > 2 }
        }.distinct().take(40)
        val sel = "${Telephony.Sms.ADDRESS} IN (${variants.joinToString(",") { "?" }})"
        return runCatching {
            ctx.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE),
                sel, variants.toTypedArray(), "${Telephony.Sms.DATE} DESC")?.use { c ->
                if (c.moveToFirst()) Msg(c.getString(0) ?: "", c.getLong(1), c.getInt(2) == Telephony.Sms.MESSAGE_TYPE_SENT) else null
            }
        }.getOrNull()
    }
}

// ====================================================================== notifications + daily alarms

object Notifs {
    private const val CH_CALLER = "caller"
    private const val CH_DAILY = "daily"
    private const val CH_BLOCKED = "blocked"
    private const val CH_MISSED = "missed"
    const val MISSED_ID = 7300

    private fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_CALLER, "כרטיס שיחה נכנסת", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_DAILY, "ימי הולדת ושיחות שמחכות", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_BLOCKED, "שיחות ספאם שנחסמו", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_MISSED, "שיחות שלא נענו", NotificationManager.IMPORTANCE_HIGH).apply { setShowBadge(true) })
    }

    private fun can(ctx: Context) = Build.VERSION.SDK_INT < 33 || has(ctx, Manifest.permission.POST_NOTIFICATIONS)

    fun open(ctx: Context, code: Int, action: String = Intent.ACTION_MAIN, lookup: String? = null): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (lookup != null) i.putExtra("openLookup", lookup)
        return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun post(ctx: Context, id: Int, n: android.app.Notification) { if (can(ctx)) runCatching { NotificationManagerCompat.from(ctx).notify(id, n) } }

    fun caller(ctx: Context, info: CallerInfo) {
        channels(ctx)
        val text = listOf(if (info.spam) "⚠️ סומן כספאם" else "", info.tags.joinToString(" · "), info.meeting.let { if (it.isBlank()) "" else "📅 $it" },
            info.note, info.last.let { if (it.isBlank()) "" else "📝 $it" }).filter { it.isNotBlank() }.joinToString("\n")
        post(ctx, CardOverlay.NOTIF_ID, NotificationCompat.Builder(ctx, CH_CALLER).setSmallIcon(R.drawable.ic_person)
            .setContentTitle(info.title).setContentText(text.substringBefore('\n')).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_STATUS).setTimeoutAfter(90_000).setAutoCancel(true).build())
    }

    /** our own "missed call" notification: opens this app, and its count is the badge on the app icon */
    fun missed(ctx: Context) {
        Store.init(ctx)
        channels(ctx)
        val since = maxOf(Store.missedSeenAt(), System.currentTimeMillis() - 7L * 24 * 3600_000)
        val list = CallsRepo.load(ctx).filter { it.type == android.provider.CallLog.Calls.MISSED_TYPE && it.date > since }
        if (list.isEmpty()) {
            runCatching { NotificationManagerCompat.from(ctx).cancel(MISSED_ID) }
            ctx.getSharedPreferences("store", Context.MODE_PRIVATE).edit().putInt("missedNotified", 0).apply(); return
        }
        val nameOf = HashMap<String, String>()
        fun name(c: Call) = nameOf.getOrPut(c.norm) { Caller.nameOf(ctx, c.number) ?: c.cachedName?.takeIf { it.isNotBlank() } ?: fmtNum(c.number).ifBlank { "מספר חסוי" } }
        val last = list.first()
        // sound / pop-up only when a new missed call was added, not when the same list is refreshed
        val sp = ctx.getSharedPreferences("store", Context.MODE_PRIVATE)
        val prev = if (has(ctx, Manifest.permission.POST_NOTIFICATIONS) || Build.VERSION.SDK_INT < 33) sp.getInt("missedNotified", 0) else 0
        sp.edit().putInt("missedNotified", list.size).apply()
        val title = if (list.size == 1) "שיחה שלא נענתה מ${name(last)}" else "${list.size} שיחות שלא נענו"
        val lines = list.take(8).map { "${hm(it.date)}  ${name(it)}" }
        val b = NotificationCompat.Builder(ctx, CH_MISSED).setSmallIcon(R.drawable.ic_missed).setColor(0xFFE5483E.toInt())
            .setContentTitle(title).setContentText(if (list.size == 1) hm(last.date) else list.map { name(it) }.distinct().joinToString(", "))
            .setStyle(NotificationCompat.InboxStyle().also { st -> lines.forEach { st.addLine(it) } })
            .setNumber(list.size).setWhen(last.date).setShowWhen(true).setOnlyAlertOnce(list.size <= prev)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL).setBadgeIconType(NotificationCompat.BADGE_ICON_SMALL)
            .setContentIntent(open(ctx, 400, "com.ilan.contacts.MISSED")).setAutoCancel(true)
        if (last.number.isNotBlank()) {
            val callI = Intent(if (has(ctx, Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(last.number)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            b.addAction(0, "חזור", PendingIntent.getActivity(ctx, 401, callI, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            val smsI = Intent(ctx, TemplatePickActivity::class.java).putExtra("number", last.number)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            b.addAction(0, "הודעה מהירה", PendingIntent.getActivity(ctx, 402, smsI, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        post(ctx, MISSED_ID, b.build())
    }

    /** the user looked at the calls in the app: clear our notification + badge and mark them read in the phone's call log */
    fun missedSeen(ctx: Context) {
        Store.setMissedSeen()
        runCatching { NotificationManagerCompat.from(ctx).cancel(MISSED_ID) }
        if (has(ctx, Manifest.permission.WRITE_CALL_LOG)) Thread {
            runCatching {
                ctx.contentResolver.update(android.provider.CallLog.Calls.CONTENT_URI,
                    android.content.ContentValues().apply { put(android.provider.CallLog.Calls.NEW, 0); put(android.provider.CallLog.Calls.IS_READ, 1) },
                    "${android.provider.CallLog.Calls.TYPE}=? AND (${android.provider.CallLog.Calls.NEW}=1 OR ${android.provider.CallLog.Calls.IS_READ}=0)",
                    arrayOf(android.provider.CallLog.Calls.MISSED_TYPE.toString()))
            }
        }.start()
    }

    fun blocked(ctx: Context, number: String) {
        channels(ctx)
        post(ctx, 7002, NotificationCompat.Builder(ctx, CH_BLOCKED).setSmallIcon(R.drawable.ic_missed)
            .setContentTitle("נחסמה שיחת ספאם").setContentText(fmtNum(number)).setContentIntent(open(ctx, 30))
            .setAutoCancel(true).build())
    }

    fun birthdays(ctx: Context) {
        Store.init(ctx)
        if (!Store.settings.bdayNotif) return
        channels(ctx)
        val today = ContactsRepo.load(ctx).filter { !it.noName && it.birthday.isNotBlank() && bdayNext(it.birthday)?.first == 0 }
        today.take(6).forEachIndexed { idx, c ->
            val age = bdayNext(c.birthday)?.second
            val num = c.phones.firstOrNull()?.number
            val b = NotificationCompat.Builder(ctx, CH_DAILY).setSmallIcon(R.drawable.ic_person)
                .setContentTitle("🎂 יום הולדת ל${c.name}").setContentText(if (age != null) "חוגג/ת היום $age" else "היום יום ההולדת")
                .setContentIntent(open(ctx, 100 + idx, lookup = c.lookup)).setAutoCancel(true)
            if (num != null) b.addAction(0, "ברכה בוואטסאפ", PendingIntent.getActivity(ctx, 200 + idx,
                Intent(Intent.ACTION_VIEW, Act.waUri(num, Act.greeting(c.name))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            post(ctx, 7100 + idx, b.build())
        }
    }

    fun summary(ctx: Context) {
        Store.init(ctx)
        if (!Store.settings.summaryNotif) return
        channels(ctx)
        val pend = Repo.pendingOf(CallsRepo.load(ctx))
        if (pend.isEmpty()) return
        val names = pend.take(6).map { p -> Caller.nameOf(ctx, p.number) ?: p.last.cachedName?.takeIf { it.isNotBlank() } ?: fmtNum(p.number) }
        val title = if (pend.size == 1) "שיחה אחת עוד מחכה לך" else "${pend.size} שיחות עוד מחכות לך"
        post(ctx, 7200, NotificationCompat.Builder(ctx, CH_DAILY).setSmallIcon(R.drawable.ic_missed)
            .setContentTitle(title).setContentText(names.joinToString(", "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(names.joinToString("\n")))
            .setContentIntent(open(ctx, 300, "com.ilan.contacts.RETURN")).setAutoCancel(true).build())
    }
}

fun Caller.nameOf(ctx: Context, number: String): String? = runCatching {
    if (!has(ctx, Manifest.permission.READ_CONTACTS)) return null
    ctx.contentResolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
        arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
}.getOrNull()

object Daily {
    fun schedule(ctx: Context) {
        Store.init(ctx)
        set(ctx, "BDAY", 9, 21)
        set(ctx, "SUMMARY", Store.settings.summaryHour, 22)
    }

    private fun set(ctx: Context, kind: String, hour: Int, code: Int) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(ctx, code, Intent(ctx, DailyReceiver::class.java).setAction("com.ilan.contacts.DAILY_$kind"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        if (c.timeInMillis <= System.currentTimeMillis() + 60_000) c.add(Calendar.DAY_OF_YEAR, 1)
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.timeInMillis, pi) }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED) return
        runCatching { Daily.schedule(ctx.applicationContext) }
    }
}

class DailyReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val app = ctx.applicationContext
        val pr = goAsync()
        Thread {
            try {
                when (i.action) {
                    "com.ilan.contacts.DAILY_BDAY" -> Notifs.birthdays(app)
                    "com.ilan.contacts.DAILY_SUMMARY" -> Notifs.summary(app)
                }
                CloudSync.now(app)
                Daily.schedule(app)
            } catch (_: Throwable) { } finally { pr.finish() }
        }.start()
    }
}


/** "decline with a message": ends the ringing call and sends a text, like the phone's own quick-decline messages */
object QuickReply {
    fun send(ctx: Context, number: String, text: String) {
        decline(ctx)
        // 1) through "ההודעות שלי" (the phone's SMS app: it may send, and the message lands in the conversation there)
        var sent = runCatching {
            ctx.contentResolver.call(Uri.parse("content://com.ilan.messages.send"), "send", null,
                Bundle().apply { putString("to", number); putString("text", text) })?.getBoolean("ok") == true
        }.getOrDefault(false)
        // 2) directly, when this app was allowed to send texts
        if (!sent && has(ctx, Manifest.permission.SEND_SMS)) sent = runCatching {
            val sms = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(android.telephony.SmsManager::class.java) else @Suppress("DEPRECATION") android.telephony.SmsManager.getDefault()
            sms.sendMultipartTextMessage(number, null, sms.divideMessage(text), null, null); true
        }.getOrDefault(false)
        if (sent) { Store.markHandled(norm(number)); toast(ctx, "ההודעה נשלחה") }
        else openSms(ctx, number, text)          // no permission: the message app opens with the text ready
        CardOverlay.hide(ctx)
    }

    /** WhatsApp can't be sent for you: the chat opens with the message ready, one tap on send (unlock the phone first if it's locked) */
    fun whatsapp(ctx: Context, number: String, text: String) {
        decline(ctx)
        val i = Intent(Intent.ACTION_VIEW, Act.waUri(number, text)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(Intent(i).setPackage("com.whatsapp")) }.onFailure { runCatching { ctx.startActivity(i) } }
        CardOverlay.hide(ctx)
    }

    fun compose(ctx: Context, number: String) { decline(ctx); openSms(ctx, number, ""); CardOverlay.hide(ctx) }

    private fun openSms(ctx: Context, number: String, text: String) = runCatching {
        ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @Suppress("DEPRECATION", "MissingPermission")
    private fun decline(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 28 && has(ctx, Manifest.permission.ANSWER_PHONE_CALLS))
            runCatching { ctx.getSystemService(android.telecom.TelecomManager::class.java).endCall() }
    }
}
