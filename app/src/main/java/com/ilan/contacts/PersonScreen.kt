package com.ilan.contacts

import android.app.role.RoleManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** back arrow + title, on the grey background */
@Composable
fun SubHeader(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה") }
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** Contact page; with contact == null it shows an unknown number (from the call log / search) */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonScreen(contact: Contact?, number: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    val c = contact
    val main = c?.phones?.firstOrNull()?.number ?: number
    val name = c?.name?.takeIf { !c.noName } ?: fmtNum(main)
    val history = if (c != null) Repo.callsOf(c) else norm(number).let { n -> Repo.calls.filter { it.norm == n && n.isNotEmpty() } }
    var noteFor by remember { mutableStateOf<Call?>(null) }
    var openRec by remember { mutableStateOf<Long?>(null) }
    var editNick by remember { mutableStateOf(false) }
    var newTag by remember { mutableStateOf(false) }
    var pickTags by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var tplMenu by remember { mutableStateOf(false) }
    val meetings by produceState(emptyList<CalEvent>(), c?.lookup) {
        value = if (c == null) emptyList() else withContext(Dispatchers.IO) {
            val uq = Repo.firstIsUnique(c); CalRepo.upcoming(ctx, 14).filter { mentions(c, it.title, uq) }.take(5)
        }
    }
    val tasks by produceState(emptyList<Bridge.RTask>(), c?.lookup, Store.version) {
        value = if (c == null) emptyList() else withContext(Dispatchers.IO) {
            val uq = Repo.firstIsUnique(c); Bridge.tasks(ctx).filter { mentions(c, it.title, uq) }.take(6)
        }
    }
    val norms = c?.norms?.toList() ?: listOf(norm(number)).filter { it.isNotEmpty() }
    val spam = norms.any { Store.isSpam(it) }
    val numbers = c?.phones?.map { it.number } ?: listOf(number)
    val sms by produceState<SmsRepo.Msg?>(null, numbers) { value = withContext(Dispatchers.IO) { SmsRepo.last(ctx, numbers) } }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    Column(Modifier.fillMaxSize().background(pal.bg)) {
        SubHeader("", onBack) {
            if (c != null) {
                IconButton(onClick = { Act.setStar(ctx, c, !c.starred) }) {
                    if (c.starred) Icon(Icons.Filled.Star, "הסר ממועדפים", tint = Color(0xFFF2B01E))
                    else Icon(Icons.Outlined.Star, "הוסף למועדפים")
                }
                IconButton(onClick = { Act.edit(ctx, c) }) { Icon(Icons.Filled.Edit, "עריכה") }
            }
            if (norms.isNotEmpty() || c != null) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "עוד") }
                DropdownMenu(menu, { menu = false }) {
                    if (norms.isNotEmpty()) DropdownMenuItem(text = { Text(if (spam) "הסר סימון ספאם" else "סמן כספאם וחסום") }, onClick = {
                        menu = false
                        Store.setSpam(norms, !spam)
                        toast(ctx, if (spam) "הסימון הוסר" else "סומן כספאם")
                    })
                    if (c != null) DropdownMenuItem(text = { Text("מחק איש קשר", color = MissedRed) }, onClick = { menu = false; askDelete = true })
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            // header
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(c?.name ?: "", c?.photo, c?.lookup ?: norm(number), 108.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(name, fontSize = 27.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 20.dp))
                    if (c != null && !c.noName && main.isNotBlank()) Text(fmtNum(main), fontSize = 15.sp, color = pal.sub, modifier = Modifier.padding(top = 2.dp))
                    if (c != null) Text(if (c.nickname.isNotBlank()) "כינוי לעוזר: ${c.nickname}" else "+ כינוי לעוזר (למשל \"אמא\")",
                        fontSize = 14.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { editNick = true }.padding(6.dp))
                    if (c != null) Repo.eventFor(c)?.let { MeetingBadge(it) }
                    if (c != null && c.birthday.isNotBlank()) bdayNext(c.birthday)?.let { (days, age) ->
                        Text("🎂 " + listOf(bdayText(c.birthday), age?.let { a -> if (days == 0) "חוגג/ת היום $a" else "יחגוג/תחגוג $a" } ?: "",
                            when (days) { 0 -> "היום!"; 1 -> "מחר"; in 2..30 -> "בעוד $days ימים"; else -> "" }).filter { it.isNotBlank() }.joinToString(" · "),
                            fontSize = 14.sp, color = if (days == 0) MissedRed else pal.sub, modifier = Modifier.padding(top = 4.dp))
                    }
                    if (spam) Column(Modifier.padding(top = 10.dp, start = 24.dp, end = 24.dp).fillMaxWidth()
                        .background(MissedRed.copy(alpha = 0.10f), RoundedCornerShape(16.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("⚠️ המספר סומן כספאם", color = MissedRed, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        if (!screeningActive(ctx) && Build.VERSION.SDK_INT >= 29) TextButton(onClick = {
                            runCatching { roleLauncher.launch(ctx.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)) }
                        }) { Text("הפעל חסימת שיחות") }
                        else if (Store.settings.blockSpam) Text("שיחות מהמספר הזה נדחות אוטומטית", fontSize = 13.sp, color = pal.sub)
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }
            item {
                CardBox {
                    val mail = c?.emails?.firstOrNull()?.address
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)) {
                        val w = Modifier.weight(1f)
                        RoundAction({ Icon(Icons.Filled.Call, null, tint = InGreen) }, "התקשר", InGreen, w) { Act.call(ctx, main) }
                        Box(w) {
                            RoundAction({ Icon(painterResource(R.drawable.ic_chat), null, tint = OutBlue) }, "הודעה", OutBlue, Modifier.fillMaxWidth()) { tplMenu = true }
                            DropdownMenu(tplMenu, { tplMenu = false }) {
                                Store.templates().forEach { t -> DropdownMenuItem(text = { Text(t) }, onClick = { tplMenu = false; Act.sms(ctx, main, t) }) }
                                DropdownMenuItem(text = { Text("✏️ הודעה חדשה", color = pal.sub) }, onClick = { tplMenu = false; Act.sms(ctx, main) })
                            }
                        }
                        RoundAction({ Icon(painterResource(R.drawable.ic_wa), null, tint = Color(0xFF25D366)) }, "וואטסאפ", Color(0xFF25D366), w) { Act.whatsapp(ctx, main) }
                        RoundAction({ Icon(Icons.Filled.Email, null, tint = MailRed.copy(alpha = if (mail != null) 1f else 0.4f)) }, "מייל", MailRed, w) {
                            if (mail != null) Act.email(ctx, mail)
                            else toast(ctx, if (c != null) "אין מייל לאיש הקשר — אפשר להוסיף בעריכה ✎" else "אין מייל למספר הזה")
                        }
                        RoundAction({ Icon(painterResource(R.drawable.ic_alarm), null, tint = Amber) }, "תזכורת", Amber, w) { Act.remind(ctx, c?.name ?: "", main) }
                    }
                    if (c == null) TextButton(onClick = { Act.add(ctx, number) }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp)) {
                        Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("הוסף לאנשי הקשר")
                    }
                }
            }
            // the sections below follow the order chosen in Settings
            val blocks = mapOf<String, LazyListScope.() -> Unit>(
                "phones" to {
            // numbers
            if (c != null && c.phones.isNotEmpty()) {
                item { DayHeader("מספרי טלפון") }
                itemsIndexed(c.phones, key = { _, p -> "p" + p.number }) { i, p ->
                    Column(Modifier.groupItem(i == 0, i == c.phones.size - 1)) {
                        Row(Modifier.fillMaxWidth().clickable { Act.call(ctx, p.number) }.padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(fmtNum(p.number), fontSize = 18.sp)
                                if (p.label.isNotBlank()) Text(p.label, fontSize = 13.sp, color = pal.sub)
                            }
                            IconButton(onClick = { Act.sms(ctx, p.number) }) { Icon(painterResource(R.drawable.ic_chat), "הודעה", tint = OutBlue) }
                            IconButton(onClick = { Act.call(ctx, p.number) }) { Icon(Icons.Filled.Call, "התקשר", tint = InGreen) }
                        }
                        if (i != c.phones.size - 1) RowDivider(18.dp)
                    }
                }
            }
                },
                "emails" to {
            if (c != null && c.emails.isNotEmpty()) {
                item { DayHeader("מייל") }
                itemsIndexed(c.emails, key = { _, e -> "e" + e.address }) { i, e ->
                    Column(Modifier.groupItem(i == 0, i == c.emails.size - 1)) {
                        Row(Modifier.fillMaxWidth().clickable { Act.email(ctx, e.address) }.padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("\u2066${e.address}\u2069", fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (e.label.isNotBlank()) Text(e.label, fontSize = 13.sp, color = pal.sub)
                            }
                            IconButton(onClick = { Act.email(ctx, e.address) }) { Icon(Icons.Filled.Email, "שלח מייל", tint = MailRed) }
                        }
                        if (i != c.emails.size - 1) RowDivider(18.dp)
                    }
                }
            }
                },
                "meetings" to {
                    if (c != null && meetings.isNotEmpty()) {
                        item { DayHeader("פגישות קרובות") }
                        itemsIndexed(meetings, key = { _, e -> "m${e.begin}${e.title}" }) { i, e ->
                            Column(Modifier.groupItem(i == 0, i == meetings.size - 1)) {
                                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(e.title, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(dayLabel(e.begin) + if (e.allDay) "" else " · ${hm(e.begin)}", fontSize = 13.sp, color = Color(0xFFB87306))
                                    }
                                    if (main.isNotBlank()) TextButton(onClick = { Act.sms(ctx, main, meetingReminderText(c.name, e)) }) { Text("שלח תזכורת") }
                                }
                                if (i != meetings.size - 1) RowDivider(18.dp)
                            }
                        }
                    }
                },
                "tasks" to {
                    if (c != null) {
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { DayHeader("משימות ב\"סדר יום\"") }
                                TextButton(onClick = { Act.remind(ctx, c.name, main) }, modifier = Modifier.padding(end = 8.dp, top = 8.dp)) { Text("+ משימה") }
                            }
                        }
                        if (tasks.isEmpty()) item {
                            Text("אין משימות פתוחות שמזכירות את ${c.name}", fontSize = 13.sp, color = pal.sub, modifier = Modifier.padding(start = 26.dp, bottom = 4.dp))
                        }
                        itemsIndexed(tasks, key = { _, t -> "t${t.id}" }) { i, t ->
                            Column(Modifier.groupItem(i == 0, i == tasks.size - 1)) {
                                Row(Modifier.fillMaxWidth().clickable { Bridge.openTask(ctx, t.id) }.padding(start = 18.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Icon(painterResource(R.drawable.ic_alarm), null, tint = Amber, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(t.title.substringBefore('\n'), fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (t.at > 0) Text(fmtTime(t.at).let { if (t.at > System.currentTimeMillis()) dayLabel(t.at) + " · " + hm(t.at) else it },
                                            fontSize = 12.sp, color = if (t.at < System.currentTimeMillis()) MissedRed else pal.sub)
                                    }
                                }
                                if (i != tasks.size - 1) RowDivider(46.dp)
                            }
                        }
                    }
                },
                "sms" to {
            // last SMS (from "ההודעות שלי" / any SMS app)
            sms?.let { m ->
                item {
                    DayHeader("הודעה אחרונה")
                    CardBox(Modifier.clickable { Act.sms(ctx, main) }) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Top) {
                            Icon(painterResource(R.drawable.ic_chat), null, tint = OutBlue, modifier = Modifier.size(20.dp).padding(top = 2.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text((if (m.sent) "את/ה: " else "") + m.body, fontSize = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 21.sp)
                                Text(fmtTime(m.date), fontSize = 12.sp, color = pal.sub, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }
                },
                "tags" to {
            if (c != null) {
                item {
                    DayHeader("תגיות")
                    val mine = Store.tagsOf(c.lookup)
                    CardBox {
                        FlowRow(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            // only the chosen tags; "+" opens the full list
                            (Store.tags.filter { it in mine } + mine.filter { it !in Store.tags }).forEach { t ->
                                TagChipOnCard(t, true) { pickTags = true }
                            }
                            TagChipOnCard(if (mine.isEmpty()) "+ הוסף תגית" else "+", false) { pickTags = true }
                        }
                    }
                }
            }
                },
                "note" to {
            if (c != null) {
                item {
                    DayHeader("מי זה / הערה אישית")
                    var text by remember(c.lookup) { mutableStateOf(Store.note(c.lookup)) }
                    CardBox {
                        BasicTextField(text, { text = it; Store.setNote(c.lookup, it) },
                            Modifier.fillMaxWidth().heightIn(min = 70.dp).padding(16.dp),
                            textStyle = TextStyle(fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface, lineHeight = 22.sp),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            decorationBox = { inner ->
                                if (text.isEmpty()) Text("מאיפה אני מכיר, על מה עובדים יחד, פרטים שכדאי לזכור...", color = pal.sub, fontSize = 15.sp)
                                inner()
                            })
                    }
                }
            }
                },
                "history" to {
            // call history, grouped by day like the phone app
            if (history.isEmpty()) item { DayHeader("אין שיחות ביומן") }
            else {
                item { DayHeader("היסטוריית שיחות · ${history.size}") }
                val byDay = history.take(150).groupBy { dayLabel(it.date) }
                byDay.forEach { (day, calls) ->
                    item(key = "hd$day") {
                        Text(day, fontSize = 13.sp, color = pal.sub, modifier = Modifier.fillMaxWidth().padding(start = 26.dp, top = 10.dp, bottom = 6.dp))
                    }
                    itemsIndexed(calls, key = { _, k -> "h" + k.id }) { i, call ->
                        HistoryRow(call, i == 0, i == calls.size - 1, openRec == call.id,
                            onRec = { openRec = if (openRec == call.id) null else call.id }, onNote = { noteFor = call })
                    }
                }
            }
                }
            )
            Store.sectionOrder().forEach { blocks[it]?.invoke(this) }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
    }

    noteFor?.let { CallNoteDialog(it) { noteFor = null } }
    if (editNick && c != null) {
        var v by remember { mutableStateOf(c.nickname) }
        AlertDialog(onDismissRequest = { editNick = false },
            title = { Text("כינוי לעוזר החכם") },
            text = {
                Column {
                    Text("נשמר באיש הקשר בטלפון, כך ש-Gemini יבין למשל \"התקשר ל${v.ifBlank { "אמא" }}\".", fontSize = 14.sp, color = pal.sub)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(v, { v = it }, singleLine = true, placeholder = { Text("אמא, אבא, הבוס...") }, shape = RoundedCornerShape(14.dp))
                }
            },
            confirmButton = { TextButton(onClick = {
                if (Act.setNickname(ctx, c, v)) toast(ctx, "נשמר") else toast(ctx, "לא הצלחתי לשמור")
                editNick = false }) { Text("שמור") } },
            dismissButton = { TextButton(onClick = { editNick = false }) { Text("ביטול") } })
    }
    if (askDelete && c != null) {
        AlertDialog(onDismissRequest = { askDelete = false },
            title = { Text("למחוק את ${c.name.ifBlank { "איש הקשר" }}?") },
            text = {
                Text("איש הקשר יימחק מהטלפון ומחשבון גוגל" +
                    (if (c.phones.isNotEmpty()) " (${c.phones.joinToString(", ") { fmtNum(it.number) }})" else "") +
                    ". גוגל בדרך כלל שומרת אנשי קשר שנמחקו באשפה של Google Contacts למשך 30 יום. היסטוריית השיחות לא נמחקת.", fontSize = 15.sp)
            },
            confirmButton = { TextButton(onClick = {
                askDelete = false
                if (Act.delete(ctx, c)) { toast(ctx, "איש הקשר נמחק"); onBack() } else toast(ctx, "המחיקה נכשלה")
            }) { Text("מחק", color = MissedRed, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text("ביטול") } })
    }
    if (pickTags && c != null) {
        val mine = Store.tagsOf(c.lookup)
        AlertDialog(onDismissRequest = { pickTags = false }, title = { Text("תגיות של ${c.name}") },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (Store.tags + mine.filter { it !in Store.tags }).forEach { t -> TagChipOnCard(t, t in mine) { Store.toggleTag(c.lookup, t) } }
                    TagChipOnCard("+ חדשה", false) { pickTags = false; newTag = true }
                }
            },
            confirmButton = { TextButton(onClick = { pickTags = false }) { Text("סיום") } })
    }
    if (newTag && c != null) {
        var v by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { newTag = false }, title = { Text("תגית חדשה") },
            text = { OutlinedTextField(v, { v = it }, singleLine = true, shape = RoundedCornerShape(14.dp)) },
            confirmButton = { TextButton(onClick = { if (v.isNotBlank()) Store.addTagTo(c.lookup, v.trim()); newTag = false }) { Text("הוסף") } },
            dismissButton = { TextButton(onClick = { newTag = false }) { Text("ביטול") } })
    }
}

