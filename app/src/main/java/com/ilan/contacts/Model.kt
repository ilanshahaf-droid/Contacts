package com.ilan.contacts

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import android.provider.ContactsContract.CommonDataKinds.Phone as CPhone
import android.provider.ContactsContract.CommonDataKinds.Email as CEmail
import android.provider.ContactsContract.CommonDataKinds.Event as CEvent

data class Phone(val number: String, val norm: String, val label: String)
data class Email(val address: String, val label: String)

data class Contact(
    val id: Long, val lookup: String, val name: String, val photo: String?, val starred: Boolean,
    val phones: List<Phone>, val nickname: String, val emails: List<Email> = emptyList(), val birthday: String = ""
) {
    /** no real name: empty, or just a phone number */
    val noName: Boolean get() = name.isBlank() || name.none { it.isLetter() }
    val norms: Set<String> get() = phones.map { it.norm }.filter { it.isNotEmpty() }.toSet()
}

data class Call(
    val id: Long, val number: String, val norm: String, val cachedName: String?,
    val type: Int, val date: Long, val duration: Long,
    val wa: Int = 0                 // WhatsApp call: 1 voice, 2 video (0 = a regular phone call)
) {
    val missed: Boolean get() = type == CallLog.Calls.MISSED_TYPE || type == CallLog.Calls.VOICEMAIL_TYPE || type == CallLog.Calls.REJECTED_TYPE
    val outgoing: Boolean get() = type == CallLog.Calls.OUTGOING_TYPE
    /** stable key for notes (survives backup/restore better than the row id) */
    val key: String get() = "${date}_$norm"
}

data class CalEvent(val title: String, val begin: Long, val allDay: Boolean)

/** a call recording file (Samsung saves them as "שיחה <name>_yyMMdd_HHmmss.m4a" in Recordings/Call) */
data class Rec(val uri: Uri, val fileName: String, val start: Long, val durMs: Long) {
    val title: String get() = fileName.substringBeforeLast('.').replace(Regex("[_\\- ]?\\d{6,8}[_\\-]?\\d{6}.*$"), "")
        .removePrefix("שיחה").removePrefix("Call recording").removePrefix("Call").trim()
}

/** a number that called and was not called back yet */
data class Pending(val number: String, val norm: String, val last: Call, val count: Int)

fun norm(n: String): String {
    var d = n.filter { it.isDigit() }
    if (d.startsWith("972")) d = "0" + d.substring(3)
    if (d.length < 3) return ""
    return d.takeLast(9)
}

private val cc2 = setOf("20", "27", "30", "31", "32", "33", "34", "36", "39", "40", "41", "43", "44", "45", "46", "47", "48", "49",
    "51", "52", "53", "54", "55", "56", "57", "58", "60", "61", "62", "63", "64", "65", "66", "81", "82", "84", "86", "90", "91", "92", "93", "94", "95", "98")

/** "+972504264972" -> "(+972) 504264972" (kept left-to-right inside Hebrew text); local numbers stay as they are */
fun fmtNum(raw: String): String {
    val t = raw.trim().replace(Regex("[\\s\\-().]"), "")
    val intl = when { t.startsWith("+") -> t.substring(1); t.startsWith("00") -> t.substring(2); else -> null }
    val s = if (intl.isNullOrEmpty() || !intl.all { it.isDigit() }) raw.trim() else {
        val cl = when { intl.startsWith("1") || intl.startsWith("7") -> 1; intl.take(2) in cc2 -> 2; else -> 3 }
        "(+${intl.take(cl)}) ${intl.drop(cl)}"
    }
    return "\u2066$s\u2069"
}

fun callTypeText(c: Call): String = when (c.type) {
    CallLog.Calls.MISSED_TYPE -> "שיחה שלא נענתה"
    CallLog.Calls.REJECTED_TYPE -> "שיחה שנדחתה"
    CallLog.Calls.VOICEMAIL_TYPE -> "תא קולי"
    CallLog.Calls.BLOCKED_TYPE -> "שיחה חסומה"
    CallLog.Calls.OUTGOING_TYPE -> "שיחה יוצאת"
    else -> "שיחה נכנסת"
}

