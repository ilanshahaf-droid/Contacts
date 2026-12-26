package com.ilan.contacts

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Keeps the web version (Contacts-web) up to date, through the Supabase project of "סדר יום"
 * (same sign-in: the token is taken from "סדר יום").
 *  - web -> phone: rows in ct_actions (tags, note, call summary, handled, templates) are applied here, then removed
 *  - phone -> web: ct_contacts (only changed rows), ct_calls (last 60 days), ct_meta (calls to return, templates, spam, last sync)
 */
object CloudSync {
    @Volatile private var running = false
    @Volatile var lastOk = 0L; private set
    @Volatile var lastError = ""; private set
    private var pendingPost: Runnable? = null

    private fun prefs(c: Context) = c.getSharedPreferences("cloud", Context.MODE_PRIVATE)

    /** forget what was sent for a contact, so the next sync sends it again (e.g. a delete from the web was refused here) */
    fun resend(c: Context, lookup: String) {
        val sp = prefs(c)
        val o = runCatching { org.json.JSONObject(sp.getString("hashes", "{}") ?: "{}") }.getOrDefault(org.json.JSONObject())
        o.remove(lookup); sp.edit().putString("hashes", o.toString()).apply()
        soon(c)
    }

    fun status(c: Context): String {
        val t = prefs(c).getLong("ok", 0)
        val err = prefs(c).getString("err", "") ?: ""
        return when {
            err.isNotBlank() -> "⚠️ $err"
            t == 0L -> "עוד לא סונכרן"
            else -> "סונכרן ${fmtTime(t)}"
        }
    }

    /** soon after a change (several changes in a row → one sync) */
    fun soon(c: Context, delayMs: Long = 20_000) {
        val app = c.applicationContext
        pendingPost?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { now(app) }
        pendingPost = r
        mainHandler.postDelayed(r, delayMs)
    }

    /** when the app opens: at most every 5 minutes */
    fun onOpen(c: Context) {
        if (System.currentTimeMillis() - prefs(c).getLong("tried", 0) > 5 * 60_000) now(c)
    }

    fun now(c: Context, done: ((Boolean) -> Unit)? = null) {
        val app = c.applicationContext
        if (running) { done?.invoke(false); return }
        running = true
        Thread {
            val ok = try { run(app); true } catch (e: Throwable) {
                prefs(app).edit().putString("err", e.message?.take(120) ?: "שגיאה").apply(); false
            } finally { running = false; prefs(app).edit().putLong("tried", System.currentTimeMillis()).apply() }
            if (ok) prefs(app).edit().putLong("ok", System.currentTimeMillis()).putString("err", "").apply()
            done?.let { d -> mainHandler.post { d(ok) } }
        }.start()
    }

    // ------------------------------------------------------------------ the sync itself

    private class Api(val base: String, val key: String, val token: String) {
        fun call(method: String, path: String, body: String? = null, prefer: String? = null): String {
            val con = URL(base + path).openConnection() as HttpURLConnection
            con.requestMethod = if (method == "PATCH") "POST" else method
            if (method == "PATCH") con.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            con.connectTimeout = 15_000; con.readTimeout = 30_000
            con.setRequestProperty("apikey", key)
            con.setRequestProperty("Authorization", "Bearer $token")
            con.setRequestProperty("Content-Type", "application/json")
            prefer?.let { con.setRequestProperty("Prefer", it) }
            if (body != null) { con.doOutput = true; con.outputStream.use { it.write(body.toByteArray()) } }
            val code = con.responseCode
            val txt = (if (code in 200..299) con.inputStream else con.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                if (code == 404 || txt.contains("does not exist")) error("חסרות טבלאות — צריך להריץ את contacts.sql")
                error("$code ${txt.take(100)}")
            }
            return txt
        }
        fun upsert(table: String, conflict: String, rows: JSONArray) {
            var i = 0
            while (i < rows.length()) {
                val part = JSONArray(); val end = minOf(rows.length(), i + 400)
                for (j in i until end) part.put(rows.get(j))
                call("POST", "/rest/v1/$table?on_conflict=$conflict", part.toString(), "resolution=merge-duplicates,return=minimal")
                i = end
            }
        }
    }

    private fun creds(c: Context): Api {
        var api: Api? = null
        runCatching {
            c.contentResolver.query(Uri.parse("content://com.ilan.reminders.tasks/supa"), null, null, null, null)?.use { q ->
                if (q.moveToFirst()) api = Api(q.getString(0).trimEnd('/'), q.getString(1), q.getString(2))
            }
        }
        return api ?: error("צריך להתחבר לסנכרון ב\"סדר יום\" (ובגרסה עדכנית)")
    }

