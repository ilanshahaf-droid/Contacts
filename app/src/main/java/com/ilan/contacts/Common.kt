package com.ilan.contacts

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ------------------------------------------------------------------ design system (One UI–like)

val avatarColors = listOf(0xFF5C7CFA, 0xFF20B486, 0xFFEF6A5A, 0xFF9775FA, 0xFFF4A62A, 0xFF339AF0, 0xFFE64980, 0xFF5C940D)
fun avatarColor(key: String) = Color(avatarColors[(key.hashCode() and 0x7fffffff) % avatarColors.size])
val MissedRed = Color(0xFFE5483E)
val InGreen = Color(0xFF1FA463)
val WaGreen = Color(0xFF25D366)
val OutBlue = Color(0xFF3B82F6)
val Amber = Color(0xFFF4A62A)
val MailRed = Color(0xFFEA4335)

/** screen background, cards, secondary text, separators, bottom bar */
data class Pal(val bg: Color, val card: Color, val sub: Color, val line: Color, val bar: Color, val barSel: Color, val dark: Boolean)
val LocalPal = staticCompositionLocalOf { Pal(Color(0xFFF2F3F7), Color.White, Color(0xFF6B7280), Color(0xFFEDEEF2), Color.White, Color(0xFFE8EAF0), false) }

fun lerpColor(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val s = Store.settings
    val dark = when (s.themeMode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val accent = Color(s.accent)
    val pal = if (dark) Pal(Color(0xFF000000), Color(0xFF17181C), Color(0xFF9CA3AF), Color(0xFF26272D), Color(0xFF202126), Color(0xFF34363D), true)
        else Pal(Color(0xFFF2F3F7), Color.White, Color(0xFF6B7280), Color(0xFFEDEEF2), Color.White, Color(0xFFE8EAF0), false)
    val scheme = if (dark) darkColorScheme(
        primary = lerpColor(accent, Color.White, 0.2f), onPrimary = Color.Black, secondary = accent,
        primaryContainer = lerpColor(accent, Color.Black, 0.55f), onPrimaryContainer = lerpColor(accent, Color.White, 0.85f),
        background = pal.bg, surface = pal.bg, onSurface = Color(0xFFF3F4F6),
        surfaceVariant = pal.card, onSurfaceVariant = pal.sub, surfaceContainerHigh = pal.card
    ) else lightColorScheme(
        primary = accent, onPrimary = Color.White, secondary = accent,
        primaryContainer = lerpColor(accent, Color.White, 0.86f), onPrimaryContainer = lerpColor(accent, Color.Black, 0.45f),
        background = pal.bg, surface = pal.bg, onSurface = Color(0xFF111318),
        surfaceVariant = Color(0xFFEDEEF2), onSurfaceVariant = pal.sub, surfaceContainerHigh = Color.White
    )
    CompositionLocalProvider(LocalPal provides pal) { MaterialTheme(colorScheme = scheme, content = content) }
}

/** a white rounded block on the grey background */
@Composable
fun CardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(LocalPal.current.card), content = content)
}

/** list rows that together look like one card (first row rounds the top, last row the bottom) */
@Composable
fun Modifier.groupItem(first: Boolean, last: Boolean): Modifier {
    val r = 24.dp
    val shape = RoundedCornerShape(topStart = if (first) r else 0.dp, topEnd = if (first) r else 0.dp,
        bottomStart = if (last) r else 0.dp, bottomEnd = if (last) r else 0.dp)
    return this.padding(horizontal = 12.dp).fillMaxWidth().clip(shape).background(LocalPal.current.card)
}

@Composable
fun RowDivider(start: Dp = 72.dp) { HorizontalDivider(Modifier.padding(start = start, end = 16.dp), color = LocalPal.current.line, thickness = 1.dp) }

@Composable
fun DayHeader(t: String) {
    Text(t, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = LocalPal.current.sub,
        modifier = Modifier.fillMaxWidth().padding(start = 26.dp, end = 26.dp, top = 18.dp, bottom = 8.dp))
}

/** large One UI title */
@Composable
fun BigHeader(title: String, subtitle: String = "", actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle.isNotBlank()) Text(subtitle, fontSize = 14.sp, color = LocalPal.current.sub)
        }
        actions()
    }
}

fun dayLabel(t: Long): String {
    val now = Calendar.getInstance(); val c = Calendar.getInstance().apply { timeInMillis = t }
    val sameYear = now.get(Calendar.YEAR) == c.get(Calendar.YEAR)
    val diff = if (sameYear) now.get(Calendar.DAY_OF_YEAR) - c.get(Calendar.DAY_OF_YEAR) else 99
    return when (diff) {
        0 -> "היום"
        1 -> "אתמול"
        else -> SimpleDateFormat(if (sameYear) "EEEE, d 'ב'MMMM" else "EEEE, d 'ב'MMMM yyyy", Locale("he")).format(Date(t))
    }
}