/** chips on a white card get a grey background instead of white */
@Composable
fun TagChipOnCard(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else LocalPal.current.bg
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
    Text(text, color = fg, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        modifier = Modifier.background(bg, RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 15.dp, vertical = 8.dp))
}

/** one call in the history: time, type in colour, number label, duration, mic for recorded calls */
@Composable
fun HistoryRow(call: Call, first: Boolean, last: Boolean, recOpen: Boolean, onRec: () -> Unit, onNote: () -> Unit) {
    val pal = LocalPal.current
    val rec = Repo.recOf[call.id]
    val note = Store.callNote(call)
    Column(Modifier.groupItem(first, last)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onNote).padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(hm(call.date), fontSize = 20.sp, fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    CallTypeIcon(call, 16.dp); Spacer(Modifier.width(6.dp))
                    Text(listOf(callTypeText(call), Repo.labelFor(call), fmtDur(call.duration)).filter { it.isNotBlank() }.joinToString(" · "),
                        fontSize = 14.sp, color = typeColor(call), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (note.isNotBlank()) Text("📝 $note", fontSize = 13.sp, color = pal.sub, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp))
            }
            if (rec != null) MicButton(recOpen, onRec)
            else if (note.isBlank()) Text("+ סיכום", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 6.dp))
        }
        if (rec != null && recOpen) RecPlayer(rec, call, onRec)
        if (!last) RowDivider(18.dp)
    }
}

