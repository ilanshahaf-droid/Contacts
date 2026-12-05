package com.ilan.contacts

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onContact: (String) -> Unit, onNumber: (String) -> Unit, onVoice: () -> Unit,
    onClean: () -> Unit, onSettings: () -> Unit
) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Ui.focusSearch) { if (Ui.focusSearch > 0) runCatching { focus.requestFocus() } }
    val pending = Repo.pending()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("אנשי הקשר שלי", fontWeight = FontWeight.Bold, fontSize = 24.sp, color = MaterialTheme.colorScheme.primary) },
                actions = {
                    IconButton(onClick = onVoice) { Icon(painterResource(R.drawable.ic_mic), "פקודה קולית", tint = MaterialTheme.colorScheme.primary) }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "תפריט") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("איש קשר חדש") }, onClick = { menu = false; Act.add(ctx) })
                        DropdownMenuItem(text = { Text("ניקוי וכפילויות") }, onClick = { menu = false; onClean() })
                        DropdownMenuItem(text = { Text("הגדרות") }, onClick = { menu = false; onSettings() })
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                value = Ui.q, onValueChange = { Ui.q = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).focusRequester(focus),
                placeholder = { Text("חיפוש שם, מספר, תגית או הערה") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = { if (Ui.q.isNotEmpty()) IconButton(onClick = { Ui.q = "" }) { Icon(Icons.Filled.Close, "נקה") } },
                singleLine = true, shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedBorderColor = Color.Transparent)
            )
            if (Ui.q.isNotBlank()) {
                SearchResults(Ui.q, onContact, onNumber)
                return@Column
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("fav" to "מועדפים", "recent" to "אחרונות", "return" to "להחזיר", "all" to "אנשי קשר").forEach { (k, label) ->
                    val txt = if (k == "return" && pending.isNotEmpty()) "$label · ${pending.size}" else label
                    TagChip(txt, Ui.tab == k) { Ui.tab = k; Store.setLastTab(k) }
                }
            }
            when (Ui.tab) {
                "recent" -> RecentTab(onContact, onNumber)
                "return" -> ReturnTab(pending, onContact, onNumber)
                "all" -> ContactsTab(onContact)
                else -> FavoritesTab(onContact, onNumber)
            }
        }
    }
}

// ---------------------------------------------------------------- favourites

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FavoritesTab(onContact: (String) -> Unit, onNumber: (String) -> Unit) {
    val ctx = LocalContext.current
    val favs = Repo.contacts.filter { it.starred }
    // frequently called in the last 30 days (not already a favourite)
    val since = System.currentTimeMillis() - 30L * 24 * 3600_000
    val favNorms = favs.flatMap { it.norms }.toSet()
    val frequent = Repo.calls.filter { it.date >= since && it.norm.isNotEmpty() && it.norm !in favNorms }
        .groupingBy { it.norm }.eachCount().entries.sortedByDescending { it.value }.take(6).map { it.key }
    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(10.dp)) {
        if (favs.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("עוד אין מועדפים — פתח איש קשר ולחץ על הכוכב ⭐", Modifier.padding(20.dp), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(favs, key = { "f" + it.id }) { c ->
            FavTile(c.name, c.photo, c.lookup, Repo.eventFor(c) != null,
                onClick = { onContact(c.lookup) },
                onCall = { c.phones.firstOrNull()?.let { Act.call(ctx, it.number) } })
        }
        if (frequent.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("בשימוש תדיר", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, top = 18.dp, bottom = 6.dp))
            }
            items(frequent, key = { "q$it" }) { n ->
                val c = Repo.contactFor(n)
                val call = Repo.calls.first { it.norm == n }
                FavTile(c?.name ?: Repo.nameFor(call), c?.photo, c?.lookup ?: n, false,
                    onClick = { if (c != null) onContact(c.lookup) else onNumber(call.number) },
                    onCall = { Act.call(ctx, call.number) })
            }
        }
    }
}