fun hm(t: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(t))

// ------------------------------------------------------------------ avatars

object Photos {
    private val cache = LruCache<String, ImageBitmap>(300)
    fun cached(uri: String): ImageBitmap? = cache.get(uri)
    fun load(ctx: Context, uri: String): ImageBitmap? = runCatching {
        ctx.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
    }.getOrNull()?.also { cache.put(uri, it) }
}

fun initials(name: String): String {
    val w = name.trim().split(" ").filter { it.isNotBlank() && it.first().isLetter() }
    return when { w.isEmpty() -> ""; w.size == 1 -> w[0].take(1); else -> w[0].take(1) + w[1].take(1) }.uppercase()
}

@Composable
fun Avatar(name: String, photo: String?, key: String, size: Dp) {
    val ctx = LocalContext.current
    var bmp by remember(photo) { mutableStateOf(photo?.let { Photos.cached(it) }) }
    LaunchedEffect(photo) {
        if (photo != null && bmp == null) bmp = withContext(Dispatchers.IO) { Photos.load(ctx, photo) }
    }
    val base = avatarColor(key)
    Box(Modifier.size(size).clip(CircleShape).background(base.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        val b = bmp
        val ini = initials(name)
        when {
            b != null -> Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            ini.isNotEmpty() -> Text(ini, color = lerpColor(base, Color.Black, 0.15f), fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.Bold)
            else -> Icon(Icons.Filled.Person, null, tint = base, modifier = Modifier.size(size * 0.58f))
        }
    }
}

// ------------------------------------------------------------------ time helpers

fun fmtTime(t: Long): String {
    val now = Calendar.getInstance(); val c = Calendar.getInstance().apply { timeInMillis = t }
    val sameYear = now.get(Calendar.YEAR) == c.get(Calendar.YEAR)
    val dayDiff = if (sameYear) now.get(Calendar.DAY_OF_YEAR) - c.get(Calendar.DAY_OF_YEAR) else 99
    return when {
        dayDiff == 0 -> hm(t)
        dayDiff == 1 -> "אתמול ${hm(t)}"
        dayDiff in 2..6 -> SimpleDateFormat("EEEE", Locale("he")).format(Date(t)) + " ${hm(t)}"
        sameYear -> SimpleDateFormat("d/M", Locale.getDefault()).format(Date(t))
        else -> SimpleDateFormat("d/M/yy", Locale.getDefault()).format(Date(t))
    }
}

fun ago(t: Long): String {
    val m = (System.currentTimeMillis() - t) / 60000
    return when {
        m < 1 -> "עכשיו"
        m < 60 -> "לפני $m דק'"
        m < 120 -> "לפני שעה"
        m < 24 * 60 -> "לפני ${m / 60} שעות"
        m < 48 * 60 -> "אתמול"
        else -> "לפני ${m / (24 * 60)} ימים"
    }
}

/** Samsung style: "7 דק' 27 שנ'" */
fun fmtDur(sec: Long): String = when {
    sec <= 0 -> ""
    sec < 60 -> "$sec שנ'"
    sec < 3600 -> "${sec / 60} דק' ${sec % 60} שנ'"
    else -> "${sec / 3600} שע' ${(sec % 3600) / 60} דק'"
}

fun mmss(ms: Long): String { val s = ms / 1000; return "%02d:%02d".format(s / 60, s % 60) }

fun isToday(t: Long): Boolean {
    val a = Calendar.getInstance(); val b = Calendar.getInstance().apply { timeInMillis = t }
    return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
}

// ------------------------------------------------------------------ small components

@Composable
fun typeColor(c: Call): Color = when {
    c.missed -> MissedRed
    c.outgoing -> InGreen
    else -> LocalPal.current.sub
}

@Composable
fun CallTypeIcon(c: Call, size: Dp = 16.dp) {
    val res = when { c.missed -> R.drawable.ic_missed; c.outgoing -> R.drawable.ic_out; else -> R.drawable.ic_in }
    Icon(painterResource(res), null, tint = typeColor(c), modifier = Modifier.size(size))
    if (c.wa != 0) { Spacer(Modifier.width(3.dp)); Icon(painterResource(R.drawable.ic_wa), "וואטסאפ", tint = WaGreen, modifier = Modifier.size(size)) }
}

/** small mic shown next to a recorded call */
@Composable
fun MicButton(active: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).clip(CircleShape)
        .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
        .clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_mic), "הקלטה", tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp))
    }
}