/** all call recordings found on the phone */
@Composable
fun RecordingsScreen(onContact: (String) -> Unit, onBack: () -> Unit) {
    val pal = LocalPal.current
    var open by remember { mutableStateOf<String?>(null) }
    val callOfRec = remember(Repo.recOf) { Repo.recOf.entries.associate { (id, r) -> r.uri to id } }
    val callsById = remember(Repo.calls) { Repo.calls.associateBy { it.id } }
    Column(Modifier.fillMaxSize().background(pal.bg)) {
        SubHeader("הקלטות שיחה", onBack)
        if (Repo.recs.isEmpty()) { EmptyText("לא נמצאו הקלטות שיחה.\nאם אתה מקליט שיחות, ודא שאישרת לאפליקציה גישה לקבצי שמע."); return@Column }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            Repo.recs.groupBy { dayLabel(it.start) }.forEach { (day, rs) ->
                item(key = "rd$day") { DayHeader(day) }
                itemsIndexed(rs, key = { _, r -> r.uri.toString() }) { i, r ->
                    val call = callOfRec[r.uri]?.let { callsById[it] }
                    val contact = call?.let { Repo.contactFor(it.norm) }
                    val title = contact?.name ?: call?.let { Repo.nameFor(it) } ?: r.title.ifBlank { r.fileName }
                    Column(Modifier.groupItem(i == 0, i == rs.size - 1)) {
                        Row(Modifier.fillMaxWidth().clickable { if (contact != null) onContact(contact.lookup) }.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Avatar(contact?.name ?: title, contact?.photo, contact?.lookup ?: title, 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (call != null) { CallTypeIcon(call, 14.dp); Spacer(Modifier.width(4.dp)) }
                                    Text("${hm(r.start)} · ${mmss(r.durMs)}", fontSize = 13.sp, color = pal.sub)
                                }
                            }
                            MicButton(open == r.uri.toString()) { open = if (open == r.uri.toString()) null else r.uri.toString() }
                        }
                        if (open == r.uri.toString()) RecPlayer(r, call) { open = null }
                        if (i != rs.size - 1) RowDivider()
                    }
                }
            }
        }
    }
}
