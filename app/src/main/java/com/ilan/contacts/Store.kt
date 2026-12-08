package com.ilan.contacts

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

data class Settings(
    val themeMode: Int = 0,            // 0 system, 1 light, 2 dark
    val accent: Long = 0xFF3D63FFL,
    val returnDays: Int = 14,          // how far back "להחזיר שיחה" looks
    val lastTab: String = "keypad",
    val dialTones: Boolean = true,      // keypad tones
    val directCall: Boolean = true,     // call straight away (true) or open the dialer first
    val callCard: Boolean = true,       // info card on an incoming call
    val blockSpam: Boolean = true,      // reject calls from numbers marked as spam
    val bdayNotif: Boolean = true,      // birthday notification in the morning
    val summaryNotif: Boolean = true,   // evening "calls waiting for you"
    val summaryHour: Int = 20,
    val sections: String = "phones,emails,meetings,tasks,sms,tags,note,history",   // order of the contact page
    val announceInCar: Boolean = true,  // say who is calling when connected to the car
    val carName: String = "HyundaiBT",
    val waCalls: Boolean = false,       // WhatsApp calls in the call log (read from WhatsApp's notifications)
    val quickReply: Boolean = true,     // "decline with a message" buttons on the incoming-call card
    val quickVia: String = "sms"        // ...sent as a text ("sms") or on WhatsApp ("wa"); the last choice is kept
)

/** Everything that is ours (not in the phone's contacts): tags, notes, call notes, handled missed calls, settings */
object Store {
    private lateinit var prefs: SharedPreferences
    var version by mutableIntStateOf(0); private set

    private val contactTags = HashMap<String, MutableSet<String>>()   // lookup -> tags
    private val notes = HashMap<String, String>()                    // lookup -> note
    private val callNotes = HashMap<String, String>()                // call key -> note
    private val handled = HashMap<String, Long>()                    // number -> handled at
    private val spam = HashMap<String, Long>()                       // number -> marked at
    private var missedSeen = 0L
    private var favOrder = listOf<String>()
    private var templates = mutableListOf<String>()
    val DEFAULT_TEMPLATES = listOf("אני בפגישה, אחזור אליך בהקדם", "אחזור אליך בעוד כמה דקות", "אני נוהג, אחזור אליך כשאגיע",
        "מאחר בכ-10 דקות", "אפשר לדבר מאוחר יותר?")                          // lookups of favourites, in the order you arranged them                                      // missed calls before this were already seen in the app
    private var tagList = mutableListOf<String>()
    private var st = Settings()