@Composable
fun RoundAction(icon: @Composable () -> Unit, label: String, color: Color, modifier: Modifier = Modifier.width(78.dp), onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 8.dp)) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(color.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

@Composable
fun TagChip(text: String, selected: Boolean, small: Boolean = false, onClick: (() -> Unit)? = null) {
    val pal = LocalPal.current
    val bg = if (selected) MaterialTheme.colorScheme.primary else if (small) pal.line else pal.card
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
    Box(Modifier.clip(RoundedCornerShape(50)).background(bg)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = if (small) 9.dp else 15.dp, vertical = if (small) 3.dp else 8.dp)) {
        Text(text, fontSize = if (small) 11.sp else 14.sp, color = fg, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
    }
}

// ------------------------------------------------------------------ drag to reorder (long press, then move)

class Reorder(private val canMove: (Any) -> Boolean, private val onMove: (Any, Any) -> Unit, private val onEnd: () -> Unit = {}) {
    val rects = mutableStateMapOf<Any, Rect>()
    var key by mutableStateOf<Any?>(null); private set
    private var pos by mutableStateOf(Offset.Zero)

    fun start(k: Any) { val r = rects[k] ?: return; key = k; pos = r.topLeft }
    fun drag(d: Offset) {
        val k = key ?: return
        pos += d
        val me = rects[k] ?: return
        val c = pos + Offset(me.width / 2, me.height / 2)
        val t = rects.entries.firstOrNull { (kk, r) -> kk != k && canMove(kk) && r.contains(c) }?.key
        if (t != null) onMove(k, t)
    }
    fun end() { if (key != null) { key = null; onEnd() } }
    fun offsetOf(k: Any): Offset = if (k == key) rects[k]?.let { pos - it.topLeft } ?: Offset.Zero else Offset.Zero
}

/** put on each grid item: long press lifts it, dragging moves it, the others make room */
@Composable
fun Modifier.reorderItem(r: Reorder, k: Any): Modifier {
    val haptic = LocalHapticFeedback.current
    val dragging = r.key == k
    return this
        .onGloballyPositioned { c -> r.rects[k] = Rect(c.positionInParent(), c.size.toSize()) }
        .zIndex(if (dragging) 1f else 0f)
        .graphicsLayer {
            val o = r.offsetOf(k); translationX = o.x; translationY = o.y
            if (dragging) { scaleX = 1.1f; scaleY = 1.1f; alpha = 0.92f }
        }
        .pointerInput(k) {
            detectDragGesturesAfterLongPress(
                onDragStart = { r.start(k); haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                onDrag = { ch, d -> ch.consume(); r.drag(d) },
                onDragEnd = { r.end() }, onDragCancel = { r.end() })
        }
}

/** moves item `from` to the place of `to` */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices || from == to) return this
    val m = toMutableList(); val x = m.removeAt(from); m.add(to, x); return m
}

// ------------------------------------------------------------------ recording player

@Composable
fun RecPlayer(rec: Rec, call: Call? = null, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val mp = remember(rec.uri) { MediaPlayer() }
    var playing by remember(rec.uri) { mutableStateOf(false) }
    var ready by remember(rec.uri) { mutableStateOf(false) }
    var pos by remember(rec.uri) { mutableFloatStateOf(0f) }
    var dur by remember(rec.uri) { mutableIntStateOf(rec.durMs.toInt().coerceAtLeast(1)) }
    DisposableEffect(rec.uri) {
        runCatching {
            mp.setDataSource(ctx, rec.uri)
            mp.setOnPreparedListener { ready = true; dur = it.duration.coerceAtLeast(1); it.start(); playing = true }
            mp.setOnCompletionListener { playing = false; pos = 0f }
            mp.prepareAsync()
        }.onFailure { toast(ctx, "לא הצלחתי לפתוח את ההקלטה") }
        onDispose { runCatching { mp.release() } }
    }
    LaunchedEffect(playing) {
        while (playing) { runCatching { pos = mp.currentPosition.toFloat() }; delay(200) }
    }
    val pal = LocalPal.current
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp).clip(RoundedCornerShape(18.dp)).background(pal.bg).padding(10.dp)) {
        Text(rec.fileName, fontSize = 12.sp, color = pal.sub, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                if (!ready) return@IconButton
                if (playing) { mp.pause(); playing = false } else { mp.start(); playing = true }
            }) {
                if (playing) Icon(painterResource(R.drawable.ic_pause), "השהה", tint = MaterialTheme.colorScheme.primary)
                else Icon(Icons.Filled.PlayArrow, "נגן", tint = MaterialTheme.colorScheme.primary)
            }
            Text(mmss(pos.toLong()), fontSize = 12.sp, color = pal.sub)
            Slider(value = pos.coerceIn(0f, dur.toFloat()), onValueChange = { pos = it },
                onValueChangeFinished = { runCatching { mp.seekTo(pos.toInt()) } }, valueRange = 0f..dur.toFloat(),
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                colors = SliderDefaults.colors(inactiveTrackColor = pal.line))
            Text(mmss(dur.toLong()), fontSize = 12.sp, color = pal.sub)
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "סגור", tint = pal.sub) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { openRec(ctx, rec) }) { Text("פתח באפליקציה") }
            TextButton(onClick = { transcribe(ctx, rec, call) }) { Text(if (call != null) "תמלול לסיכום" else "תמלול") }
            TextButton(onClick = { shareRec(ctx, rec) }) { Text("שיתוף") }
        }
    }
}

