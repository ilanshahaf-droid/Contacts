package com.ilan.contacts

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** space the floating bottom bar takes (measured, incl. the system navigation bar) */
val LocalBottomSpace = compositionLocalOf { 150.dp }

@Composable
fun HomeScreen(
    onContact: (String) -> Unit, onNumber: (String) -> Unit, onVoice: () -> Unit,
    onClean: () -> Unit, onSettings: () -> Unit, onRecordings: () -> Unit
) {
    val pal = LocalPal.current
    val pending = Repo.pending()
    val unseen = Repo.calls.count { it.type == android.provider.CallLog.Calls.MISSED_TYPE && it.date > Store.missedSeenAt() }
    val density = LocalDensity.current
    var pillH by remember { mutableStateOf(150.dp) }
    Box(Modifier.fillMaxSize().background(pal.bg)) {
        CompositionLocalProvider(LocalBottomSpace provides pillH + 6.dp) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            val menu: @Composable () -> Unit = { TopActions(onVoice, onClean, onSettings, onRecordings) }
            when (Ui.tab) {
                "keypad" -> KeypadTab(onContact, onNumber)
                "recent" -> RecentTab(pending, onContact, onNumber, menu)
                "fav" -> FavoritesTab(onContact, onNumber, menu)
                else -> ContactsTab(onContact, onNumber, menu)
            }
        }
        }
        BottomPill(Ui.tab, if (Ui.tab == "recent") 0 else unseen, Modifier.align(Alignment.BottomCenter).onSizeChanged { pillH = with(density) { it.height.toDp() } }) { Ui.tab = it; Store.setLastTab(it) }
    }
}

@Composable
private fun TopActions(onVoice: () -> Unit, onClean: () -> Unit, onSettings: () -> Unit, onRecordings: () -> Unit) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    IconButton(onClick = onVoice) { Icon(painterResource(R.drawable.ic_mic), "פקודה קולית", tint = MaterialTheme.colorScheme.primary) }
    Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "תפריט") }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text("איש קשר חדש") }, onClick = { menu = false; Act.add(ctx) })
            DropdownMenuItem(text = { Text("הקלטות שיחה") }, onClick = { menu = false; onRecordings() })
            DropdownMenuItem(text = { Text("ניקוי וכפילויות") }, onClick = { menu = false; onClean() })
            DropdownMenuItem(text = { Text("הגדרות") }, onClick = { menu = false; onSettings() })
        }
    }
}

// ---------------------------------------------------------------- floating bottom bar (like the phone app)