    /** only fills what this phone doesn't have yet — never replaces anything already here */
    private fun restoreFromCloud(api: Api) {
        val done = java.util.concurrent.CountDownLatch(1)
        val ct = JSONArray(api.call("GET", "/rest/v1/ct_contacts?select=lookup,tags,note"))
        val calls = JSONArray(api.call("GET", "/rest/v1/ct_calls?select=key,note&note=neq."))
        val meta = JSONArray(api.call("GET", "/rest/v1/ct_meta?select=key,value&key=in.(templates,spam,tags)"))
        mainHandler.post {
            try {
                for (i in 0 until meta.length()) {
                    val m = meta.getJSONObject(i); val v = m.optJSONArray("value") ?: continue
                    val l = (0 until v.length()).map { v.optString(it) }.filter { it.isNotBlank() }
                    when (m.optString("key")) {
                        "templates" -> if (l.isNotEmpty()) Store.setTemplates(l)
                        "spam" -> if (l.isNotEmpty()) Store.setSpam(l, true)
                        "tags" -> l.forEach { Store.addTag(it) }
                    }
                }
                for (i in 0 until ct.length()) {
                    val o = ct.getJSONObject(i); val lk = o.optString("lookup"); if (lk.isEmpty()) continue
                    val tags = o.optJSONArray("tags")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
                    if (tags.isNotEmpty() && Store.tagsOf(lk).isEmpty()) Store.setTags(lk, tags)
                    val note = o.optString("note")
                    if (note.isNotBlank() && Store.note(lk).isBlank()) Store.setNote(lk, note)
                }
                for (i in 0 until calls.length()) {
                    val o = calls.getJSONObject(i); val k = o.optString("key"); val n = o.optString("note")
                    if (k.isNotEmpty() && n.isNotBlank() && Store.callNoteByKey(k).isBlank()) Store.setCallNoteKey(k, n)
                }
            } finally { done.countDown() }
        }
        done.await()
    }

    private fun q(s: String) = "\"" + s.replace("\"", "\\\"") + "\""
    private fun inList(l: Collection<String>) = l.joinToString(",") { Uri.encode(q(it)) }

