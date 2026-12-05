package com.ilan.contacts

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Contact page; with contact == null it shows an unknown number (from the call log / search) */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun PersonScreen(contact: Contact?, number: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val c = contact
    val main = c?.phones?.firstOrNull()?.number ?: number
    val name = c?.name ?: number
    val history = if (c != null) Repo.callsOf(c) else norm(number).let { n -> Repo.calls.filter { it.norm == n && n.isNotEmpty() } }
    var noteFor by remember { mutableStateOf<Call?>(null) }
    var editNick by remember { mutableStateOf(false) }
    var newTag by remember { mutableStateOf(false) }

    Scaffold(topBar = {
        TopAppBar(
            title = {},
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה") } },
            actions = {
                if (c != null) {
                    IconButton(onClick = { Act.setStar(ctx, c, !c.starred) }) {
                        if (c.starred) Icon(Icons.Filled.Star, "הסר ממועדפים", tint = Color(0xFFF2B01E))
                        else Icon(Icons.Outlined.Star, "הוסף למועדפים")
                    }
                    IconButton(onClick = { Act.edit(ctx, c) }) { Icon(Icons.Filled.Edit, "עריכה") }
                }
            })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 30.dp)) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(c?.name ?: "", c?.photo, c?.lookup ?: norm(number), 112.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(name, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 20.dp))
                    if (c != null) {
                        Text(if (c.nickname.isNotBlank()) "כינוי לעוזר: ${c.nickname}" else "+ כינוי לעוזר (למשל \"אמא\")",
                            fontSize = 14.sp, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { editNick = true }.padding(6.dp))
                        Repo.eventFor(c)?.let { MeetingBadge(it) }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.Center) {
                        RoundAction({ Icon(Icons.Filled.Call, null, tint = InGreen) }, "התקשר", InGreen) { Act.call(ctx, main) }
                        RoundAction({ Icon(painterResource(R.drawable.ic_chat), null, tint = OutBlue) }, "הודעה", OutBlue) { Act.sms(ctx, main) }
                        RoundAction({ Icon(painterResource(R.drawable.ic_wa), null, tint = Color(0xFF25D366)) }, "וואטסאפ", Color(0xFF25D366)) { Act.whatsapp(ctx, main) }
                        RoundAction({ Icon(painterResource(R.drawable.ic_alarm), null, tint = Color(0xFFF2A31B)) }, "תזכורת", Color(0xFFF2A31B)) {
                            Act.remind(ctx, c?.name ?: "", main)
                        }
                    }
                    if (c == null) OutlinedButton(onClick = { Act.add(ctx, number) }, modifier = Modifier.padding(top = 10.dp)) {
                        Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("הוסף לאנשי הקשר")
                    }
                }
            }
            if (c != null && c.phones.size > 0) {
                item { SectionTitle("מספרים") }
                items(c.phones, key = { "p" + it.number }) { p ->
                    Row(Modifier.fillMaxWidth().clickable { Act.call(ctx, p.number) }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.number, fontSize = 17.sp)
                            if (p.label.isNotBlank()) Text(p.label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { Act.sms(ctx, p.number) }) { Icon(painterResource(R.drawable.ic_chat), "הודעה", tint = OutBlue) }
                        IconButton(onClick = { Act.call(ctx, p.number) }) { Icon(Icons.Filled.Call, "התקשר", tint = InGreen) }
                    }
                }
            }
            if (c != null) {
                item {
                    SectionTitle("תגיות")
                    val mine = Store.tagsOf(c.lookup)
                    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        (Store.tags + mine.filter { it !in Store.tags }).forEach { t -> TagChip(t, t in mine) { Store.toggleTag(c.lookup, t) } }
                        TagChip("+ חדשה", false) { newTag = true }
                    }
                }
                item {
                    SectionTitle("מי זה / הערה אישית")
                    var text by remember(c.lookup) { mutableStateOf(Store.note(c.lookup)) }
                    OutlinedTextField(text, { text = it; Store.setNote(c.lookup, it) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 90.dp),
                        placeholder = { Text("מאיפה אני מכיר, על מה עובדים יחד, פרטים שכדאי לזכור...") }, shape = RoundedCornerShape(14.dp))
                }
            }
            item { SectionTitle(if (history.isEmpty()) "אין שיחות ביומן" else "היסטוריית שיחות") }
            items(history.take(100), key = { "h" + it.id }) { call ->
                val note = Store.callNote(call)
                Row(Modifier.fillMaxWidth().clickable { noteFor = call }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CallTypeIcon(call, 18.dp); Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(listOf(fmtTime(call.date), fmtDur(call.duration)).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 15.sp)
                        if (note.isNotBlank()) Text("📝 $note", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    Text(if (note.isBlank()) "+ סיכום" else "", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider(Modifier.padding(start = 48.dp), color = MaterialTheme.colorScheme.surfaceVariant)
            }
        }
    }

    noteFor?.let { CallNoteDialog(it) { noteFor = null } }
    if (editNick && c != null) {
        var v by remember { mutableStateOf(c.nickname) }
        AlertDialog(onDismissRequest = { editNick = false },
            title = { Text("כינוי לעוזר החכם") },
            text = {
                Column {
                    Text("נשמר באיש הקשר בטלפון, כך ש-Gemini יבין למשל \"התקשר ל${v.ifBlank { "אמא" }}\".", fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(v, { v = it }, singleLine = true, placeholder = { Text("אמא, אבא, הבוס...") })
                }
            },
            confirmButton = { TextButton(onClick = {
                if (Act.setNickname(ctx, c, v)) toast(ctx, "נשמר") else toast(ctx, "לא הצלחתי לשמור")
                editNick = false }) { Text("שמור") } },
            dismissButton = { TextButton(onClick = { editNick = false }) { Text("ביטול") } })
    }
    if (newTag && c != null) {
        var v by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { newTag = false }, title = { Text("תגית חדשה") },
            text = { OutlinedTextField(v, { v = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { if (v.isNotBlank()) Store.addTagTo(c.lookup, v.trim()); newTag = false }) { Text("הוסף") } },
            dismissButton = { TextButton(onClick = { newTag = false }) { Text("ביטול") } })
    }
}

@Composable
fun SectionTitle(t: String) {
    Text(t, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp))
}
