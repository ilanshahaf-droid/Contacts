package com.ilan.contacts

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.provider.ContactsContract
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Shares what this app knows with Ilan's other apps (ההודעות שלי, סדר יום, מצב נהיגה):
 *   content://com.ilan.contacts.info/number?n=…   name, lookup, tags, note, spam, last call summary
 *   content://com.ilan.contacts.info/spam          numbers marked as spam (insert / delete to change)
 *   content://com.ilan.contacts.info/favorites     favourites in the order arranged here (update "order" to rearrange)
 *   content://com.ilan.contacts.info/pending       missed calls not called back yet (insert into /handled to clear one)
 * Only those apps may use it.
 */
class InfoProvider : ContentProvider() {
    companion object {
        const val AUTH = "com.ilan.contacts.info"
        private val ALLOWED = setOf("com.ilan.messages", "com.ilan.reminders", "com.ilan.carlauncher", "com.ilan.contacts")
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null

    private fun ctx(): Context {
        val c = context!!.applicationContext
        val p = callingPackage
        // the package name alone can be taken by any app: it must also be signed with exactly our signature
        if (p == null || p !in ALLOWED ||
            c.packageManager.checkSignatures(c.packageName, p) != android.content.pm.PackageManager.SIGNATURE_MATCH)
            throw SecurityException("not allowed")
        Store.init(c)
        return c
    }

    /** "transcript": "סדר יום" hands back the text of a call recording (key = the call) */
    override fun call(method: String, arg: String?, extras: android.os.Bundle?): android.os.Bundle? {
        val c = ctx()
        if (method == "transcript" && callingPackage == "com.ilan.reminders") {
            Transcripts.save(c, extras?.getString("key").orEmpty(), extras?.getString("text").orEmpty())
            return android.os.Bundle().apply { putBoolean("ok", true) }
        }
        return null
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? {
        val c = ctx()
        return when (uri.pathSegments.firstOrNull()) {
            "number" -> {
                val num = uri.getQueryParameter("n").orEmpty()
                val cur = MatrixCursor(arrayOf("name", "lookup", "tags", "note", "spam", "last"))
                val n = norm(num)
                var name = ""; var lookup = ""
                if (num.isNotBlank() && has(c, Manifest.permission.READ_CONTACTS)) runCatching {
                    c.contentResolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(num)),
                        arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.LOOKUP_KEY), null, null, null)?.use { q ->
                        if (q.moveToFirst()) { name = q.getString(0) ?: ""; lookup = q.getString(1) ?: "" }
                    }
                }
                val tags = if (lookup.isNotEmpty()) Store.tagsOf(lookup).joinToString("|") else ""
                val note = if (lookup.isNotEmpty()) Store.note(lookup) else ""
                val last = Store.lastCallNote(n)?.let { (t, txt) -> "${dayLabel(t)}: ${txt.removePrefix("🎙️ תמלול:").trim()}" } ?: ""
                cur.addRow(arrayOf(name, lookup, tags, note, if (Store.isSpam(n)) 1 else 0, last))
                cur
            }
            "spam" -> MatrixCursor(arrayOf("n")).also { cur -> Store.spamList().forEach { cur.addRow(arrayOf(it)) } }
            "favorites" -> MatrixCursor(arrayOf("lookup", "name", "number", "photo")).also { cur -> Bridge.favorites(c).forEach { cur.addRow(arrayOf(it.lookup, it.name, it.number, it.photo ?: "")) } }
            "pending" -> MatrixCursor(arrayOf("number", "name", "count", "last")).also { cur ->
                Repo.pendingOf(CallsRepo.load(c)).take(20).forEach { p ->
                    cur.addRow(arrayOf(p.number, Caller.nameOf(c, p.number) ?: p.last.cachedName?.takeIf { it.isNotBlank() } ?: "", p.count, p.last.date))
                }
            }
            else -> null
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        val c = ctx()
        val n = norm(values?.getAsString("n").orEmpty())
        if (n.isEmpty()) return null
        when (uri.pathSegments.firstOrNull()) {
            "spam" -> mainHandler.post { Store.setSpam(listOf(n), true) }
            "handled" -> mainHandler.post { Store.markHandled(n); Bridge.callsChanged(c) }
            else -> return null
        }
        return uri
    }

    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int {
        ctx()
        val n = norm(args?.firstOrNull().orEmpty())
        if (uri.pathSegments.firstOrNull() != "spam" || n.isEmpty()) return 0
        mainHandler.post { Store.setSpam(listOf(n), false) }
        return 1
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int {
        ctx()
        if (uri.pathSegments.firstOrNull() != "favorites") return 0
        val order = values?.getAsString("order")?.split("\n")?.filter { it.isNotBlank() } ?: return 0
        mainHandler.post { Store.setFavOrder(order) }
        return 1
    }
}

object Bridge {
    data class Fav(val lookup: String, val name: String, val number: String, val photo: String?)