/** birthday stored as "1950-03-12" or "--03-12": (year or null, month, day) */
fun bdayParts(s: String): Triple<Int?, Int, Int>? {
    Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})").find(s)?.let { return Triple(it.groupValues[1].toInt().takeIf { y -> y > 1900 }, it.groupValues[2].toInt(), it.groupValues[3].toInt()) }
    Regex("^-{1,2}(\\d{1,2})-(\\d{1,2})").find(s)?.let { return Triple(null, it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
    Regex("^(\\d{1,2})[./](\\d{1,2})[./](\\d{4})").find(s)?.let { return Triple(it.groupValues[3].toInt(), it.groupValues[2].toInt(), it.groupValues[1].toInt()) }
    return null
}

/** days until the next birthday (0 = today) and the age reached then (null if no year) */
fun bdayNext(s: String): Pair<Int, Int?>? {
    val (y, m, d) = bdayParts(s) ?: return null
    val today = java.time.LocalDate.now()
    fun on(year: Int) = runCatching { java.time.LocalDate.of(year, m, d) }.getOrElse { java.time.LocalDate.of(year, m, 28) }
    var next = on(today.year)
    if (next.isBefore(today)) next = on(today.year + 1)
    val days = java.time.temporal.ChronoUnit.DAYS.between(today, next).toInt()
    return days to y?.let { next.year - it }
}

fun bdayText(s: String): String {
    val (_, m, d) = bdayParts(s) ?: return ""
    val months = listOf("בינואר", "בפברואר", "במרץ", "באפריל", "במאי", "ביוני", "ביולי", "באוגוסט", "בספטמבר", "באוקטובר", "בנובמבר", "בדצמבר")
    return "$d ${months.getOrElse(m - 1) { "" }}"
}

fun has(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
val mainHandler = Handler(Looper.getMainLooper())
fun toast(ctx: Context, s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

/** index letter + group order (Hebrew first, then Latin, then the rest) */
fun section(name: String): Pair<String, Int> {
    val ch = name.trim().firstOrNull() ?: return "#" to 2
    return when {
        ch in 'א'..'ת' -> ch.toString() to 0
        ch.uppercaseChar() in 'A'..'Z' -> ch.uppercaseChar().toString() to 1
        else -> "#" to 2
    }
}

object ContactsRepo {
    fun load(ctx: Context): List<Contact> {
        if (!has(ctx, Manifest.permission.READ_CONTACTS)) return emptyList()
        val cr = ctx.contentResolver
        val phones = HashMap<Long, MutableList<Phone>>()
        runCatching {
            cr.query(CPhone.CONTENT_URI, arrayOf(CPhone.CONTACT_ID, CPhone.NUMBER, CPhone.TYPE, CPhone.LABEL), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val num = c.getString(1) ?: continue
                    val n = norm(num)
                    val list = phones.getOrPut(id) { mutableListOf() }
                    if (n.isNotEmpty() && list.any { it.norm == n }) continue
                    val label = runCatching { CPhone.getTypeLabel(ctx.resources, c.getInt(2), c.getString(3)).toString() }.getOrDefault("")
                    list += Phone(num, n, label)
                }
            }
        }
        val emails = HashMap<Long, MutableList<Email>>()
        runCatching {
            cr.query(CEmail.CONTENT_URI, arrayOf(CEmail.CONTACT_ID, CEmail.ADDRESS, CEmail.TYPE, CEmail.LABEL), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val a = c.getString(1)?.trim() ?: continue
                    val list = emails.getOrPut(c.getLong(0)) { mutableListOf() }
                    if (list.any { it.address.equals(a, true) }) continue
                    val label = runCatching { CEmail.getTypeLabel(ctx.resources, c.getInt(2), c.getString(3)).toString() }.getOrDefault("")
                    list += Email(a, label)
                }
            }
        }
        val bdays = HashMap<Long, String>()
        runCatching {
            cr.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data.CONTACT_ID, CEvent.START_DATE),
                "${ContactsContract.Data.MIMETYPE}=? AND ${CEvent.TYPE}=?", arrayOf(CEvent.CONTENT_ITEM_TYPE, CEvent.TYPE_BIRTHDAY.toString()), null)?.use { c ->
                while (c.moveToNext()) { val v = c.getString(1); if (!v.isNullOrBlank()) bdays[c.getLong(0)] = v.trim() }
            }
        }
        val nicks = HashMap<Long, String>()
        runCatching {
            cr.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data.CONTACT_ID, Nickname.NAME),
                "${ContactsContract.Data.MIMETYPE}=?", arrayOf(Nickname.CONTENT_ITEM_TYPE), null)?.use { c ->
                while (c.moveToNext()) { val v = c.getString(1); if (!v.isNullOrBlank()) nicks[c.getLong(0)] = v }
            }
        }
        val out = ArrayList<Contact>()
        runCatching {
            cr.query(ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                    ContactsContract.Contacts.PHOTO_THUMBNAIL_URI, ContactsContract.Contacts.STARRED), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    out += Contact(id, c.getString(1) ?: id.toString(), c.getString(2) ?: "", c.getString(3),
                        c.getInt(4) == 1, phones[id] ?: emptyList(), nicks[id] ?: "", emails[id] ?: emptyList(), bdays[id] ?: "")
                }
            }
        }
        val col = Collator.getInstance(Locale("he"))
        return out.sortedWith(Comparator { a, b ->
            val sa = section(a.name).second; val sb = section(b.name).second
            if (sa != sb) sa - sb else col.compare(a.name, b.name)
        })
    }
}

