package com.ilan.contacts

import android.Manifest
import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email as CEmail
import android.provider.ContactsContract.CommonDataKinds.Event as CEvent
import android.provider.ContactsContract.CommonDataKinds.Nickname as CNick
import android.provider.ContactsContract.CommonDataKinds.Phone as CPhone
import android.provider.ContactsContract.CommonDataKinds.StructuredName as CName
import org.json.JSONArray
import org.json.JSONObject

/**
 * Contact edits / deletions made on the web page, applied to the phone's contacts on the next sync.
 * Only the parts that actually changed are rewritten. Runs on the sync thread.
 */
object WebEdits {
    private val PHONE_TYPES = intArrayOf(CPhone.TYPE_MOBILE, CPhone.TYPE_HOME, CPhone.TYPE_WORK, CPhone.TYPE_MAIN, CPhone.TYPE_OTHER,
        CPhone.TYPE_FAX_WORK, CPhone.TYPE_FAX_HOME, CPhone.TYPE_PAGER, CPhone.TYPE_WORK_MOBILE)
    private val EMAIL_TYPES = intArrayOf(CEmail.TYPE_HOME, CEmail.TYPE_WORK, CEmail.TYPE_OTHER, CEmail.TYPE_MOBILE)

    private fun canWrite(c: Context) = has(c, Manifest.permission.WRITE_CONTACTS)

    fun delete(c: Context, ct: Contact): Boolean {
        if (!canWrite(c)) return false
        val ok = runCatching { c.contentResolver.delete(ContactsContract.Contacts.getLookupUri(ct.id, ct.lookup), null, null) > 0 }.getOrDefault(false)
        if (ok) mainHandler.post { Store.forgetContact(ct.lookup) }
        return ok
    }

    /** payload: name, nickname, phones [{n,l}], emails [{a,l}], birthday */
    fun edit(c: Context, ct: Contact, p: JSONObject): Boolean {
        if (!canWrite(c)) return false
        return runCatching {
            val raws = rawIds(c, ct.id); val raw = raws.firstOrNull() ?: return false
            val ops = ArrayList<ContentProviderOperation>()
            val inRaws = "${ContactsContract.Data.RAW_CONTACT_ID} IN (${raws.joinToString(",")}) AND ${ContactsContract.Data.MIMETYPE}=?"
            fun clear(mime: String, extra: String = "", args: Array<String> = emptyArray()) =
                ops.add(ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI).withSelection(inRaws + extra, arrayOf(mime, *args)).build())
            fun insert(mime: String, vararg kv: Pair<String, Any?>) = ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, raw).withValue(ContactsContract.Data.MIMETYPE, mime)
                .apply { kv.forEach { (k, v) -> withValue(k, v) } }.build())

            if (p.has("name")) {
                val name = p.optString("name").trim()
                if (name.isNotEmpty() && name != ct.name) { clear(CName.CONTENT_ITEM_TYPE); insert(CName.CONTENT_ITEM_TYPE, CName.DISPLAY_NAME to name) }
            }
            if (p.has("nickname")) {
                val nick = p.optString("nickname").trim()
                if (nick != ct.nickname) { clear(CNick.CONTENT_ITEM_TYPE); if (nick.isNotEmpty()) insert(CNick.CONTENT_ITEM_TYPE, CNick.NAME to nick, CNick.TYPE to CNick.TYPE_DEFAULT) }
            }
            p.optJSONArray("phones")?.let { a ->
                val want = list(a, "n").filter { it.first.isNotBlank() }
                if (want != ct.phones.map { it.number.trim() to it.label }) {
                    clear(CPhone.CONTENT_ITEM_TYPE)
                    want.forEach { (n, l) -> val t = typeFor(c, l, PHONE_TYPES, true)
                        insert(CPhone.CONTENT_ITEM_TYPE, CPhone.NUMBER to n, CPhone.TYPE to t, CPhone.LABEL to if (t == CPhone.TYPE_CUSTOM) l else null) }
                }
            }
            p.optJSONArray("emails")?.let { a ->
                val want = list(a, "a").filter { it.first.isNotBlank() }
                if (want != ct.emails.map { it.address.trim() to it.label }) {
                    clear(CEmail.CONTENT_ITEM_TYPE)
                    want.forEach { (e, l) -> val t = typeFor(c, l, EMAIL_TYPES, false)
                        insert(CEmail.CONTENT_ITEM_TYPE, CEmail.ADDRESS to e, CEmail.TYPE to t, CEmail.LABEL to if (t == CEmail.TYPE_CUSTOM) l else null) }
                }
            }
            if (p.has("birthday")) {
                val b = p.optString("birthday").trim()
                if (b != ct.birthday) {
                    clear(CEvent.CONTENT_ITEM_TYPE, " AND ${CEvent.TYPE}=?", arrayOf(CEvent.TYPE_BIRTHDAY.toString()))
                    if (b.isNotEmpty()) insert(CEvent.CONTENT_ITEM_TYPE, CEvent.START_DATE to b, CEvent.TYPE to CEvent.TYPE_BIRTHDAY)
                }
            }
            if (ops.isNotEmpty()) c.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        }.getOrDefault(false)
    }

    private fun list(a: JSONArray, key: String) = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { it.optString(key).trim() to it.optString("l").trim() }

    /** the phone's label text (e.g. "נייד") back to its type; anything else becomes a custom label */
    private fun typeFor(c: Context, label: String, types: IntArray, phone: Boolean): Int {
        if (label.isBlank()) return if (phone) CPhone.TYPE_MOBILE else CEmail.TYPE_HOME
        for (t in types) {
            val l = runCatching { (if (phone) CPhone.getTypeLabel(c.resources, t, null) else CEmail.getTypeLabel(c.resources, t, null)).toString() }.getOrDefault("")
            if (l.equals(label, true)) return t
        }
        return if (phone) CPhone.TYPE_CUSTOM else CEmail.TYPE_CUSTOM
    }

    private fun rawIds(c: Context, contactId: Long): List<Long> {
        val out = ArrayList<Long>()
        c.contentResolver.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts._ID),
            "${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0", arrayOf(contactId.toString()), null)?.use { q ->
            while (q.moveToNext()) out += q.getLong(0)
        }
        return out
    }
}
