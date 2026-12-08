package com.ilan.contacts

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp)
            if (sub.isNotBlank()) Text(sub, fontSize = 13.sp, color = LocalPal.current.sub)
        }
        Switch(checked, onChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val s = Store.settings
    var rename by remember { mutableStateOf<String?>(null) }
    var addTag by remember { mutableStateOf(false) }
    var delTag by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    var editTpl by remember { mutableStateOf<String?>(null) }
    var tplText by remember { mutableStateOf("") }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { tick++ }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) tick++ }
        lifecycle.lifecycle.addObserver(obs); onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }
    val overlayOk = remember(tick) { android.provider.Settings.canDrawOverlays(ctx) }
    val screening = remember(tick) { screeningActive(ctx) }
    val notifOk = remember(tick) { Build.VERSION.SDK_INT < 33 || has(ctx, Manifest.permission.POST_NOTIFICATIONS) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(Store.toJson().toString(2).toByteArray()) }
            toast(ctx, "הגיבוי נשמר")
        }.onFailure { toast(ctx, "שמירת הגיבוי נכשלה") }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            toast(ctx, if (text != null && Store.importJson(text)) "הגיבוי שוחזר" else "הקובץ לא נראה כמו גיבוי של אנשי הקשר שלי")
        }
    }

    Column(Modifier.fillMaxSize().background(LocalPal.current.bg)) {
        SubHeader("הגדרות", onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            item {
                DayHeader("מראה")
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "לפי המערכת", 1 to "בהיר", 2 to "כהה").forEach { (k, l) -> TagChip(l, s.themeMode == k) { Store.setSettings(s.copy(themeMode = k)) } }
                }
                FlowRow(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(0xFF3D63FFL, 0xFF1DAA61L, 0xFF00A3A3L, 0xFF8E5CF7L, 0xFFE8614DL, 0xFFD6487EL, 0xFFF2A31BL, 0xFF37474FL).forEach { col ->
                        Box(Modifier.size(38.dp).clip(CircleShape).background(Color(col))
                            .then(if (s.accent == col) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                            .clickable { Store.setSettings(s.copy(accent = col)) })
                    }
                }
            }
            item {
                DayHeader("שיחות")
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("חיוג מיידי", fontSize = 16.sp)
                        Text(if (has(ctx, Manifest.permission.CALL_PHONE)) "לחיצה על התקשר מחייגת מיד" else "אין הרשאת חיוג — ייפתח מסך החיוג",
                            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(s.directCall, { Store.setSettings(s.copy(directCall = it)) })
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("צלילי מקשים בלוח המקשים", fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Switch(s.dialTones, { Store.setSettings(s.copy(dialTones = it)) })
                }
                WaCallsRow()
                Text("\"להחזיר שיחה\" מציג שיחות שלא נענו מ:", fontSize = 15.sp, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp))
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3, 7, 14, 30).forEach { d -> TagChip("$d ימים", s.returnDays == d) { Store.setSettings(s.copy(returnDays = d)) } }
                }
            }
            item { DayHeader("סדר השדות בדף איש קשר") }
            items(Store.sectionOrder(), key = { "sec$it" }) { k ->
                val order = Store.sectionOrder()
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${order.indexOf(k) + 1}.  ${Store.SECTION_NAMES[k]}", fontSize = 16.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { Store.moveSection(k, -1) }, enabled = order.first() != k) { Icon(Icons.Filled.KeyboardArrowUp, "למעלה") }
                    IconButton(onClick = { Store.moveSection(k, 1) }, enabled = order.last() != k) { Icon(Icons.Filled.KeyboardArrowDown, "למטה") }
                }
            }
            item {
                TextButton(onClick = { Store.setSettings(Store.settings.copy(sections = Settings().sections)) }, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text("חזרה לסדר ברירת המחדל")
                }
            }
            item {
                DayHeader("שיחה נכנסת")
                SwitchRow("כרטיס מידע בשיחה נכנסת", "תגיות, הערה, סיכום השיחה האחרונה ופגישה היום — רק כשיש מה להציג", s.callCard) {
                    Store.setSettings(s.copy(callCard = it))
                }
                QuickReplyRow()
                if (!overlayOk) TextButton(onClick = {
                    runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName))) }
                }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("אפשר הצגה מעל מסך השיחה (בלי זה תופיע התראה)") }
            }
            item {
                DayHeader("גרסת ווב")
                var st by remember { mutableStateOf(CloudSync.status(ctx)) }
                Text("מסתנכרן דרך החיבור של \"סדר יום\". " + st, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp))
                Row(Modifier.padding(horizontal = 12.dp)) {
                    TextButton(onClick = { st = "מסנכרן…"; CloudSync.now(ctx) { st = CloudSync.status(ctx) } }) { Text("סנכרן עכשיו") }
                    TextButton(onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://ilanshahaf-droid.github.io/Contacts-web/"))) }
                    }) { Text("פתח את גרסת הווב") }
                }
            }
            item {
                DayHeader("ברכב")
                SwitchRow("הקראת שם המתקשר ברכב", "כשהטלפון מחובר לבלוטות' של הרכב", s.announceInCar) { Store.setSettings(s.copy(announceInCar = it)) }
                var car by remember { mutableStateOf(s.carName) }
                androidx.compose.material3.OutlinedTextField(car, { car = it; Store.setSettings(Store.settings.copy(carName = it)) },
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp), singleLine = true, label = { Text("שם הבלוטות' של הרכב") },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
            }
            item {
                DayHeader("הודעות מוכנות")
                Text("מופיעות בכפתור \"הודעה\" בדף איש קשר ובהתראה על שיחה שלא נענתה", fontSize = 13.sp, color = LocalPal.current.sub,
                    modifier = Modifier.padding(horizontal = 20.dp))
            }
            items(Store.templates(), key = { "tpl$it" }) { t ->
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { editTpl = t; tplText = t }) { Icon(Icons.Filled.Edit, "עריכה") }
                    IconButton(onClick = { Store.setTemplates(Store.templates() - t) }) { Icon(Icons.Filled.Delete, "מחיקה") }
                }
            }
            item { TextButton(onClick = { editTpl = ""; tplText = "" }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("+ הודעה מוכנה") } }
            item {
                DayHeader("ספאם")
                SwitchRow("חסימת מספרים שסומנו כספאם", if (screening) "חסימה פעילה" else "צריך לאשר לאפליקציה לסנן שיחות", s.blockSpam) {
                    Store.setSettings(s.copy(blockSpam = it))
                }
                if (!screening && Build.VERSION.SDK_INT >= 29) TextButton(onClick = {
                    runCatching { roleLauncher.launch(ctx.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)) }
                }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("הפעל סינון שיחות") }
                val spamList = Store.spamList()
                if (spamList.isEmpty()) Text("אין מספרים מסומנים. מסמנים מתוך דף איש קשר או מספר ← ⋮", fontSize = 13.sp,
                    color = LocalPal.current.sub, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                spamList.forEach { n ->
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtNum("0$n"), fontSize = 15.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { Store.setSpam(listOf(n), false) }) { Text("הסר") }
                    }
                }
            }
            item {
                DayHeader("התראות")
                if (!notifOk) TextButton(onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    modifier = Modifier.padding(horizontal = 12.dp)) { Text("אפשר התראות") }
                SwitchRow("ימי הולדת", "התראה ב-9:00 עם כפתור ברכה בוואטסאפ", s.bdayNotif) { Store.setSettings(s.copy(bdayNotif = it)) }
                SwitchRow("סיכום ערב", "כמה שיחות עוד מחכות לך — רק אם יש", s.summaryNotif) {
                    Store.setSettings(s.copy(summaryNotif = it)); Daily.schedule(ctx)
                }
                if (s.summaryNotif) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(18, 20, 21, 22).forEach { h -> TagChip("$h:00", s.summaryHour == h) { Store.setSettings(s.copy(summaryHour = h)); Daily.schedule(ctx) } }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { DayHeader("תגיות") }
                    TextButton(onClick = { addTag = true }, modifier = Modifier.padding(end = 8.dp, top = 10.dp)) { Text("+ תגית") }
                }
            }
            items(Store.tags, key = { "t$it" }) { t ->
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Text("${Store.tagCount(t)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    IconButton(onClick = { Store.moveTag(t, -1) }) { Icon(Icons.Filled.KeyboardArrowUp, "למעלה") }
                    IconButton(onClick = { Store.moveTag(t, 1) }) { Icon(Icons.Filled.KeyboardArrowDown, "למטה") }
                    IconButton(onClick = { rename = t }) { Icon(Icons.Filled.Edit, "שינוי שם") }
                    IconButton(onClick = { delTag = t }) { Icon(Icons.Filled.Delete, "מחיקה") }
                }
            }
            item {
                DayHeader("גיבוי")
                Text("התגיות, ההערות וסיכומי השיחות נשמרים באפליקציה. אנשי הקשר עצמם נשמרים בחשבון גוגל כרגיל.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp))
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = {
                        exportLauncher.launch("contacts-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json")
                    }) { Text("שמור גיבוי לקובץ") }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("שחזר מקובץ") }
                }
            }
            item {
                DayHeader("עוזר קולי")
                Text("• כפתור המיקרופון: \"התקשר לדני\", \"שלח הודעה לקרן שאני מאחר\", \"תזכיר לי להתקשר לאבי מחר\", \"תוסיף לדני תגית עבודה\", \"למי לא חזרתי\", \"מי התקשר היום\".\n" +
                    "• Gemini: הוסף כינוי לאיש קשר (\"אמא\") — ואז \"היי גוגל, התקשר לאמא\" עובד.\n" +
                    "• לחיצה ארוכה על האייקון: לוח מקשים, להחזיר שיחה, פקודה קולית, חיפוש.\n" +
                    "• כפתור \"פקודה קולית\" בהגדרות המהירות: משוך את המסך למטה ← ✎ (עריכה) ← גרור את הכפתור.\n" +
                    "• ווידג'ט למסך הבית: לחיצה ארוכה על מסך הבית ← ווידג'טים ← אנשי הקשר שלי.",
                    fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(horizontal = 20.dp))
            }
        }
    }

    editTpl?.let { old ->
        AlertDialog(onDismissRequest = { editTpl = null }, title = { Text(if (old.isEmpty()) "הודעה מוכנה חדשה" else "עריכת הודעה") },
            text = { OutlinedTextField(tplText, { tplText = it }, Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = {
                val l = Store.templates().toMutableList()
                if (old.isEmpty()) { if (tplText.isNotBlank()) l += tplText.trim() } else { val i = l.indexOf(old); if (i >= 0) l[i] = tplText.trim() }
                Store.setTemplates(l); editTpl = null
            }) { Text("שמור") } },
            dismissButton = { TextButton(onClick = { editTpl = null }) { Text("ביטול") } })
    }
    rename?.let { old ->
        var v by remember(old) { mutableStateOf(old) }
        AlertDialog(onDismissRequest = { rename = null }, title = { Text("שינוי שם תגית") },
            text = { OutlinedTextField(v, { v = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { Store.renameTag(old, v); rename = null }) { Text("שמור") } },
            dismissButton = { TextButton(onClick = { rename = null }) { Text("ביטול") } })
    }
    if (addTag) {
        var v by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { addTag = false }, title = { Text("תגית חדשה") },
            text = { OutlinedTextField(v, { v = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { Store.addTag(v); addTag = false }) { Text("הוסף") } },
            dismissButton = { TextButton(onClick = { addTag = false }) { Text("ביטול") } })
    }
    delTag?.let { t ->
        AlertDialog(onDismissRequest = { delTag = null }, title = { Text("למחוק את התגית \"$t\"?") },
            text = { Text("התגית תוסר מ-${Store.tagCount(t)} אנשי קשר. אנשי הקשר עצמם לא יימחקו.") },
            confirmButton = { TextButton(onClick = { Store.deleteTag(t); delTag = null }) { Text("מחק") } },
            dismissButton = { TextButton(onClick = { delTag = null }) { Text("ביטול") } })
    }
}