@Composable
fun FavTile(name: String, photo: String?, key: String, meetingToday: Boolean, onClick: () -> Unit, onCall: () -> Unit) {
    Column(Modifier.padding(6.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Avatar(name, photo, key, 74.dp)
            Box(Modifier.align(Alignment.BottomEnd).size(28.dp).clip(CircleShape).background(InGreen).clickable(onClick = onCall),
                contentAlignment = Alignment.Center) { Icon(Icons.Filled.Call, "התקשר", tint = Color.White, modifier = Modifier.size(16.dp)) }
            if (meetingToday) Box(Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(Color(0xFFF2A31B)),
                contentAlignment = Alignment.Center) { Icon(Icons.Filled.DateRange, "פגישה היום", tint = Color.White, modifier = Modifier.size(13.dp)) }
        }
        Spacer(Modifier.height(6.dp))
        Text(name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

// ---------------------------------------------------------------- recent calls

private data class CallGroup(val calls: List<Call>) { val first get() = calls.first() }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentTab(onContact: (String) -> Unit, onNumber: (String) -> Unit) {
    val ctx = LocalContext.current
    var noteFor by remember { mutableStateOf<Call?>(null) }
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("all" to "הכל", "missed" to "שלא נענו", "today" to "היום").forEach { (k, l) ->
            TagChip(l, Ui.recentFilter == k, small = false) { Ui.recentFilter = k }
        }
    }
    val list = when (Ui.recentFilter) {
        "missed" -> Repo.calls.filter { it.missed }
        "today" -> Repo.calls.filter { isToday(it.date) }
        else -> Repo.calls
    }.take(600)
    // consecutive calls from the same number on the same day become one row
    val groups = ArrayList<CallGroup>()
    var cur = ArrayList<Call>()
    val day = SimpleDateFormat("yyyyMMdd", Locale.US)
    for (c in list) {
        val p = cur.lastOrNull()
        if (p != null && p.norm == c.norm && p.norm.isNotEmpty() && day.format(Date(p.date)) == day.format(Date(c.date)) && p.missed == c.missed) cur += c
        else { if (cur.isNotEmpty()) groups += CallGroup(cur); cur = arrayListOf(c) }
    }
    if (cur.isNotEmpty()) groups += CallGroup(cur)

    if (!Repo.loaded) return
    if (groups.isEmpty()) { EmptyText("אין שיחות להצגה"); return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(groups, key = { "g" + it.first.id }) { g ->
            val c = g.first
            val contact = Repo.contactFor(c.norm)
            val note = g.calls.firstNotNullOfOrNull { Store.callNote(it).takeIf { n -> n.isNotBlank() } }
            Row(Modifier.fillMaxWidth()
                .combinedClickable(onClick = { if (contact != null) onContact(contact.lookup) else if (c.number.isNotBlank()) onNumber(c.number) },
                    onLongClick = { noteFor = c })
                .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(contact?.name ?: "", contact?.photo, contact?.lookup ?: c.norm, 48.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(Repo.nameFor(c) + (if (g.calls.size > 1) " (${g.calls.size})" else ""), fontSize = 17.sp,
                        color = if (c.missed) MissedRed else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (c.missed) FontWeight.SemiBold else FontWeight.Normal)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CallTypeIcon(c, 15.dp); Spacer(Modifier.width(4.dp))
                        Text(listOf(fmtTime(c.date), fmtDur(c.duration)).filter { it.isNotBlank() }.joinToString(" · "),
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (note != null) Text("📝 $note", fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (c.number.isNotBlank()) IconButton(onClick = { Act.call(ctx, c.number) }) {
                    Icon(Icons.Filled.Call, "התקשר", tint = InGreen)
                }
            }
        }
        item { Text("לחיצה ארוכה על שיחה — הוספת סיכום", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(16.dp), textAlign = TextAlign.Center) }
    }
    noteFor?.let { CallNoteDialog(it) { noteFor = null } }
}

// ---------------------------------------------------------------- calls to return

@Composable
fun ReturnTab(pending: List<Pending>, onContact: (String) -> Unit, onNumber: (String) -> Unit) {
    val ctx = LocalContext.current
    if (!Repo.loaded) return
    if (pending.isEmpty()) { EmptyText("אין שיחות שמחכות לך 🎉\nכל השיחות שלא נענו מ-${Store.settings.returnDays} הימים האחרונים כבר טופלו"); return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(pending, key = { it.norm }) { p ->
            val contact = Repo.contactFor(p.norm)
            val name = contact?.name ?: Repo.nameFor(p.last)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth().clickable { if (contact != null) onContact(contact.lookup) else onNumber(p.number) },
                        verticalAlignment = Alignment.CenterVertically) {
                        Avatar(contact?.name ?: "", contact?.photo, contact?.lookup ?: p.norm, 46.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text((if (p.count > 1) "${p.count} שיחות שלא נענו" else "שיחה שלא נענתה") + " · " + ago(p.last.date),
                                fontSize = 13.sp, color = MissedRed)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        SmallAction("התקשר", InGreen, { Icon(Icons.Filled.Call, null, tint = InGreen, modifier = Modifier.size(18.dp)) }) { Act.call(ctx, p.number) }
                        SmallAction("הודעה", OutBlue, { Icon(painterResource(R.drawable.ic_chat), null, tint = OutBlue, modifier = Modifier.size(18.dp)) }) { Act.sms(ctx, p.number) }
                        SmallAction("תזכורת", Color(0xFFF2A31B), { Icon(painterResource(R.drawable.ic_alarm), null, tint = Color(0xFFF2A31B), modifier = Modifier.size(18.dp)) }) {
                            Act.remind(ctx, contact?.name ?: "", p.number); Store.markHandled(p.norm)
                        }
                        SmallAction("טופל", Color.Gray, { Icon(Icons.Filled.Check, null, tint = Color.Gray, modifier = Modifier.size(18.dp)) }) { Store.markHandled(p.norm) }
                    }
                }
            }
        }
        item { Text("נעלם מהרשימה לבד כשחוזרים אליו או כשהוא עונה לשיחה", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(8.dp), textAlign = TextAlign.Center) }
    }
}

@Composable
fun SmallAction(label: String, color: Color, icon: @Composable () -> Unit, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        icon(); Spacer(Modifier.width(5.dp)); Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun EmptyText(t: String) {
    Box(Modifier.fillMaxSize().padding(30.dp), contentAlignment = Alignment.Center) {
        Text(t, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp, lineHeight = 24.sp)
    }
}

// ---------------------------------------------------------------- all contacts (A-Z)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContactsTab(onContact: (String) -> Unit) {
    val tags = Store.tags
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item { TagChip("הכל", Ui.tagFilter == null, small = true) { Ui.tagFilter = null } }
        items(tags) { t -> TagChip(t, Ui.tagFilter == t, small = true) { Ui.tagFilter = if (Ui.tagFilter == t) null else t } }
    }
    Spacer(Modifier.height(4.dp))
    val tf = Ui.tagFilter
    val list = Repo.contacts.filter { !it.noName && (tf == null || tf in Store.tagsOf(it.lookup)) }
    if (!Repo.loaded) return
    if (list.isEmpty()) { EmptyText(if (tf != null) "אין אנשי קשר עם התגית \"$tf\"" else "אין אנשי קשר"); return }
    val sections = list.groupBy { section(it.name).first }
    val letters = sections.keys.toList()
    val headerIndex = HashMap<String, Int>()
    var idx = 0
    sections.forEach { (l, cs) -> headerIndex[l] = idx; idx += 1 + cs.size }
    val state = rememberLazyListState()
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
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 24.dp)) {
            sections.forEach { (l, cs) ->
                stickyHeader(key = "h$l") {
                    Text(l, Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 20.dp, vertical = 4.dp),
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                items(cs, key = { "c" + it.id }) { c -> ContactRow(c) { onContact(c.lookup) } }
            }
        }
        Column(Modifier.align(Alignment.CenterEnd).padding(end = 2.dp)
            .onSizeChanged { barH = maxOf(1, it.height) }
            .pointerInput(letters) { detectTapGestures { o -> jump(o.y); bubble = null } }
            .pointerInput(letters) { detectVerticalDragGestures(onDragStart = { jump(it.y) }, onDragEnd = { bubble = null }, onDragCancel = { bubble = null }) { ch, _ -> jump(ch.position.y) } },
            horizontalAlignment = Alignment.CenterHorizontally) {
            letters.forEach { Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)) }
        }
        bubble?.let {
            Box(Modifier.align(Alignment.Center).size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                Text(it, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun ContactRow(c: Contact, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val tags = Store.tagsOf(c.lookup)
    val ev = Repo.eventFor(c)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 26.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Avatar(c.name, c.photo, c.lookup, 50.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.name, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (c.starred) { Spacer(Modifier.width(4.dp)); Icon(Icons.Filled.Star, null, tint = Color(0xFFF2B01E), modifier = Modifier.size(15.dp)) }
                if (Store.note(c.lookup).isNotBlank()) { Spacer(Modifier.width(4.dp)); Icon(Icons.Filled.Edit, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp)) }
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
    val t = if (ev.allDay) "היום" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ev.begin))
    Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x33F2A31B)).padding(horizontal = if (small) 7.dp else 12.dp, vertical = if (small) 2.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.DateRange, null, tint = Color(0xFFB87306), modifier = Modifier.size(if (small) 11.dp else 16.dp))
        Spacer(Modifier.width(4.dp))
        Text(if (small) t else "$t · ${ev.title}", fontSize = if (small) 11.sp else 14.sp, color = Color(0xFF8A5605), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------------------------------------------------------------- search

@Composable
fun SearchResults(q0: String, onContact: (String) -> Unit, onNumber: (String) -> Unit) {
    val ctx = LocalContext.current
    val q = q0.trim()
    val digits = q.filter { it.isDigit() }
    val numeric = digits.length >= 2 && digits.length >= q.count { !it.isWhitespace() && it != '-' && it != '+' } - 1
    val contacts = Repo.contacts.filter { c ->
        c.name.contains(q, true) || c.nickname.contains(q, true) ||
            (numeric && c.phones.any { p -> p.number.filter { it.isDigit() }.contains(digits) || p.norm.contains(digits.removePrefix("0")) }) ||
            Store.note(c.lookup).contains(q, true) || Store.tagsOf(c.lookup).any { it.contains(q, true) }
    }.sortedBy { if (it.name.startsWith(q, true)) 0 else 1 }
    val known = contacts.flatMap { it.norms }.toSet()
    val unknown = if (!numeric) emptyList() else Repo.calls.filter { it.norm.isNotEmpty() && it.norm !in known && Repo.contactFor(it.norm) == null && it.number.filter { d -> d.isDigit() }.contains(digits) }
        .distinctBy { it.norm }.take(10)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (numeric) item {
            Row(Modifier.fillMaxWidth().clickable { Act.call(ctx, q) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(50.dp).clip(CircleShape).background(InGreen.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Call, null, tint = InGreen) }
                Spacer(Modifier.width(14.dp))
                Text("התקשר ל-$q", fontSize = 17.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { Act.add(ctx, q) }) { Text("שמור") }
            }
            HorizontalDivider()
        }
        items(contacts, key = { "s" + it.id }) { c -> ContactRow(c) { onContact(c.lookup) } }
        items(unknown, key = { "u" + it.norm }) { c ->
            Row(Modifier.fillMaxWidth().clickable { onNumber(c.number) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar("", null, c.norm, 50.dp); Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.number, fontSize = 17.sp)
                    Text("מיומן השיחות · ${fmtTime(c.date)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { Act.call(ctx, c.number) }) { Icon(Icons.Filled.Call, "התקשר", tint = InGreen) }
            }
        }
        if (contacts.isEmpty() && unknown.isEmpty() && !numeric) item { EmptyText("לא נמצא כלום עבור \"$q\"") }
    }
}