    /** starred contacts, in the order arranged in the app */
    fun favorites(c: Context): List<Fav> {
        if (!has(c, Manifest.permission.READ_CONTACTS)) return emptyList()
        val out = ArrayList<Fav>()
        runCatching {
            c.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                    ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
                    ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY),
                "${ContactsContract.CommonDataKinds.Phone.STARRED}=1", null, "${ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY} DESC")?.use { q ->
                while (q.moveToNext()) {
                    val lk = q.getString(0) ?: continue
                    if (out.any { it.lookup == lk }) continue
                    out += Fav(lk, q.getString(1) ?: "", q.getString(2) ?: "", q.getString(3))
                }
            }
        }
        val order = Store.favOrder()
        return out.sortedWith(compareBy({ order.indexOf(it.lookup).let { i -> if (i < 0) Int.MAX_VALUE else i } }, { it.name }))
    }

    /** tells "סדר יום" (and through it the watch) that the list of calls to return changed */
    fun callsChanged(c: Context) {
        runCatching { c.sendBroadcast(Intent("com.ilan.reminders.CALLS_CHANGED").setPackage(Act.REMINDERS)) }
    }

    // ------------------------------------------------ open tasks in "סדר יום"
    data class RTask(val id: Long, val title: String, val at: Long)

    fun tasks(c: Context): List<RTask> = runCatching {
        val out = ArrayList<RTask>()
        c.contentResolver.query(Uri.parse("content://com.ilan.reminders.tasks/open"), null, null, null, null)?.use { q ->
            val iId = q.getColumnIndex("id"); val iT = q.getColumnIndex("title"); val iA = q.getColumnIndex("at"); val iN = q.getColumnIndex("notes")
            while (q.moveToNext()) out += RTask(q.getLong(iId), q.getString(iT) + if (iN >= 0) "\n" + (q.getString(iN) ?: "") else "", q.getLong(iA))
        }
        out
    }.getOrDefault(emptyList())

    fun openTask(c: Context, id: Long) {
        runCatching {
            c.startActivity(Intent().setClassName(Act.REMINDERS, "${Act.REMINDERS}.MainActivity").putExtra("openTask", id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { toast(c, "\"סדר יום\" לא מותקן או לא מעודכן") }
    }
}

/** does this text (event title, task) talk about this contact? full name, nickname, or a first name that only one contact has */
fun mentions(c: Contact, text: String, uniqueFirst: Boolean): Boolean {
    if (c.noName) return false
    val first = c.name.trim().substringBefore(' ')
    val keys = buildList {
        if (c.name.trim().length >= 3) add(c.name.trim())
        if (c.nickname.length >= 2) add(c.nickname)
        if (first.length >= 3 && uniqueFirst) add(first)
    }
    // "אמא של סהר" is someone else's mother: a family word followed by "של" (not "שלי") isn't this contact
    return keys.any { k ->
        val tail = if (k in FAMILY_WORDS) "(?!\\s+של(?:$|[^\\p{L}]))" else ""
        Regex("(^|[^\\p{L}])[והלבמש]?" + Regex.escape(k) + tail + "($|[^\\p{L}])").containsMatchIn(text)
    }
}
private val FAMILY_WORDS = setOf("אמא", "אבא", "סבא", "סבתא", "אמי", "אבי", "אח", "אחות", "אחי", "אחותי", "דוד", "דודה", "בן", "בת", "הבן", "הבת",
    "אשתי", "בעלי", "גיס", "גיסה", "חמי", "חמותי", "הורים", "ההורים", "סבים", "נכד", "נכדה", "בן דוד", "בת דודה")

// ====================================================================== say who is calling, in the car

object Announcer {
    private var tts: TextToSpeech? = null

    /** connected to the car's Bluetooth? (the car's name appears as an audio output — no extra permission needed) */
    fun inCar(c: Context): Boolean {
        val name = Store.settings.carName.trim()
        if (name.isEmpty()) return false
        val am = c.getSystemService(AudioManager::class.java) ?: return false
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { d ->
            (d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || d.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) &&
                d.productName?.toString()?.contains(name, ignoreCase = true) == true
        }
    }

    fun announce(c: Context, number: String, done: () -> Unit) {
        Store.init(c)
        if (!Store.settings.announceInCar || !inCar(c)) { done(); return }
        val name = Caller.nameOf(c, number)
        val n = norm(number)
        val tag = name?.let { _ ->
            runCatching {
                c.contentResolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                    arrayOf(ContactsContract.PhoneLookup.LOOKUP_KEY), null, null, null)?.use { q -> if (q.moveToFirst()) q.getString(0) else null }
            }.getOrNull()?.let { Store.tagsOf(it).firstOrNull() }
        }
        val text = when {
            Store.isSpam(n) -> "שיחת ספאם"
            name != null -> "מתקשר אליך $name" + (tag?.let { ", $it" } ?: "")
            number.isBlank() -> "מספר חסוי מתקשר"
            else -> "מספר לא שמור מתקשר"
        }
        var finished = false
        fun finish() { if (!finished) { finished = true; runCatching { tts?.shutdown() }; tts = null; done() } }
        mainHandler.postDelayed({ finish() }, 15_000)
        tts = TextToSpeech(c) { st ->
            val t = tts
            if (st != TextToSpeech.SUCCESS || t == null) { finish(); return@TextToSpeech }
            t.language = Locale("he", "IL")
            t.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { mainHandler.post { finish() } }
                @Deprecated("old") override fun onError(id: String?) { mainHandler.post { finish() } }
            })
            mainHandler.postDelayed({ t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "caller") }, 900)
        }
    }
}