/** WhatsApp calls in the call log: on/off, and the notification access it needs */
@Composable
fun WaCallsRow() {
    val ctx = LocalContext.current
    val s = Store.settings
    var granted by remember { mutableStateOf(WaCalls.granted(ctx)) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) granted = WaCalls.granted(ctx) }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
    }
    fun openAccess() = runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    SwitchRow("שיחות וואטסאפ ביומן השיחות",
        when { !s.waCalls -> "שיחות קוליות ווידאו מוואטסאפ, לפי ההתראות שלו"; granted -> "פעיל — שיחות חדשות ייכנסו מעכשיו"; else -> "צריך לאשר \"גישה להתראות\" — לחץ כאן" },
        s.waCalls) { on ->
        Store.setSettings(s.copy(waCalls = on))
        if (on && !WaCalls.granted(ctx)) openAccess() else if (on) WaCalls.rebind(ctx)
        Repo.refresh(ctx)
    }
    if (s.waCalls && !granted) TextButton(onClick = { openAccess() }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("אישור גישה להתראות") }
}

/** "decline with a message" on the incoming-call card, and the two permissions it uses */
@Composable
fun QuickReplyRow() {
    val ctx = LocalContext.current
    val s = Store.settings
    // texts go out through "ההודעות שלי"; only ending the ringing call needs a permission here
    val perms = if (android.os.Build.VERSION.SDK_INT >= 28) listOf(android.Manifest.permission.ANSWER_PHONE_CALLS) else emptyList()
    var ok by remember { mutableStateOf(perms.all { has(ctx, it) }) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { ok = perms.all { has(ctx, it) } }
    SwitchRow("דחייה עם הודעה", if (!s.quickReply) "כפתור בכרטיס של שיחה נכנסת: דוחה את השיחה ושולח הודעה מוכנה"
        else if (ok) "פעיל — נשלח דרך \"ההודעות שלי\", מתוך ההודעות המוכנות שלך" else "צריך אישור לניתוק שיחה — לחץ כאן", s.quickReply) { on ->
        Store.setSettings(s.copy(quickReply = on))
        if (on && !ok) ask.launch(perms.toTypedArray())
    }
    if (s.quickReply && !ok) TextButton(onClick = { ask.launch(perms.toTypedArray()) }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("אישור הרשאות") }
}