fun openRec(ctx: Context, rec: Rec) = runCatching {
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(rec.uri, "audio/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "פתח הקלטה"))
}

fun shareRec(ctx: Context, rec: Rec) = runCatching {
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("audio/*").putExtra(Intent.EXTRA_STREAM, rec.uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "שיתוף הקלטה"))
}

/** sends the recording to "סדר יום" for transcription */
fun transcribe(ctx: Context, rec: Rec, call: Call? = null) {
    val i = Intent(Intent.ACTION_SEND).setType("audio/mp4").putExtra(Intent.EXTRA_STREAM, rec.uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).setPackage(Act.REMINDERS)
    if (call != null) i.putExtra("replyKey", call.key)     // "סדר יום" sends the text back -> saved as this call's summary
    try {
        ctx.startActivity(i)
        if (call != null) toast(ctx, "כשהתמלול יסתיים הוא יישמר כסיכום של השיחה")
    } catch (_: Exception) { toast(ctx, "\"סדר יום\" לא מותקן") }
}

// ------------------------------------------------------------------ dialogs

@Composable
fun CallNoteDialog(call: Call, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(Store.callNote(call)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("סיכום שיחה") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CallTypeIcon(call); Spacer(Modifier.width(6.dp))
                    Text("${Repo.nameFor(call)} · ${fmtTime(call.date)}", fontSize = 14.sp, color = LocalPal.current.sub)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp), placeholder = { Text("על מה דיברנו, מה סוכם...") },
                    shape = RoundedCornerShape(16.dp))
            }
        },
        confirmButton = { TextButton(onClick = { Store.setCallNote(call, text); onDismiss() }) { Text("שמור") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } }
    )
}

/** confirmation for a voice command (pick the right contact if several match) */
@Composable
fun CmdDialog(cmd: Cmd.Do, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val verb = when (cmd.kind) { "call" -> "להתקשר ל"; "sms" -> "הודעה ל"; "remind" -> "תזכורת להתקשר ל"; else -> "תגית \"${cmd.extra}\" ל" }
    fun run(c: Contact?) {
        val num = c?.phones?.firstOrNull()?.number ?: ""
        when (cmd.kind) {
            "call" -> if (num.isNotBlank()) Act.call(ctx, num) else toast(ctx, "אין מספר לאיש הקשר")
            "sms" -> if (num.isNotBlank()) Act.sms(ctx, num, cmd.extra) else toast(ctx, "אין מספר לאיש הקשר")
            "remind" -> Act.remind(ctx, c?.name ?: cmd.spokenName, num, cmd.extra)
            "tag" -> if (c != null && cmd.extra.isNotBlank()) { Store.addTagTo(c.lookup, cmd.extra); toast(ctx, "נוספה תגית \"${cmd.extra}\" ל${c.name}") }
        }
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(verb + (if (cmd.who.size == 1) cmd.who[0].name else cmd.spokenName) + "?") },
        text = {
            Column {
                Text("שמעתי: \"${Ui.heard}\"", fontSize = 13.sp, color = LocalPal.current.sub)
                if (cmd.extra.isNotBlank() && cmd.kind != "tag") Text(cmd.extra, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(8.dp))
                when {
                    cmd.who.isEmpty() && cmd.kind != "remind" -> Text("לא מצאתי איש קשר בשם \"${cmd.spokenName}\"")
                    cmd.who.size > 1 -> {
                        Text("מי מהם?", fontWeight = FontWeight.SemiBold)
                        LazyColumn(Modifier.heightIn(max = 300.dp)) {
                            items(cmd.who, key = { it.id }) { c ->
                                Row(Modifier.fillMaxWidth().clickable { run(c) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Avatar(c.name, c.photo, c.lookup, 36.dp)
                                    Text(c.name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (cmd.who.size == 1 || (cmd.who.isEmpty() && cmd.kind == "remind"))
                TextButton(onClick = { run(cmd.who.firstOrNull()) }) { Text(if (cmd.kind == "call") "התקשר" else "אישור") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } }
    )
}
