package com.ilan.contacts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** UI state shared between screens, shortcuts and voice commands */
object Ui {
    var tab by mutableStateOf("keypad")       // keypad | recent | all | fav
    val dialState = mutableStateOf("")       // number typed on the keypad
    var q by mutableStateOf("")
    var rq by mutableStateOf("")               // search in the recent calls
    var recentFilter by mutableStateOf("all")  // all | missed | return | today | rec
    var tagFilter by mutableStateOf<String?>(null)
    var focusSearch by mutableIntStateOf(0)
    var cmd by mutableStateOf<Cmd?>(null)
    var heard by mutableStateOf("")
    // list positions kept here, so coming back from a contact page returns to the same place
    val allList = androidx.compose.foundation.lazy.LazyListState()
    val searchList = androidx.compose.foundation.lazy.LazyListState()
    val recentList = androidx.compose.foundation.lazy.LazyListState()
    val returnList = androidx.compose.foundation.lazy.LazyListState()
    val favGrid = androidx.compose.foundation.lazy.grid.LazyGridState()
    var listKey = ""; var searchKey = ""; var recentKey = "all|"
}

sealed class Cmd {
    /** kind: call | sms | remind | tag ; extra: message body / reminder time / tag name */
    data class Do(val kind: String, val who: List<Contact>, val extra: String, val spokenName: String) : Cmd()
    data object ShowReturn : Cmd()
    data object ShowToday : Cmd()
    data class Search(val q: String) : Cmd()
}

/** Hebrew voice commands, e.g. "התקשר לדני", "שלח הודעה לקרן שאני מאחר", "תזכיר לי להתקשר לאבי מחר",
 *  "תוסיף לדני תגית עבודה", "למי לא חזרתי", "מי התקשר היום" — anything else becomes a search */
object Voice {
    private val callVerbs = listOf("תתקשר", "התקשר", "להתקשר", "תחייג", "חייג", "לחייג", "תצלצל", "צלצל")
    private val smsVerbs = listOf("תשלח הודעה", "שלח הודעה", "לשלוח הודעה", "תכתוב הודעה", "כתוב הודעה", "הודעה")
    private val remindVerbs = listOf("תזכיר לי", "תזכורת", "להזכיר לי")
    private val tagVerbs = listOf("תוסיף", "הוסף", "תייג", "תתייג", "לתייג")

    fun parse(text: String): Cmd {
        val t = text.trim().replace(Regex("[?!.,]"), "").replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return Cmd.Search("")
        if (listOf("לא חזרתי", "להחזיר", "שלא נענו", "לחזור אליהם").any { t.contains(it) }) return Cmd.ShowReturn
        if (listOf("מי התקשר", "שיחות היום", "התקשרו היום").any { t.contains(it) }) return Cmd.ShowToday

        remindVerbs.firstOrNull { t.startsWith(it) }?.let { v ->
            var rest = t.removePrefix(v).trim()
            listOf("להתקשר", "לחזור", "להחזיר שיחה", "לטלפן").firstOrNull { rest.startsWith(it) }?.let { rest = rest.removePrefix(it).trim() }
            rest = rest.removePrefix("אל ").trim()
            val (who, extra, name) = split(rest)
            return Cmd.Do("remind", who, extra, name)
        }
        if (t.contains(" תגית ") || tagVerbs.any { t.startsWith("$it ") && t.contains("תגית") }) {
            val before = t.substringBefore("תגית").trim()
            val tag = t.substringAfter("תגית").trim()
            var namePart = before
            tagVerbs.firstOrNull { namePart.startsWith(it) }?.let { namePart = namePart.removePrefix(it).trim() }
            namePart = namePart.removePrefix("את ").trim()
            val (who, _, name) = split(namePart)
            return Cmd.Do("tag", who, tag, name)
        }
        smsVerbs.firstOrNull { t.startsWith(it) }?.let { v ->
            val (who, extra, name) = split(t.removePrefix(v).trim())
            return Cmd.Do("sms", who, extra, name)
        }
        callVerbs.firstOrNull { t.startsWith(it) }?.let { v ->
            var rest = t.removePrefix(v).trim().removePrefix("אל ").trim()
            if (rest.startsWith("ל ")) rest = rest.removePrefix("ל ")
            val (who, _, name) = split(rest)
            return Cmd.Do("call", who, "", name)
        }
        return Cmd.Search(t)
    }

    /** finds the longest leading words that name a contact; returns (matches, the rest, spoken name) */
    private fun split(rest: String): Triple<List<Contact>, String, String> {
        val w = rest.split(" ").filter { it.isNotBlank() }
        for (k in minOf(w.size, 4) downTo 1) {
            val name = w.take(k).joinToString(" ")
            val m = match(name)
            if (m.isNotEmpty()) return Triple(m.take(6), w.drop(k).joinToString(" "), name)
        }
        return Triple(emptyList(), rest, rest.removePrefix("ל"))
    }

    fun match(q0: String): List<Contact> {
        val q = q0.trim()
        if (q.isEmpty()) return emptyList()
        val cs = Repo.contacts.filter { !it.noName }
        fun level(q: String): List<Contact> {
            cs.filter { it.name.trim().equals(q, true) || it.nickname.equals(q, true) }.let { if (it.isNotEmpty()) return it }
            cs.filter { it.name.split(" ").any { w -> w.equals(q, true) } || it.nickname.split(" ").any { w -> w.equals(q, true) } }.let { if (it.isNotEmpty()) return it }
            return cs.filter { it.name.startsWith(q, true) || (it.nickname.isNotEmpty() && it.nickname.startsWith(q, true)) }
        }
        level(q).let { if (it.isNotEmpty()) return it }
        // Hebrew "ל" prefix: "לדני" -> "דני"
        if (q.startsWith("ל") && q.length > 2) level(q.substring(1)).let { if (it.isNotEmpty()) return it }
        return emptyList()
    }
}