    val DEFAULT_TAGS = listOf("משפחה", "חברים", "עבודה", "שפ\"ח חיפה", "גפ\"ן", "ק.ש.ר", "ספקים")

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("store", Context.MODE_PRIVATE)
        appCtx = ctx.applicationContext
        val raw = prefs.getString("data", null)
        if (raw == null) { tagList = DEFAULT_TAGS.toMutableList(); templates = DEFAULT_TEMPLATES.toMutableList() } else runCatching { fromJson(JSONObject(raw)) }
        if (missedSeen == 0L) { missedSeen = System.currentTimeMillis(); prefs.edit().putString("data", toJson().toString()).apply() }
    }

    private fun save() {
        prefs.edit().putString("data", toJson().toString()).apply(); version++
        appCtx?.let { CloudSync.soon(it) }     // keep the web version up to date
    }

    // ---- reads (touch `version` so Compose recomposes on change)
    val settings: Settings get() { version; return st }
    val tags: List<String> get() { version; return tagList.toList() }
    fun tagsOf(lookup: String): Set<String> { version; return contactTags[lookup] ?: emptySet() }
    fun note(lookup: String): String { version; return notes[lookup] ?: "" }
    fun callNote(c: Call): String { version; return callNotes[c.key] ?: "" }
    fun handledAt(norm: String): Long { version; return handled[norm] ?: 0L }
    fun templates(): List<String> { version; return templates.toList() }
    fun setTemplates(l: List<String>) { templates = l.filter { it.isNotBlank() }.distinct().toMutableList(); save() }
    fun favOrder(): List<String> { version; return favOrder }
    fun setFavOrder(l: List<String>) { favOrder = l; save() }
    fun missedSeenAt(): Long = missedSeen
    fun setMissedSeen() { missedSeen = System.currentTimeMillis(); save() }
    fun isSpam(norm: String): Boolean { version; return norm.isNotEmpty() && spam.containsKey(norm) }
    fun spamList(): List<String> { version; return spam.entries.sortedByDescending { it.value }.map { it.key } }
    /** newest note written on any call with this number: (call time, note) */
    fun lastCallNote(norm: String): Pair<Long, String>? {
        if (norm.isEmpty()) return null
        return callNotes.entries.filter { it.key.endsWith("_$norm") }
            .mapNotNull { e -> e.key.substringBefore('_').toLongOrNull()?.let { it to e.value } }.maxByOrNull { it.first }
    }
    fun callNoteByKey(key: String): String = callNotes[key] ?: ""
    fun tagCount(t: String): Int { version; return contactTags.values.count { t in it } }
    fun allKeys(): Set<String> = (contactTags.keys + notes.keys).toSet()

    // ---- writes
    fun setSettings(s: Settings) { st = s; save() }

    val SECTION_NAMES = linkedMapOf("phones" to "מספרי טלפון", "emails" to "מייל", "meetings" to "פגישות קרובות",
        "tasks" to "משימות ב\"סדר יום\"", "sms" to "הודעה אחרונה",
        "tags" to "תגיות", "note" to "מי זה / הערה אישית", "history" to "היסטוריית שיחות")
    /** the contact-page sections in the chosen order (new sections are added at the end) */
    fun sectionOrder(): List<String> {
        val chosen = settings.sections.split(",").filter { it in SECTION_NAMES }.distinct()
        return chosen + SECTION_NAMES.keys.filter { it !in chosen }
    }
    fun moveSection(key: String, dir: Int) {
        val l = sectionOrder().toMutableList(); val i = l.indexOf(key); val j = i + dir
        if (i < 0 || j < 0 || j >= l.size) return
        l[i] = l[j]; l[j] = key; setSettings(st.copy(sections = l.joinToString(",")))
    }
    fun setLastTab(t: String) { if (st.lastTab != t) { st = st.copy(lastTab = t); save() } }

    fun toggleTag(lookup: String, tag: String) {
        val s = contactTags.getOrPut(lookup) { mutableSetOf() }
        if (!s.remove(tag)) s += tag
        if (s.isEmpty()) contactTags.remove(lookup)
        save()
    }
    fun setTags(lookup: String, tags: List<String>) {
        tags.forEach { if (it !in tagList) tagList += it }
        if (tags.isEmpty()) contactTags.remove(lookup) else contactTags[lookup] = tags.toMutableSet()
        save()
    }
    fun addTagTo(lookup: String, tag: String) {
        if (tag !in tagList) tagList += tag
        contactTags.getOrPut(lookup) { mutableSetOf() } += tag
        save()
    }
    fun forgetContact(lookup: String) { contactTags.remove(lookup); notes.remove(lookup); favOrder = favOrder - lookup; save() }
    fun setNote(lookup: String, text: String) { if (text.isBlank()) notes.remove(lookup) else notes[lookup] = text; save() }
    fun setCallNote(c: Call, text: String) { if (text.isBlank()) callNotes.remove(c.key) else callNotes[c.key] = text; save() }
    fun setSpam(norms: Collection<String>, on: Boolean) {
        norms.filter { it.isNotEmpty() }.forEach { if (on) spam[it] = System.currentTimeMillis() else spam.remove(it) }; save()
    }
    fun setCallNoteKey(key: String, text: String) { if (text.isBlank()) callNotes.remove(key) else callNotes[key] = text; save() }
    fun markHandled(norm: String) { handled[norm] = System.currentTimeMillis(); save(); appCtx?.let { Bridge.callsChanged(it) } }
    private var appCtx: Context? = null

    fun addTag(t: String) { val n = t.trim(); if (n.isNotEmpty() && n !in tagList) { tagList += n; save() } }
    fun renameTag(old: String, new: String) {
        val n = new.trim(); if (n.isEmpty() || n == old) return
        val i = tagList.indexOf(old); if (i < 0) return
        if (n in tagList) tagList.removeAt(i) else tagList[i] = n
        contactTags.values.forEach { if (it.remove(old)) it += n }
        save()
    }
    fun deleteTag(t: String) { tagList.remove(t); contactTags.values.forEach { it.remove(t) }; contactTags.values.removeAll { it.isEmpty() }; save() }
    fun moveTag(t: String, dir: Int) {
        val i = tagList.indexOf(t); val j = i + dir
        if (i < 0 || j < 0 || j >= tagList.size) return
        tagList[i] = tagList[j]; tagList[j] = t; save()
    }

    /** merged contacts: old lookup -> new lookup */
    fun moveKeys(moves: Map<String, String>) {
        for ((from, to) in moves) {
            contactTags.remove(from)?.let { contactTags.getOrPut(to) { mutableSetOf() } += it }
            notes.remove(from)?.let { n -> notes[to] = listOfNotNull(notes[to], n).filter { it.isNotBlank() }.distinct().joinToString("\n") }
        }
        save()
    }

    // ---- backup
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("app", "contacts").put("ver", 1).put("savedAt", System.currentTimeMillis())
        o.put("tags", JSONArray(tagList))
        o.put("contactTags", JSONObject().also { j -> contactTags.forEach { (k, v) -> j.put(k, JSONArray(v.toList())) } })
        o.put("notes", JSONObject().also { j -> notes.forEach { (k, v) -> j.put(k, v) } })
        o.put("callNotes", JSONObject().also { j -> callNotes.forEach { (k, v) -> j.put(k, v) } })
        o.put("handled", JSONObject().also { j -> handled.forEach { (k, v) -> j.put(k, v) } })
        o.put("spam", JSONObject().also { j -> spam.forEach { (k, v) -> j.put(k, v) } })
        o.put("missedSeen", missedSeen)
        o.put("favOrder", JSONArray(favOrder))
        o.put("templates", JSONArray(templates))
        o.put("settings", JSONObject().put("themeMode", st.themeMode).put("accent", st.accent).put("returnDays", st.returnDays)
            .put("lastTab", st.lastTab).put("directCall", st.directCall).put("dialTones", st.dialTones)
            .put("callCard", st.callCard).put("blockSpam", st.blockSpam).put("bdayNotif", st.bdayNotif).put("summaryNotif", st.summaryNotif).put("summaryHour", st.summaryHour).put("sections", st.sections)
            .put("announceInCar", st.announceInCar).put("carName", st.carName).put("waCalls", st.waCalls).put("quickReply", st.quickReply).put("quickVia", st.quickVia))
        return o
    }

    private fun fromJson(o: JSONObject) {
        tagList = o.optJSONArray("tags")?.let { a -> (0 until a.length()).map { a.getString(it) }.toMutableList() } ?: DEFAULT_TAGS.toMutableList()
        contactTags.clear(); notes.clear(); callNotes.clear(); handled.clear()
        o.optJSONObject("contactTags")?.let { j -> j.keys().forEach { k -> val a = j.getJSONArray(k); contactTags[k] = (0 until a.length()).map { a.getString(it) }.toMutableSet() } }
        o.optJSONObject("notes")?.let { j -> j.keys().forEach { k -> notes[k] = j.getString(k) } }
        o.optJSONObject("callNotes")?.let { j -> j.keys().forEach { k -> callNotes[k] = j.getString(k) } }
        o.optJSONObject("handled")?.let { j -> j.keys().forEach { k -> handled[k] = j.getLong(k) } }
        missedSeen = o.optLong("missedSeen", missedSeen)
        templates = o.optJSONArray("templates")?.let { a -> (0 until a.length()).map { a.getString(it) }.toMutableList() } ?: DEFAULT_TEMPLATES.toMutableList()
        favOrder = o.optJSONArray("favOrder")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        spam.clear(); o.optJSONObject("spam")?.let { j -> j.keys().forEach { k -> spam[k] = j.getLong(k) } }
        val d = Settings()
        o.optJSONObject("settings")?.let { s ->
            st = Settings(s.optInt("themeMode", d.themeMode), s.optLong("accent", d.accent), s.optInt("returnDays", d.returnDays),
                s.optString("lastTab", d.lastTab).let { if (it == "return") "recent" else it }, s.optBoolean("dialTones", d.dialTones), s.optBoolean("directCall", d.directCall),
                s.optBoolean("callCard", d.callCard), s.optBoolean("blockSpam", d.blockSpam), s.optBoolean("bdayNotif", d.bdayNotif),
                s.optBoolean("summaryNotif", d.summaryNotif), s.optInt("summaryHour", d.summaryHour), s.optString("sections", d.sections),
                s.optBoolean("announceInCar", d.announceInCar), s.optString("carName", d.carName), s.optBoolean("waCalls", d.waCalls), s.optBoolean("quickReply", d.quickReply), s.optString("quickVia", d.quickVia))
        }
    }

    /** restore from a backup file; returns false if the file is not ours */
    fun importJson(text: String): Boolean {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return false
        if (o.optString("app") != "contacts") return false
        fromJson(o); save(); return true
    }
}