@Composable
fun BottomPill(tab: String, pending: Int, modifier: Modifier, onTab: (String) -> Unit) {
    val pal = LocalPal.current
    val items = listOf(
        Triple("keypad", "לוח מקשים", R.drawable.ic_dialpad),
        Triple("recent", "אחרונים", R.drawable.ic_recents),
        Triple("all", "אנשי קשר", R.drawable.ic_person),
        Triple("fav", "מועדפים", 0)
    )
    Row(modifier.navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth()
        .shadow(12.dp, RoundedCornerShape(36.dp), ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
        .clip(RoundedCornerShape(36.dp)).background(pal.bar).padding(6.dp)) {
        items.forEach { (k, label, icon) ->
            val sel = tab == k
            Column(Modifier.weight(1f).clip(RoundedCornerShape(30.dp)).background(if (sel) pal.barSel else Color.Transparent)
                .clickable { onTab(k) }.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box {
                    if (icon != 0) Icon(painterResource(icon), null, Modifier.size(25.dp), tint = MaterialTheme.colorScheme.onSurface)
                    else Icon(Icons.Filled.Star, null, Modifier.size(25.dp), tint = MaterialTheme.colorScheme.onSurface)
                    if (k == "recent" && pending > 0) Box(Modifier.align(Alignment.TopEnd).offset(x = 12.dp, y = (-5).dp).size(17.dp).clip(CircleShape).background(MissedRed),
                        contentAlignment = Alignment.Center) { Text("$pending", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                }
                Spacer(Modifier.height(3.dp))
                Text(label, fontSize = 13.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (sel) 1f else 0.75f), maxLines = 1)
            }
        }
    }
}

// ---------------------------------------------------------------- keypad

private val KEYS = listOf(
    listOf(Triple("1", "", ""), Triple("2", "ABC", "דהו"), Triple("3", "DEF", "אבג")),
    listOf(Triple("4", "GHI", "מםנן"), Triple("5", "JKL", "יכךל"), Triple("6", "MNO", "זחט")),
    listOf(Triple("7", "PQRS", "רשת"), Triple("8", "TUV", "צץק"), Triple("9", "WXYZ", "סעפף")),
    listOf(Triple("*", "", ""), Triple("0", "+", ""), Triple("#", "", ""))
)

private fun phoneMatches(number: String, norm: String, d: String): Boolean {
    if (d.length < 2) return false
    val pd = number.filter { it.isDigit() }
    return pd.contains(d) || (norm.isNotEmpty() && ("0$norm").contains(d)) || (d.startsWith("972") && d.length > 4 && norm.contains(d.drop(3)))
}

/** Samsung's own font (SamsungOne) when the phone has it, otherwise the regular one */
private val KeyFont: androidx.compose.ui.text.font.FontFamily by lazy {
    val def = android.graphics.Typeface.DEFAULT
    val t = listOf("sec", "samsungone", "sec-roboto-light").map { android.graphics.Typeface.create(it, android.graphics.Typeface.NORMAL) }.firstOrNull { it != def && it != android.graphics.Typeface.SANS_SERIF }
    if (t != null) androidx.compose.ui.text.font.FontFamily(t) else androidx.compose.ui.text.font.FontFamily.Default
}

/**
 * The 12 keys, laid out like Samsung's keypad. Every key has the same slots, and each digit is placed by its baseline
 * (not centred), so all digits stand on exactly one line whatever the glyph or font. Sizes are fixed (don't grow with
 * the phone's font size), like the phone's own dialer.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeypadGrid(onPress: (String) -> Unit, onLong: (String) -> Unit) {
    val pal = LocalPal.current
    val ink = MaterialTheme.colorScheme.onSurface
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val digitSize = with(dens) { 40.dp.toSp() }
    val letterSize = with(dens) { 13.dp.toSp() }
    KEYS.forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            row.forEach { (d, latin, heb) ->
                Box(Modifier.size(width = 96.dp, height = 80.dp).clip(RoundedCornerShape(40.dp))
                    .combinedClickable(onClick = { onPress(d) }, onLongClick = { onLong(d) })) {
                    if (d == "*") StarGlyph(ink, Modifier.align(Alignment.TopCenter).padding(top = KEY_BASE - KEY_CAP / 2 - 13.dp).size(26.dp))
                    else OnBaseline(d, digitSize, ink, KEY_BASE, KeyFont)
                    if (d == "1") Icon(painterResource(R.drawable.ic_voicemail), "תא קולי", tint = pal.sub,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = KEY_BASE + 8.dp).size(width = 22.dp, height = 12.dp))
                    else {
                        if (latin.isNotEmpty()) OnBaseline(latin, letterSize, pal.sub, KEY_BASE + 16.dp, KeyFont)
                        if (heb.isNotEmpty()) OnBaseline(heb, letterSize, pal.sub, KEY_BASE + 31.dp, null)
                    }
                }
            }
        }
    }
}
private val KEY_BASE = 44.dp      // digit baseline, from the top of the key
private val KEY_CAP = 28.dp       // height of a digit (40dp font)

/** Text whose baseline sits exactly [baseline] from the top of the parent box, centred horizontally */
@Composable
private fun OnBaseline(text: String, size: androidx.compose.ui.unit.TextUnit, color: Color, baseline: androidx.compose.ui.unit.Dp, font: androidx.compose.ui.text.font.FontFamily?) {
    Text(text, fontSize = size, color = color, fontFamily = font, maxLines = 1, softWrap = false,
        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
        modifier = Modifier.layout { m, c ->
            val p = m.measure(androidx.compose.ui.unit.Constraints())
            val fb = p[androidx.compose.ui.layout.FirstBaseline]
            val w = c.maxWidth
            layout(w, c.maxHeight) { p.place((w - p.width) / 2, baseline.roundToPx() - fb) }
        })
}

/** "*" drawn as a six-armed star the size of a digit (the font's asterisk is small and sits high) */
@Composable
private fun StarGlyph(color: Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val r = size.minDimension / 2f; val c = center; val w = 2.5.dp.toPx()
        for (deg in listOf(90.0, 30.0, 150.0)) {
            val a = Math.toRadians(deg); val dx = (kotlin.math.cos(a) * r).toFloat(); val dy = (kotlin.math.sin(a) * r).toFloat()
            drawLine(color, androidx.compose.ui.geometry.Offset(c.x - dx, c.y - dy), androidx.compose.ui.geometry.Offset(c.x + dx, c.y + dy), w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}

private fun tight(lh: androidx.compose.ui.unit.TextUnit) = TextStyle(lineHeight = lh, platformStyle = PlatformTextStyle(includeFontPadding = false))

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeypadTab(onContact: (String) -> Unit, onNumber: (String) -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    val haptic = LocalHapticFeedback.current
    val clip = LocalClipboardManager.current
    val tone = remember { runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 55) }.getOrNull() }
    DisposableEffect(Unit) { onDispose { runCatching { tone?.release() } } }
    var num by Ui.dialState
    val digits = num.filter { it.isDigit() }

    fun press(k: String) {
        num += k
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val t = when (k) { "*" -> ToneGenerator.TONE_DTMF_S; "#" -> ToneGenerator.TONE_DTMF_P; "+" -> -1; else -> ToneGenerator.TONE_DTMF_0 + k.toInt() }
        if (t >= 0 && Store.settings.dialTones) runCatching { tone?.startTone(t, 120) }
    }

    val matchContacts = if (digits.length < 2) emptyList() else Repo.contacts.filter { c -> c.phones.any { phoneMatches(it.number, it.norm, digits) } }.take(30)
    val known = matchContacts.flatMap { it.norms }.toSet()
    val matchCalls = if (digits.length < 2) emptyList() else Repo.calls.filter { it.norm.isNotEmpty() && it.norm !in known && Repo.contactFor(it.norm) == null && phoneMatches(it.number, it.norm, digits) }
        .distinctBy { it.norm }.take(10)
    val exact = Repo.contactFor(norm(num))

    Column(Modifier.fillMaxSize().padding(bottom = LocalBottomSpace.current)) {
        // suggestions
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (matchContacts.isEmpty() && matchCalls.isEmpty()) {
            } else LazyColumn(Modifier.fillMaxSize(), reverseLayout = true, contentPadding = PaddingValues(vertical = 8.dp)) {
                val rows = matchContacts.map { c -> Triple(c.name, c.phones.first { phoneMatches(it.number, it.norm, digits) }.number, c) } +
                    matchCalls.map { Triple("", it.number, null) }
                itemsIndexed(rows) { i, (name, number, c) ->
                    Column(Modifier.groupItem(first = i == rows.size - 1, last = i == 0)) {
                        Row(Modifier.fillMaxWidth().clickable { if (c != null) onContact(c.lookup) else onNumber(number) }.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Avatar(name, c?.photo, c?.lookup ?: norm(number), 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name.ifBlank { fmtNum(number) }, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (name.isNotBlank()) Text(fmtNum(number), fontSize = 13.sp, color = pal.sub)
                            }
                            IconButton(onClick = { Act.call(ctx, number) }) { Icon(Icons.Filled.Call, "התקשר", tint = InGreen) }
                        }
                        if (i != 0) RowDivider(66.dp)
                    }
                }
            }
        }
        // number display
        Text(num, Modifier.fillMaxWidth().padding(horizontal = 20.dp)
            .combinedClickable(onClick = {}, onLongClick = {
                val t = clip.getText()?.text?.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
                if (!t.isNullOrEmpty()) num = t
            }),
            style = TextStyle(textDirection = TextDirection.Ltr), fontSize = if (num.length > 13) 28.sp else 36.sp, fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center, maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
        Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
            when {
                exact != null -> Text(exact.name, color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { onContact(exact.lookup) })
                digits.length >= 3 -> Row {
                    TextButton(onClick = { Act.add(ctx, num) }) { Text("הוסף לאנשי קשר") }
                    TextButton(onClick = { Act.sms(ctx, num) }) { Text("שלח הודעה") }
                }
            }
        }
        // keys (always left-to-right, like any phone)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 40.dp)) {
                KeypadGrid(onPress = { press(it) }, onLong = { d -> when (d) { "0" -> press("+"); "1" -> Act.voicemail(ctx); else -> press(d) } })
                Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(92.dp, 62.dp), contentAlignment = Alignment.Center) {
                        if (digits.length >= 3) IconButton(onClick = { Act.sms(ctx, num) }) { Icon(painterResource(R.drawable.ic_chat), "הודעה", tint = OutBlue) }
                    }
                    Box(Modifier.size(68.dp).clip(CircleShape).background(InGreen).clickable {
                        if (num.isBlank()) Repo.calls.firstOrNull { it.outgoing && it.number.isNotBlank() }?.let { num = it.number }
                        else Act.call(ctx, num)
                    }, contentAlignment = Alignment.Center) { Icon(Icons.Filled.Call, "חייג", tint = Color.White, modifier = Modifier.size(32.dp)) }
                    Box(Modifier.size(92.dp, 62.dp).clip(RoundedCornerShape(31.dp))
                        .combinedClickable(onClick = { num = num.dropLast(1) }, onLongClick = { num = "" }), contentAlignment = Alignment.Center) {
                        if (num.isNotEmpty()) Icon(painterResource(R.drawable.ic_backspace), "מחק", tint = pal.sub, modifier = Modifier.size(26.dp))
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- recent calls

private data class CallGroup(val calls: List<Call>) { val first get() = calls.first() }

private fun groupCalls(list: List<Call>): List<CallGroup> {
    val groups = ArrayList<CallGroup>()
    var cur = ArrayList<Call>()
    val day = SimpleDateFormat("yyyyMMdd", Locale.US)
    for (c in list) {
        val p = cur.lastOrNull()
        val same = p != null && p.norm == c.norm && p.norm.isNotEmpty() && day.format(Date(p.date)) == day.format(Date(c.date)) &&
            p.missed == c.missed && p.wa == c.wa && Repo.recOf[c.id] == null && Repo.recOf[p.id] == null
        if (same) cur += c else { if (cur.isNotEmpty()) groups += CallGroup(cur); cur = arrayListOf(c) }
    }
    if (cur.isNotEmpty()) groups += CallGroup(cur)
    return groups
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentTab(pending: List<Pending>, onContact: (String) -> Unit, onNumber: (String) -> Unit, menu: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    var noteFor by remember { mutableStateOf<Call?>(null) }
    var openRec by remember { mutableStateOf<Long?>(null) }
    // missed calls newer than this are marked "new" while you look at them; opening the tab marks them seen
    val prevSeen = remember { Store.missedSeenAt() }
    LaunchedEffect(Unit) { Notifs.missedSeen(ctx.applicationContext) }
    BigHeader("אחרונים", "${Repo.calls.count { isToday(it.date) }} שיחות היום") { menu() }
    // search: name, number (any part of it), the call's summary or the number's label
    TextField(
        value = Ui.rq, onValueChange = { Ui.rq = it },
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
        placeholder = { Text("חיפוש שם, מספר או סיכום שיחה") },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { if (Ui.rq.isNotEmpty()) IconButton(onClick = { Ui.rq = "" }) { Icon(Icons.Filled.Close, "נקה") } },
        singleLine = true, shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(focusedContainerColor = pal.card, unfocusedContainerColor = pal.card,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent)
    )
    val rq = Ui.rq.trim()
    val rqDigits = rq.filter { it.isDigit() }.let { d -> if (d.startsWith("972")) "0" + d.drop(3) else d }
    fun hit(c: Call): Boolean = rq.isEmpty() || Repo.nameFor(c).contains(rq, true) ||
        (rqDigits.length >= 2 && rq.none { it.isLetter() } && (c.number.filter { it.isDigit() }.contains(rqDigits) || ("0" + c.norm).contains(rqDigits))) ||
        Store.callNote(c).contains(rq, true) || Repo.labelFor(c).contains(rq, true)
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val f = listOf("all" to "הכל", "missed" to "שלא נענו", "return" to (if (pending.isEmpty()) "להחזיר" else "להחזיר · ${pending.size}"),
            "today" to "היום", "rec" to "מוקלטות")
        items(f) { (k, l) -> TagChip(l, Ui.recentFilter == k) { Ui.recentFilter = k } }
    }
    Spacer(Modifier.height(4.dp))
    if (!Repo.loaded) return
    if (Ui.recentFilter == "return") { ReturnList(pending.filter { hit(it.last) }, onContact, onNumber); return }
    val list = when (Ui.recentFilter) {
        "missed" -> Repo.calls.filter { it.missed }
        "today" -> Repo.calls.filter { isToday(it.date) }
        "rec" -> Repo.calls.filter { Repo.recOf[it.id] != null }
        else -> Repo.calls
    }.filter { hit(it) }.take(700)
    val groups = groupCalls(list)
    if (groups.isEmpty()) { EmptyText(when { rq.isNotEmpty() -> "לא נמצאו שיחות ל\"$rq\""
        Ui.recentFilter == "rec" -> "לא נמצאו שיחות מוקלטות\n(צריך לאשר גישה לקבצי שמע)"; else -> "אין שיחות להצגה" }); return }
    val byDay = groups.groupBy { dayLabel(it.first.date) }
    val listKey = Ui.recentFilter + "|" + rq
    LaunchedEffect(listKey) { if (Ui.recentKey != listKey) { Ui.recentKey = listKey; Ui.recentList.scrollToItem(0) } }
    LazyColumn(Modifier.fillMaxSize(), state = Ui.recentList, contentPadding = PaddingValues(bottom = LocalBottomSpace.current)) {
        byDay.forEach { (day, gs) ->
            item(key = "d$day") { DayHeader(day) }
            itemsIndexed(gs, key = { _, g -> "g" + g.first.id }) { i, g ->
                val c = g.first
                val contact = Repo.contactFor(c.norm)
                val rec = Repo.recOf[c.id]
                val note = g.calls.firstNotNullOfOrNull { Store.callNote(it).takeIf { n -> n.isNotBlank() } }
                Column(Modifier.groupItem(i == 0, i == gs.size - 1)) {
                    Row(Modifier.fillMaxWidth()
                        .combinedClickable(onClick = { if (contact != null) onContact(contact.lookup) else if (c.number.isNotBlank()) onNumber(c.number) },
                            onLongClick = { noteFor = c })
                        .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(contact?.name ?: "", contact?.photo, contact?.lookup ?: c.norm, 44.dp)
                        Spacer(Modifier.width(12.dp))
                        // a missed call is red only until you've seen it (it was in the list the last time you opened it)
                        val newMissed = c.missed && c.type == android.provider.CallLog.Calls.MISSED_TYPE && c.date > prevSeen
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(Repo.nameFor(c) + (if (g.calls.size > 1) "  (${g.calls.size})" else ""), fontSize = 16.sp,
                                    color = if (newMissed) MissedRed else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                                if (Store.isSpam(c.norm)) { Spacer(Modifier.width(6.dp)); SpamBadge() }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (newMissed) {
                                    Text("חדש", fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.Bold,
                                        modifier = Modifier.background(MissedRed, RoundedCornerShape(50)).padding(horizontal = 6.dp))
                                    Spacer(Modifier.width(5.dp))
                                }
                                CallTypeIcon(c, 14.dp); Spacer(Modifier.width(4.dp))
                                Text(listOf(hm(c.date), Repo.labelFor(c), fmtDur(c.duration)).filter { it.isNotBlank() }.joinToString(" · "),
                                    fontSize = 13.sp, color = pal.sub, maxLines = 1)
                            }
                            if (note != null) Text("📝 $note", fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = pal.sub)
                        }
                        if (rec != null) MicButton(openRec == c.id) { openRec = if (openRec == c.id) null else c.id }
                        if (c.number.isNotBlank()) {
                            if (c.wa != 0) IconButton(onClick = { Act.whatsapp(ctx, c.number) }) { Icon(painterResource(R.drawable.ic_wa), "וואטסאפ", tint = WaGreen) }
                            else IconButton(onClick = { Act.call(ctx, c.number) }) { Icon(Icons.Filled.Call, "התקשר", tint = InGreen) }
                        }
                    }
                    if (rec != null && openRec == c.id) RecPlayer(rec, c) { openRec = null }
                    if (i != gs.size - 1) RowDivider()
                }
            }
        }
        item { Text("לחיצה ארוכה על שיחה — הוספת סיכום", fontSize = 12.sp, color = pal.sub,
            modifier = Modifier.fillMaxWidth().padding(16.dp), textAlign = TextAlign.Center) }
    }
    noteFor?.let { CallNoteDialog(it) { noteFor = null } }
}

@Composable
fun ReturnList(pending: List<Pending>, onContact: (String) -> Unit, onNumber: (String) -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    if (pending.isEmpty()) { EmptyText("אין שיחות שמחכות לך 🎉\nכל השיחות שלא נענו מ-${Store.settings.returnDays} הימים האחרונים כבר טופלו"); return }
    LazyColumn(Modifier.fillMaxSize(), state = Ui.returnList, contentPadding = PaddingValues(top = 8.dp, bottom = LocalBottomSpace.current), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(pending, key = { it.norm }) { p ->
            val contact = Repo.contactFor(p.norm)
            val name = contact?.name ?: Repo.nameFor(p.last)
            CardBox {
                Row(Modifier.fillMaxWidth().clickable { if (contact != null) onContact(contact.lookup) else onNumber(p.number) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Avatar(contact?.name ?: "", contact?.photo, contact?.lookup ?: p.norm, 46.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text((if (p.count > 1) "${p.count} שיחות שלא נענו" else "שיחה שלא נענתה") + (if (p.last.wa != 0) " בוואטסאפ" else "") + " · " + ago(p.last.date), fontSize = 13.sp, color = MissedRed)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallAction("התקשר", InGreen, Modifier.weight(1f), { Icon(Icons.Filled.Call, null, tint = InGreen, modifier = Modifier.size(17.dp)) }) { Act.call(ctx, p.number) }
                    if (p.last.wa != 0) SmallAction("וואטסאפ", WaGreen, Modifier.weight(1f), { Icon(painterResource(R.drawable.ic_wa), null, tint = WaGreen, modifier = Modifier.size(17.dp)) }) { Act.whatsapp(ctx, p.number) }
                    else SmallAction("הודעה", OutBlue, Modifier.weight(1f), { Icon(painterResource(R.drawable.ic_chat), null, tint = OutBlue, modifier = Modifier.size(17.dp)) }) { Act.sms(ctx, p.number) }
                    SmallAction("תזכורת", Amber, Modifier.weight(1f), { Icon(painterResource(R.drawable.ic_alarm), null, tint = Amber, modifier = Modifier.size(17.dp)) }) {
                        Act.remind(ctx, contact?.name ?: "", p.number); Store.markHandled(p.norm)
                    }
                    SmallAction("טופל", pal.sub, Modifier.weight(1f), { Icon(Icons.Filled.Check, null, tint = pal.sub, modifier = Modifier.size(17.dp)) }) { Store.markHandled(p.norm) }
                }
            }
        }
        item { Text("נעלם מהרשימה לבד כשחוזרים אליו או כשהוא עונה לשיחה", fontSize = 12.sp, color = pal.sub,
            modifier = Modifier.fillMaxWidth().padding(8.dp), textAlign = TextAlign.Center) }
    }
}

@Composable
fun SmallAction(label: String, color: Color, modifier: Modifier, icon: @Composable () -> Unit, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).clickable(onClick = onClick).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        icon(); Spacer(Modifier.width(4.dp)); Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

@Composable
fun EmptyText(t: String) {
    Box(Modifier.fillMaxSize().padding(30.dp), contentAlignment = Alignment.Center) {
        Text(t, textAlign = TextAlign.Center, color = LocalPal.current.sub, fontSize = 16.sp, lineHeight = 24.sp)
    }
}

// ---------------------------------------------------------------- favourites

@Composable
fun FavoritesTab(onContact: (String) -> Unit, onNumber: (String) -> Unit, menu: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    val order = Store.favOrder()
    val favs = Repo.contacts.filter { it.starred }.sortedBy { c -> order.indexOf(c.lookup).let { if (it < 0) Int.MAX_VALUE else it } }
    val reorder = remember { Reorder(canMove = { (it as String).startsWith("f") }, onMove = { from, to ->
        val cur = Repo.contacts.filter { it.starred }.sortedBy { c -> Store.favOrder().indexOf(c.lookup).let { if (it < 0) Int.MAX_VALUE else it } }.map { it.lookup }
        val a = cur.indexOf((from as String).drop(1)); val b = cur.indexOf((to as String).drop(1))
        if (a >= 0 && b >= 0) Store.setFavOrder(cur.moved(a, b))
    }) }
    val since = System.currentTimeMillis() - 30L * 24 * 3600_000
    val favNorms = favs.flatMap { it.norms }.toSet()
    val frequent = Repo.calls.filter { it.date >= since && it.norm.isNotEmpty() && it.norm !in favNorms }
        .groupingBy { it.norm }.eachCount().entries.sortedByDescending { it.value }.take(6).map { it.key }
    BigHeader("מועדפים", if (favs.isEmpty()) "" else "${favs.size} אנשי קשר") { menu() }
    if (!Repo.loaded) return
    val bdays = Repo.contacts.filter { !it.noName && it.birthday.isNotBlank() }
        .mapNotNull { c -> bdayNext(c.birthday)?.let { (d, age) -> Triple(c, d, age) } }.filter { it.second <= 14 }.sortedBy { it.second }.take(8)
    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), state = Ui.favGrid, contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = LocalBottomSpace.current)) {
        if (bdays.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { BirthdaysCard(bdays, onContact) }
        if (favs.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("עוד אין מועדפים — פתח איש קשר ולחץ על הכוכב ⭐", Modifier.padding(24.dp), textAlign = TextAlign.Center, color = pal.sub)
        }
        items(favs, key = { "f" + it.lookup }) { c ->
            val k = "f" + c.lookup
            FavTile(c.name, c.photo, c.lookup, Repo.eventFor(c) != null, onClick = { onContact(c.lookup) },
                onCall = { c.phones.firstOrNull()?.let { Act.call(ctx, it.number) } },
                modifier = (if (reorder.key == k) Modifier else Modifier.animateItem()).reorderItem(reorder, k))
        }
        if (favs.size > 1) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("לחיצה ארוכה וגרירה — שינוי הסדר", fontSize = 12.sp, color = pal.sub, textAlign = TextAlign.Center, modifier = Modifier.padding(6.dp))
        }
        if (frequent.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { DayHeader("בשימוש תדיר") }
            items(frequent, key = { "q$it" }) { n ->
                val c = Repo.contactFor(n)
                val call = Repo.calls.first { it.norm == n }
                FavTile(c?.name ?: Repo.nameFor(call), c?.photo, c?.lookup ?: n, false,
                    onClick = { if (c != null) onContact(c.lookup) else onNumber(call.number) }, onCall = { Act.call(ctx, call.number) })
            }
        }
    }
}

@Composable
fun SpamBadge() {
    Text("ספאם", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold,
        modifier = Modifier.background(MissedRed, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 1.dp))
}

/** upcoming birthdays (14 days), with a WhatsApp greeting button */
@Composable
fun BirthdaysCard(list: List<Triple<Contact, Int, Int?>>, onContact: (String) -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    Column(Modifier.padding(5.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(pal.card).padding(vertical = 6.dp)) {
        Text("🎂 ימי הולדת קרובים", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = pal.sub, modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 2.dp))
        list.forEachIndexed { i, (c, days, age) ->
            Row(Modifier.fillMaxWidth().clickable { onContact(c.lookup) }.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Avatar(c.name, c.photo, c.lookup, 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val whenTxt = when (days) { 0 -> "היום! 🎉"; 1 -> "מחר"; else -> "בעוד $days ימים" }
                    Text(listOf(whenTxt, bdayText(c.birthday), age?.let { "חוגג/ת $it" } ?: "").filter { it.isNotBlank() }.joinToString(" · "),
                        fontSize = 12.sp, color = if (days == 0) MissedRed else pal.sub)
                }
                c.phones.firstOrNull()?.let { p ->
                    TextButton(onClick = { Act.whatsapp(ctx, p.number, Act.greeting(c.name)) }) { Text(if (days == 0) "ברכה 🎉" else "ברכה") }
                }
            }
            if (i != list.size - 1) RowDivider(64.dp)
        }
    }
}

@Composable
fun FavTile(name: String, photo: String?, key: String, meetingToday: Boolean, onClick: () -> Unit, onCall: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(5.dp).clip(RoundedCornerShape(22.dp)).background(LocalPal.current.card).clickable(onClick = onClick).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Avatar(name, photo, key, 68.dp)
            Box(Modifier.align(Alignment.BottomEnd).size(26.dp).clip(CircleShape).background(InGreen).clickable(onClick = onCall),
                contentAlignment = Alignment.Center) { Icon(Icons.Filled.Call, "התקשר", tint = Color.White, modifier = Modifier.size(15.dp)) }
            if (meetingToday) Box(Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(Amber),
                contentAlignment = Alignment.Center) { Icon(Icons.Filled.DateRange, "פגישה היום", tint = Color.White, modifier = Modifier.size(13.dp)) }
        }
        Spacer(Modifier.height(8.dp))
        Text(name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

// ---------------------------------------------------------------- all contacts (A-Z) + search

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContactsTab(onContact: (String) -> Unit, onNumber: (String) -> Unit, menu: @Composable () -> Unit) {
    val pal = LocalPal.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Ui.focusSearch) { if (Ui.focusSearch > 0) runCatching { focus.requestFocus() } }
    val withName = Repo.contacts.filter { !it.noName }
    BigHeader("אנשי קשר", if (Repo.loaded) "${withName.size} אנשי קשר" else "") { menu() }
    TextField(
        value = Ui.q, onValueChange = { Ui.q = it },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).focusRequester(focus),
        placeholder = { Text("חיפוש שם, מספר, תגית או הערה") },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = { if (Ui.q.isNotEmpty()) IconButton(onClick = { Ui.q = "" }) { Icon(Icons.Filled.Close, "נקה") } },
        singleLine = true, shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(focusedContainerColor = pal.card, unfocusedContainerColor = pal.card,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent)
    )
    if (Ui.q.isNotBlank()) { SearchResults(Ui.q, onContact, onNumber); return }
    val tags = Store.tags
    LazyRow(Modifier.fillMaxWidth().padding(top = 10.dp), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item { TagChip("הכל", Ui.tagFilter == null) { Ui.tagFilter = null } }
        items(tags) { t -> TagChip(t, Ui.tagFilter == t) { Ui.tagFilter = if (Ui.tagFilter == t) null else t } }
    }
    val tf = Ui.tagFilter
    val list = withName.filter { tf == null || tf in Store.tagsOf(it.lookup) }
    if (!Repo.loaded) return
    if (list.isEmpty()) { EmptyText(if (tf != null) "אין אנשי קשר עם התגית \"$tf\"" else "אין אנשי קשר"); return }
    val sections = list.groupBy { section(it.name).first }
    val letters = sections.keys.toList()
    val headerIndex = HashMap<String, Int>()
    var idx = 0
    sections.forEach { (l, cs) -> headerIndex[l] = idx; idx += 1 + cs.size }
    val state = Ui.allList
    val listKey = tf ?: ""
    LaunchedEffect(listKey) { if (Ui.listKey != listKey) { Ui.listKey = listKey; state.scrollToItem(0) } }
    val scope = rememberCoroutineScope()
    var barH by remember { mutableIntStateOf(1) }
    var bubble by remember { mutableStateOf<String?>(null) }
    fun jump(y: Float) {
        if (letters.isEmpty()) return
        val i = (y / barH * letters.size).toInt().coerceIn(0, letters.size - 1)
        bubble = letters[i]
        scope.launch { state.scrollToItem(headerIndex[letters[i]] ?: 0) }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(end = 14.dp), state = state, contentPadding = PaddingValues(bottom = LocalBottomSpace.current)) {
            sections.forEach { (l, cs) ->
                stickyHeader(key = "h$l") {
                    Text(l, Modifier.fillMaxWidth().background(pal.bg).padding(start = 26.dp, top = 12.dp, bottom = 6.dp),
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                itemsIndexed(cs, key = { _, c -> "c" + c.id }) { i, c ->
                    Column(Modifier.groupItem(i == 0, i == cs.size - 1)) {
                        ContactRow(c) { onContact(c.lookup) }
                        if (i != cs.size - 1) RowDivider()
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.CenterEnd).padding(bottom = LocalBottomSpace.current / 2)
            .onSizeChanged { barH = maxOf(1, it.height) }
            .pointerInput(letters) { detectTapGestures { o -> jump(o.y); bubble = null } }
            .pointerInput(letters) { detectVerticalDragGestures(onDragStart = { jump(it.y) }, onDragEnd = { bubble = null }, onDragCancel = { bubble = null }) { ch, _ -> jump(ch.position.y) } },
            horizontalAlignment = Alignment.CenterHorizontally) {
            letters.forEach { Text(it, fontSize = 11.sp, color = pal.sub, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)) }
        }
        bubble?.let {
            Box(Modifier.align(Alignment.Center).size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                Text(it, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun ContactRow(c: Contact, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    val tags = Store.tagsOf(c.lookup)
    val ev = Repo.eventFor(c)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 14.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Avatar(c.name.ifBlank { "" }, c.photo, c.lookup, 46.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (c.noName) fmtNum(c.phones.firstOrNull()?.number ?: c.name) else c.name, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (c.starred) { Spacer(Modifier.width(4.dp)); Icon(Icons.Filled.Star, null, tint = Color(0xFFF2B01E), modifier = Modifier.size(14.dp)) }
                if (Store.note(c.lookup).isNotBlank()) { Spacer(Modifier.width(4.dp)); Icon(Icons.Filled.Edit, null, tint = pal.sub, modifier = Modifier.size(12.dp)) }
            }
            if (ev != null || tags.isNotEmpty()) Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (ev != null) MeetingBadge(ev, small = true)
                tags.take(3).forEach { TagChip(it, false, small = true) }
            }
        }
        c.phones.firstOrNull()?.let { p -> IconButton(onClick = { Act.call(ctx, p.number) }) { Icon(Icons.Filled.Call, "התקשר", tint = InGreen) } }
    }
}

@Composable
fun MeetingBadge(ev: CalEvent, small: Boolean = false) {
    val t = if (ev.allDay) "היום" else hm(ev.begin)
    Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x26F4A62A)).padding(horizontal = if (small) 7.dp else 12.dp, vertical = if (small) 2.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.DateRange, null, tint = Color(0xFFB87306), modifier = Modifier.size(if (small) 11.dp else 16.dp))
        Spacer(Modifier.width(4.dp))
        Text(if (small) t else "$t · ${ev.title}", fontSize = if (small) 11.sp else 14.sp, color = Color(0xFF8A5605), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SearchResults(q0: String, onContact: (String) -> Unit, onNumber: (String) -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    val q = q0.trim()
    val digits = q.filter { it.isDigit() }
    val numeric = digits.length >= 2 && digits.length >= q.count { !it.isWhitespace() && it != '-' && it != '+' } - 1
    val contacts = Repo.contacts.filter { c ->
        c.name.contains(q, true) || c.nickname.contains(q, true) || c.emails.any { it.address.contains(q, true) } ||
            (numeric && c.phones.any { p -> phoneMatches(p.number, p.norm, digits) }) ||
            Store.note(c.lookup).contains(q, true) || Store.tagsOf(c.lookup).any { it.contains(q, true) }
    }.sortedBy { if (it.name.startsWith(q, true)) 0 else 1 }
    val known = contacts.flatMap { it.norms }.toSet()
    val unknown = if (!numeric) emptyList() else Repo.calls.filter { it.norm.isNotEmpty() && it.norm !in known && Repo.contactFor(it.norm) == null && phoneMatches(it.number, it.norm, digits) }
        .distinctBy { it.norm }.take(10)
    LaunchedEffect(q) { if (Ui.searchKey != q) { Ui.searchKey = q; Ui.searchList.scrollToItem(0) } }
    LazyColumn(Modifier.fillMaxSize(), state = Ui.searchList, contentPadding = PaddingValues(top = 10.dp, bottom = LocalBottomSpace.current)) {
        if (numeric) item {
            CardBox(Modifier.padding(bottom = 10.dp)) {
                Row(Modifier.fillMaxWidth().clickable { Act.call(ctx, q) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).clip(CircleShape).background(InGreen.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Call, null, tint = InGreen) }
                    Spacer(Modifier.width(12.dp))
                    Text("התקשר ל-${fmtNum(q)}", fontSize = 16.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { Act.add(ctx, q) }) { Text("שמור") }
                }
            }
        }
        itemsIndexed(contacts, key = { _, c -> "s" + c.id }) { i, c ->
            Column(Modifier.groupItem(i == 0, i == contacts.size - 1 && unknown.isEmpty())) {
                ContactRow(c) { onContact(c.lookup) }
                if (i != contacts.size - 1 || unknown.isNotEmpty()) RowDivider()
            }
        }
        itemsIndexed(unknown, key = { _, c -> "u" + c.norm }) { i, c ->
            Column(Modifier.groupItem(contacts.isEmpty() && i == 0, i == unknown.size - 1)) {
                Row(Modifier.fillMaxWidth().clickable { onNumber(c.number) }.padding(start = 14.dp, end = 4.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar("", null, c.norm, 46.dp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(fmtNum(c.number), fontSize = 16.sp)
                        Text("מיומן השיחות · ${fmtTime(c.date)}", fontSize = 13.sp, color = pal.sub)
                    }
                    IconButton(onClick = { Act.call(ctx, c.number) }) { Icon(Icons.Filled.Call, "התקשר", tint = InGreen) }
                }
                if (i != unknown.size - 1) RowDivider()
            }
        }
        if (contacts.isEmpty() && unknown.isEmpty() && !numeric) item { EmptyText("לא נמצא כלום עבור \"$q\"") }
    }
}