object CallsRepo {
    fun load(ctx: Context): List<Call> {
        val out = ArrayList<Call>()
        if (has(ctx, Manifest.permission.READ_CALL_LOG)) runCatching {
            ctx.contentResolver.query(CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION),
                null, null, "${CallLog.Calls.DATE} DESC")?.use { c ->
                while (c.moveToNext() && out.size < 2000) {
                    val num = c.getString(1) ?: ""
                    out += Call(c.getLong(0), num, norm(num), c.getString(2), c.getInt(3), c.getLong(4), c.getLong(5))
                }
            }
        }
        val wa = runCatching { WaCalls.load(ctx) }.getOrDefault(emptyList())
        if (wa.isNotEmpty()) { out += wa; out.sortByDescending { it.date } }
        return out
    }
}

object CalRepo {
    /** events from now until `days` ahead */
    fun upcoming(ctx: Context, days: Int): List<CalEvent> {
        if (!has(ctx, Manifest.permission.READ_CALENDAR)) return emptyList()
        val start = System.currentTimeMillis() - 3600_000
        val end = start + days * 24L * 3600_000
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, start); ContentUris.appendId(it, end) }.build()
        val out = ArrayList<CalEvent>()
        runCatching {
            ctx.contentResolver.query(uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY),
                null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) out += CalEvent(c.getString(0) ?: "", c.getLong(1), c.getInt(2) == 1)
            }
        }
        return out
    }

    fun today(ctx: Context): List<CalEvent> {
        if (!has(ctx, Manifest.permission.READ_CALENDAR)) return emptyList()
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val end = start + 24L * 3600_000
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, start); ContentUris.appendId(it, end)
        }.build()
        val out = ArrayList<CalEvent>()
        runCatching {
            ctx.contentResolver.query(uri, arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY),
                null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) out += CalEvent(c.getString(0) ?: "", c.getLong(1), c.getInt(2) == 1)
            }
        }
        return out
    }
}

/** the last loaded contacts + recent calls, kept in the app's cache folder so the next launch shows them instantly */
object Snapshot {
    private fun file(ctx: Context) = java.io.File(ctx.cacheDir, "snapshot.json")