    private fun run(c: Context) {
        Store.init(c)
        val api = creds(c)

        // 0) a fresh install (e.g. after the change of signing key): bring back tags, notes, call summaries, templates and
        //    the spam list from the cloud BEFORE anything is sent, so an empty phone never overwrites the web copy
        if (!prefs(c).contains("hashes") && !prefs(c).getBoolean("restored", false)) {
            runCatching { restoreFromCloud(api) }
            prefs(c).edit().putBoolean("restored", true).apply()
        }

        // 1) web -> phone
        val acts = JSONArray(api.call("GET", "/rest/v1/ct_actions?select=*&order=id"))
        val forcePush = HashSet<String>()      // contacts whose web copy may now be wrong: send them again
        if (acts.length() > 0) {
            // contact edits / deletions from the web: written to the phone's contacts here (not on the main thread)
            val byLookup by lazy { ContactsRepo.load(c).associateBy { it.lookup } }
            var touched = false
            for (i in 0 until acts.length()) {
                val a = acts.getJSONObject(i); val kind = a.optString("kind")
                if (kind != "edit" && kind != "delete") continue
                val p = a.optJSONObject("payload") ?: JSONObject(); val lk = p.optString("lookup")
                val ct = byLookup[lk]
                val ok = ct != null && (if (kind == "delete") DeleteAsk.ask(c, ct) else WebEdits.edit(c, ct, p))
                if (!ok) forcePush += lk
                touched = true
            }
            if (touched) mainHandler.post { runCatching { Repo.refresh(c) } }
            val ids = ArrayList<Long>()
            val applied = java.util.concurrent.CountDownLatch(1)
            mainHandler.post {
                try {
                    for (i in 0 until acts.length()) {
                        val a = acts.getJSONObject(i); ids += a.getLong("id")
                        val p = a.optJSONObject("payload") ?: JSONObject()
                        when (a.optString("kind")) {
                            "tags" -> Store.setTags(p.optString("lookup"), p.optJSONArray("tags")?.let { t -> (0 until t.length()).map { t.getString(it) } } ?: emptyList())
                            "note" -> Store.setNote(p.optString("lookup"), p.optString("text"))
                            "callnote" -> Store.setCallNoteKey(p.optString("key"), p.optString("text"))
                            "handled" -> Store.markHandled(norm(p.optString("number")))
                            "templates" -> Store.setTemplates(p.optJSONArray("list")?.let { t -> (0 until t.length()).map { t.getString(it) } } ?: emptyList())
                            "spam" -> Store.setSpam(listOf(norm(p.optString("number"))), p.optBoolean("on", true))
                        }
                    }
                } finally { applied.countDown() }
            }
            applied.await()
            ids.chunked(200).forEach { ch -> api.call("DELETE", "/rest/v1/ct_actions?id=in.(${ch.joinToString(",")})") }
        }

        // 2) phone -> web: contacts (only the ones that changed)
        val contacts = ContactsRepo.load(c).filter { !it.noName || it.phones.isNotEmpty() }
        val favOrder = Store.favOrder()
        val sp = prefs(c)
        val old = runCatching { JSONObject(sp.getString("hashes", "{}") ?: "{}") }.getOrDefault(JSONObject())
        forcePush.forEach { old.remove(it) }
        val now = System.currentTimeMillis()
        val rows = JSONArray(); val hashes = JSONObject()
        for (ct in contacts) {
            val row = JSONObject().put("lookup", ct.lookup).put("name", ct.name).put("nickname", ct.nickname)
                .put("phones", JSONArray().also { a -> ct.phones.forEach { a.put(JSONObject().put("n", it.number).put("l", it.label)) } })
                .put("emails", JSONArray().also { a -> ct.emails.forEach { a.put(JSONObject().put("a", it.address).put("l", it.label)) } })
                .put("starred", ct.starred).put("fav_index", favOrder.indexOf(ct.lookup).let { if (it < 0) 9999 else it })
                .put("birthday", ct.birthday).put("tags", JSONArray(Store.tagsOf(ct.lookup).toList())).put("note", Store.note(ct.lookup))
            val h = row.toString().hashCode().toString()
            hashes.put(ct.lookup, h)
            if (old.optString(ct.lookup) != h) rows.put(row.put("updated_at", now))
        }
        api.upsert("ct_contacts", "user_id,lookup", rows)
        // remove from the web every contact the phone no longer has — also ones left over from an earlier install or
        // whose key changed (the phone's own list of what it sent can miss them, and they'd show up twice on the web)
        val onServer = if (contacts.isEmpty()) emptyList() else runCatching {
            val a = JSONArray(api.call("GET", "/rest/v1/ct_contacts?select=lookup")); (0 until a.length()).map { a.getJSONObject(it).optString("lookup") }
        }.getOrDefault(emptyList())
        val gone = (old.keys().asSequence().toList() + onServer).toSet().filter { it.isNotEmpty() && !hashes.has(it) }
        gone.chunked(60).forEach { ch -> api.call("DELETE", "/rest/v1/ct_contacts?lookup=in.(${inList(ch)})") }

        // calls of the last 60 days
        val since = now - 60L * 24 * 3600_000
        val byNorm = HashMap<String, Contact>(); contacts.forEach { ct -> ct.norms.forEach { byNorm.putIfAbsent(it, ct) } }
        val calls = CallsRepo.load(c).filter { it.date >= since }
        val recs = RecRepo.match(calls.filter { it.wa == 0 }, RecRepo.load(c))
        val oldC = runCatching { JSONObject(sp.getString("callHashes", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val callRows = JSONArray(); val callHashes = JSONObject()
        for (k in calls) {
            val ct = byNorm[k.norm]
            val row = JSONObject().put("key", k.key).put("number", k.number).put("name", ct?.name ?: k.cachedName ?: "")
                .put("lookup", ct?.lookup ?: "").put("label", if (k.wa != 0) waLabel(k) else ct?.phones?.firstOrNull { it.norm == k.norm }?.label ?: "")
                .put("type", k.type).put("at", k.date).put("duration", k.duration).put("note", Store.callNoteByKey(k.key)).put("rec", recs[k.id] != null)
            val h = row.toString().hashCode().toString()
            callHashes.put(k.key, h)
            if (oldC.optString(k.key) != h) callRows.put(row)
        }
        api.upsert("ct_calls", "user_id,key", callRows)
        api.call("DELETE", "/rest/v1/ct_calls?at=lt.$since")

        // lists
        val pend = Repo.pendingOf(calls).map { p ->
            JSONObject().put("number", p.number).put("norm", p.norm).put("name", byNorm[p.norm]?.name ?: p.last.cachedName ?: "")
                .put("lookup", byNorm[p.norm]?.lookup ?: "").put("count", p.count).put("at", p.last.date)
        }
        val meta = JSONArray()
            .put(JSONObject().put("key", "pending").put("value", JSONArray(pend)).put("updated_at", now))
            .put(JSONObject().put("key", "templates").put("value", JSONArray(Store.templates())).put("updated_at", now))
            .put(JSONObject().put("key", "spam").put("value", JSONArray(Store.spamList())).put("updated_at", now))
            .put(JSONObject().put("key", "tags").put("value", JSONArray(Store.tags)).put("updated_at", now))
            .put(JSONObject().put("key", "synced").put("value", now).put("updated_at", now))
        api.upsert("ct_meta", "user_id,key", meta)

        sp.edit().putString("hashes", hashes.toString()).putString("callHashes", callHashes.toString()).apply()
    }
}
