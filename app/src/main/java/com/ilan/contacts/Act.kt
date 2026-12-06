package com.ilan.contacts

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Nickname

/** Actions that hand off to the phone / other apps. Calls always go through the phone's own in-call screen. */
object Act {
    const val MESSAGES = "com.ilan.messages"
    const val REMINDERS = "com.ilan.reminders"

    /** voicemail (long-press 1, like the Samsung keypad) */
    fun voicemail(ctx: android.content.Context) {
        runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_CALL, android.net.Uri.fromParts("voicemail", "", null)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_DIAL, android.net.Uri.fromParts("voicemail", "", null)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    fun call(ctx: Context, number: String) {
        if (number.isBlank()) return
        val uri = Uri.parse("tel:" + Uri.encode(number))
        val direct = Store.settings.directCall && has(ctx, Manifest.permission.CALL_PHONE)
        try { ctx.startActivity(Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri)) }
        catch (_: Exception) { runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, uri)) } }
    }

    /** opens the conversation in "ההודעות שלי" (falls back to any SMS app) */
    fun sms(ctx: Context, number: String, body: String = "") {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number)))
        if (body.isNotBlank()) i.putExtra("sms_body", body)
        try { ctx.startActivity(Intent(i).setPackage(MESSAGES)) }
        catch (_: Exception) { runCatching { ctx.startActivity(i) }.onFailure { toast(ctx, "לא נמצאה אפליקציית הודעות") } }
    }

    fun waUri(number: String, text: String = ""): Uri {
        var d = number.filter { it.isDigit() }
        if (d.startsWith("0")) d = "972" + d.substring(1)
        return Uri.parse("https://wa.me/$d" + if (text.isNotBlank()) "?text=" + Uri.encode(text) else "")
    }

    fun greeting(name: String) = "מזל טוב ${name.trim().substringBefore(' ')}! 🎂🎉 המון בריאות, אושר והצלחה"

    fun whatsapp(ctx: Context, number: String, text: String = "") {
        val i = Intent(Intent.ACTION_VIEW, waUri(number, text))
        try { ctx.startActivity(Intent(i).setPackage("com.whatsapp")) }
        catch (_: Exception) { runCatching { ctx.startActivity(i) } }
    }

    /** opens a NEW REMINDER in "סדר יום" (not a note). Time words like "מחר בבוקר" are understood there. */
    fun remind(ctx: Context, name: String, number: String, extra: String = "") {
        val who = name.ifBlank { number }
        val text = listOf("להתקשר ל$who", extra).filter { it.isNotBlank() }.joinToString(" ")
        val i = Intent().setClassName(REMINDERS, "$REMINDERS.MainActivity").putExtra("trTask", text)
        try { ctx.startActivity(i) } catch (_: Exception) { toast(ctx, "\"סדר יום\" לא מותקן") }
    }

    fun email(ctx: Context, address: String) {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(address)))
        try { ctx.startActivity(i) } catch (_: Exception) { toast(ctx, "לא נמצאה אפליקציית מייל") }
    }

    fun edit(ctx: Context, c: Contact) {
        val uri = ContactsContract.Contacts.getLookupUri(c.id, c.lookup)
        runCatching { ctx.startActivity(Intent(Intent.ACTION_EDIT, uri).putExtra("finishActivityOnSaveCompleted", true)) }
            .onFailure { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) } }
    }

    fun add(ctx: Context, number: String = "", name: String = "") {
        val i = Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
            .putExtra("finishActivityOnSaveCompleted", true)
        if (number.isNotBlank()) i.putExtra(ContactsContract.Intents.Insert.PHONE, number)
        if (name.isNotBlank()) i.putExtra(ContactsContract.Intents.Insert.NAME, name)
        runCatching { ctx.startActivity(i) }
    }

    private fun canWrite(ctx: Context): Boolean {
        if (has(ctx, Manifest.permission.WRITE_CONTACTS)) return true
        toast(ctx, "צריך הרשאה לעריכת אנשי קשר"); return false
    }

    fun setStar(ctx: Context, c: Contact, star: Boolean) {
        if (!canWrite(ctx)) return
        runCatching {
            ctx.contentResolver.update(ContactsContract.Contacts.CONTENT_URI,
                ContentValues().apply { put(ContactsContract.Contacts.STARRED, if (star) 1 else 0) },
                "${ContactsContract.Contacts._ID}=?", arrayOf(c.id.toString()))
        }
        Repo.refresh(ctx)
    }

    /** deletes the contact from the phone (and its account); our tags / note for it are removed too */
    fun delete(ctx: Context, c: Contact): Boolean {
        if (!canWrite(ctx)) return false
        val ok = runCatching { ctx.contentResolver.delete(ContactsContract.Contacts.getLookupUri(c.id, c.lookup), null, null) > 0 }.getOrDefault(false)
        if (ok) { Store.forgetContact(c.lookup); Repo.refresh(ctx) }
        return ok
    }

    private fun rawIds(ctx: Context, contactId: Long): List<Long> {
        val out = ArrayList<Long>()
        ctx.contentResolver.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts._ID),
            "${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0", arrayOf(contactId.toString()), null)?.use { c ->
            while (c.moveToNext()) out += c.getLong(0)
        }
        return out
    }

    /** nickname saved in the phone's contact (so Gemini understands "התקשר לאמא") */
    fun setNickname(ctx: Context, c: Contact, nick: String): Boolean {
        if (!canWrite(ctx)) return false
        return runCatching {
            val cr = ctx.contentResolver
            val old = ArrayList<Long>()
            cr.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data._ID),
                "${ContactsContract.Data.CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                arrayOf(c.id.toString(), Nickname.CONTENT_ITEM_TYPE), null)?.use { q -> while (q.moveToNext()) old += q.getLong(0) }
            old.forEach { cr.delete(ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, it), null, null) }
            if (nick.isNotBlank()) {
                val raw = rawIds(ctx, c.id).firstOrNull() ?: return false
                cr.insert(ContactsContract.Data.CONTENT_URI, ContentValues().apply {
                    put(ContactsContract.Data.RAW_CONTACT_ID, raw)
                    put(ContactsContract.Data.MIMETYPE, Nickname.CONTENT_ITEM_TYPE)
                    put(Nickname.NAME, nick.trim())
                    put(Nickname.TYPE, Nickname.TYPE_DEFAULT)
                })
            }
            Repo.refresh(ctx); true
        }.getOrDefault(false)
    }

    /** joins contacts into one (the phone keeps all their details; can be separated again in the phone's contacts) */
    fun merge(ctx: Context, group: List<Contact>): Boolean {
        if (!canWrite(ctx) || group.size < 2) return false
        return runCatching {
            val raws = group.map { rawIds(ctx, it.id) }
            val first = raws.first().firstOrNull() ?: return false
            val ops = ArrayList<ContentProviderOperation>()
            raws.flatten().filter { it != first }.forEach { r ->
                ops += ContentProviderOperation.newUpdate(ContactsContract.AggregationExceptions.CONTENT_URI)
                    .withValue(ContactsContract.AggregationExceptions.TYPE, ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER)
                    .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, first)
                    .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, r).build()
            }
            ctx.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            Repo.refresh(ctx); true
        }.getOrDefault(false)
    }
}