    fun write(ctx: Context, contacts: List<Contact>, calls: List<Call>) = runCatching {
        val o = org.json.JSONObject()
        o.put("c", org.json.JSONArray().also { a -> contacts.forEach { c ->
            a.put(org.json.JSONArray().put(c.id).put(c.lookup).put(c.name).put(c.photo ?: "").put(if (c.starred) 1 else 0).put(c.nickname)
                .put(org.json.JSONArray().also { p -> c.phones.forEach { p.put(it.number).put(it.label) } })
                .put(org.json.JSONArray().also { m -> c.emails.forEach { m.put(it.address).put(it.label) } }).put(c.birthday))
        } })
        o.put("k", org.json.JSONArray().also { a -> calls.take(400).forEach { k ->
            a.put(org.json.JSONArray().put(k.id).put(k.number).put(k.cachedName ?: "").put(k.type).put(k.date).put(k.duration).put(k.wa))
        } })
        val f = file(ctx); val tmp = java.io.File(f.path + ".tmp")
        tmp.writeText(o.toString()); tmp.renameTo(f)
    }

    fun read(ctx: Context): Pair<List<Contact>, List<Call>>? = runCatching {
        val f = file(ctx); if (!f.exists()) return null
        val o = org.json.JSONObject(f.readText())
        val ca = o.getJSONArray("c")
        val contacts = (0 until ca.length()).map { i ->
            val x = ca.getJSONArray(i)
            val p = x.getJSONArray(6); val m = x.getJSONArray(7)
            Contact(x.getLong(0), x.getString(1), x.getString(2), x.getString(3).ifEmpty { null }, x.getInt(4) == 1,
                (0 until p.length() / 2).map { j -> val n = p.getString(j * 2); Phone(n, norm(n), p.getString(j * 2 + 1)) }, x.getString(5),
                (0 until m.length() / 2).map { j -> Email(m.getString(j * 2), m.getString(j * 2 + 1)) }, x.optString(8, ""))
        }
        val ka = o.getJSONArray("k")
        val calls = (0 until ka.length()).map { i ->
            val x = ka.getJSONArray(i); val n = x.getString(1)
            Call(x.getLong(0), n, norm(n), x.getString(2).ifEmpty { null }, x.getInt(3), x.getLong(4), x.getLong(5), x.optInt(6, 0))
        }
        contacts to calls
    }.getOrNull()
}

object RecRepo {
    fun perm() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun load(ctx: Context): List<Rec> {
        if (!has(ctx, perm())) return emptyList()
        val out = ArrayList<Rec>()
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val pathCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA
        val proj = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.Audio.Media.DURATION, pathCol)
        val sel = "($pathCol LIKE ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?)"
        val args = arrayOf("%Call%", "שיחה%", "Call%")
        runCatching {
            ctx.contentResolver.query(base, proj, sel, args, null)?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    val path = c.getString(4) ?: ""
                    val isCall = path.contains("Call", true) || name.startsWith("שיחה") || name.startsWith("Call", true)
                    if (!isCall) continue
                    val dur = c.getLong(3)
                    val start = timeFromName(name) ?: (c.getLong(2) * 1000 - dur)
                    out += Rec(ContentUris.withAppendedId(base, c.getLong(0)), name, start, dur)
                }
            }
        }
        return out.sortedByDescending { it.start }
    }

    private val reShort = Regex("(\\d{6})[_\\-](\\d{6})")
    private val reLong = Regex("(\\d{8})[_\\-]?(\\d{6})")
    private fun timeFromName(n: String): Long? {
        val f = reLong.find(n)?.let { SimpleDateFormat("yyyyMMddHHmmss", Locale.US) to (it.groupValues[1] + it.groupValues[2]) }
            ?: reShort.find(n)?.let { SimpleDateFormat("yyMMddHHmmss", Locale.US) to (it.groupValues[1] + it.groupValues[2]) }
            ?: return null
        return runCatching { f.first.apply { isLenient = false }.parse(f.second)?.time }.getOrNull()
    }

    /** call id -> its recording: the recording starts during the call */
    fun match(calls: List<Call>, recs: List<Rec>): Map<Long, Rec> {
        if (recs.isEmpty()) return emptyMap()
        val sorted = recs.sortedBy { it.start }
        val starts = LongArray(sorted.size) { sorted[it].start }
        val out = HashMap<Long, Rec>()
        val used = HashSet<Uri>()
        for (call in calls) {
            if (call.missed || call.duration <= 0) continue
            val from = call.date - 90_000; val to = call.date + call.duration * 1000 + 90_000
            var i = java.util.Arrays.binarySearch(starts, from).let { if (it < 0) -it - 1 else it }
            var best: Rec? = null
            while (i < sorted.size && starts[i] <= to) {
                val r = sorted[i]
                if (r.uri !in used && (best == null || kotlin.math.abs(r.start - call.date) < kotlin.math.abs(best.start - call.date))) best = r
                i++
            }
            if (best != null) { out[call.id] = best; used += best.uri }
        }
        return out
    }
}

/** Loaded data, refreshed in the background when contacts / call log change */
object Repo {
    var contacts by mutableStateOf<List<Contact>>(emptyList()); private set
    var calls by mutableStateOf<List<Call>>(emptyList()); private set
    var events by mutableStateOf<List<CalEvent>>(emptyList()); private set
    var byNorm by mutableStateOf<Map<String, Contact>>(emptyMap()); private set
    var byLookup by mutableStateOf<Map<String, Contact>>(emptyMap()); private set
    var recs by mutableStateOf<List<Rec>>(emptyList()); private set
    var recOf by mutableStateOf<Map<Long, Rec>>(emptyMap()); private set
    var loaded by mutableStateOf(false); private set
    private var firstCounts: Map<String, Int> = emptyMap()

    @Volatile private var running = false
    @Volatile private var again = false
    @Volatile private var fresh = false        // real data arrived (the saved snapshot must not overwrite it)

    /** show the last snapshot right away (a few hundred ms), while the real load runs */
    fun loadSnapshot(ctx: Context) {
        val app = ctx.applicationContext
        Thread {
            val snap = Snapshot.read(app) ?: return@Thread
            val bn = HashMap<String, Contact>()
            snap.first.forEach { ct -> ct.norms.forEach { n -> bn.putIfAbsent(n, ct) } }
            val bl = snap.first.associateBy { it.lookup }
            mainHandler.post {
                if (fresh) return@post
                contacts = snap.first; byNorm = bn; byLookup = bl
                if (calls.isEmpty()) calls = snap.second
                loaded = true
            }
        }.start()
    }

    fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        if (running) { again = true; return }
        running = true
        Thread {
            val pool = java.util.concurrent.Executors.newFixedThreadPool(3)
            try {
                do {
                    again = false
                    // call log, calendar and recordings load in parallel with the contacts
                    val fCalls = pool.submit<List<Call>> { CallsRepo.load(app) }
                    val fEvents = pool.submit<List<CalEvent>> { CalRepo.today(app) }
                    val fRecs = pool.submit<List<Rec>> { RecRepo.load(app) }
                    val c = ContactsRepo.load(app)
                    val bn = HashMap<String, Contact>()
                    c.forEach { ct -> ct.norms.forEach { n -> bn.putIfAbsent(n, ct) } }
                    val bl = c.associateBy { it.lookup }
                    val fc = c.filter { !it.noName }.groupingBy { it.name.trim().substringBefore(' ') }.eachCount()
                    mainHandler.post {      // contacts on screen as soon as they are read
                        fresh = true
                        contacts = c; byNorm = bn; byLookup = bl; firstCounts = fc; loaded = true
                    }
                    val k = fCalls.get()
                    mainHandler.post { calls = k }
                    val e = fEvents.get()
                    val r = fRecs.get()
                    val rm = RecRepo.match(k.filter { it.wa == 0 }, r)
                    val moves = staleKeyMoves(app, c)
                    mainHandler.post {
                        events = e; recs = r; recOf = rm
                        if (moves.isNotEmpty()) Store.moveKeys(moves)
                    }
                    Snapshot.write(app, c, k)
                } while (again)
            } finally { running = false; pool.shutdown() }
        }.start()
    }

    /** contacts that were merged get a new lookup key: carry their tags / notes over */
    private fun staleKeyMoves(app: Context, c: List<Contact>): Map<String, String> {
        val stale = Store.allKeys() - c.map { it.lookup }.toSet()
        if (stale.isEmpty()) return emptyMap()
        val byId = c.associateBy { it.id }
        val moves = HashMap<String, String>()
        for (k in stale) {
            val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_LOOKUP_URI, k)
            val res = runCatching { ContactsContract.Contacts.lookupContact(app.contentResolver, uri) }.getOrNull() ?: continue
            byId[ContentUris.parseId(res)]?.let { if (it.lookup != k) moves[k] = it.lookup }
        }
        return moves
    }

    fun firstIsUnique(c: Contact): Boolean = firstCounts[c.name.trim().substringBefore(' ')] == 1

    fun contactFor(norm: String): Contact? = if (norm.isEmpty()) null else byNorm[norm]

    fun nameFor(call: Call): String = contactFor(call.norm)?.name?.takeIf { it.isNotBlank() }
        ?: call.cachedName?.takeIf { it.isNotBlank() } ?: call.number.takeIf { it.isNotBlank() }?.let { fmtNum(it) } ?: "מספר חסוי"

    /** "נייד" / "עבודה" … for the number of this call, if it's a saved contact */
    fun labelFor(call: Call): String = if (call.wa != 0) waLabel(call) else contactFor(call.norm)?.phones?.firstOrNull { it.norm == call.norm }?.label ?: ""

    fun callsOf(c: Contact): List<Call> { val n = c.norms; return calls.filter { it.norm in n } }

    /** today's calendar event that mentions this contact (full name, nickname, or a unique first name) */
    fun eventFor(c: Contact): CalEvent? {
        if (events.isEmpty() || c.noName) return null
        val first = c.name.trim().substringBefore(' ')
        val keys = buildList {
            if (c.name.trim().length >= 3) add(c.name.trim())
            if (c.nickname.length >= 2) add(c.nickname)
            if (first.length >= 3 && firstCounts[first] == 1) add(first)
        }
        if (keys.isEmpty()) return null
        return events.firstOrNull { e ->
            keys.any { k -> Regex("(^|[^\\p{L}])[והלבמש]?" + Regex.escape(k) + "($|[^\\p{L}])").containsMatchIn(e.title) }
        }
    }

    /** missed calls not yet returned (a later outgoing / answered call, or "handled", clears them) */
    fun pending(): List<Pending> = pendingOf(calls)

    fun pendingOf(calls: List<Call>): List<Pending> {
        val since = System.currentTimeMillis() - Store.settings.returnDays * 24L * 3600_000
        val res = ArrayList<Pending>()
        for ((n, list) in calls.groupBy { it.norm }) {
            if (n.isEmpty()) continue
            val handledAt = Store.handledAt(n)
            var count = 0
            var last: Call? = null
            for (c in list) {               // newest first
                if (c.date <= handledAt) break
                if (c.missed) { count++; if (last == null) last = c }
                else if (c.outgoing || c.type == CallLog.Calls.INCOMING_TYPE) break
            }
            if (last != null && last.date >= since) res += Pending(last.number, n, last, count)
        }
        return res.sortedByDescending { it.last.date }
    }

    /** groups of contacts that look like the same person (shared number or identical name) */
    fun duplicates(): List<List<Contact>> {
        val cs = contacts
        val parent = IntArray(cs.size) { it }
        fun find(x: Int): Int { var a = x; while (parent[a] != a) { parent[a] = parent[parent[a]]; a = parent[a] }; return a }
        val seen = HashMap<String, Int>()
        cs.forEachIndexed { i, c ->
            val keys = c.norms.map { "n:$it" } + (if (c.noName) emptyList() else listOf("a:" + c.name.trim().lowercase()))
            keys.forEach { k -> val j = seen[k]; if (j == null) seen[k] = i else parent[find(i)] = find(j) }
        }
        return cs.indices.groupBy { find(it) }.values.filter { it.size > 1 }.map { g -> g.map { cs[it] } }
    }
}
