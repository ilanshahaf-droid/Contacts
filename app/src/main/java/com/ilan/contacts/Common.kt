package com.ilan.contacts

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

val avatarColors = listOf(0xFF3D63FF, 0xFF00A884, 0xFFE8614D, 0xFF8E5CF7, 0xFFF2A31B, 0xFF1E9BD7, 0xFFD6487E, 0xFF4F8A3C)
fun avatarColor(key: String) = Color(avatarColors[(key.hashCode() and 0x7fffffff) % avatarColors.size])
val MissedRed = Color(0xFFD93B30)
val InGreen = Color(0xFF1DAA61)
val OutBlue = Color(0xFF3D8BFF)

fun lerpColor(a: Color, b: Color, t: Float) = Color(
    a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val s = Store.settings
    val dark = when (s.themeMode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val accent = Color(s.accent)
    val scheme = if (dark) darkColorScheme(
        primary = lerpColor(accent, Color.White, 0.2f), onPrimary = Color(0xFF0B141A), secondary = accent,
        primaryContainer = lerpColor(accent, Color.Black, 0.6f), onPrimaryContainer = lerpColor(accent, Color.White, 0.8f),
        background = Color(0xFF0B141A), surface = Color(0xFF0B141A), onSurface = Color(0xFFE9EDEF),
        surfaceVariant = Color(0xFF202C33), onSurfaceVariant = Color(0xFF8696A0)
    ) else lightColorScheme(
        primary = accent, onPrimary = Color.White, secondary = accent,
        primaryContainer = lerpColor(accent, Color.White, 0.85f), onPrimaryContainer = lerpColor(accent, Color.Black, 0.5f),
        background = Color.White, surface = Color.White, onSurface = Color(0xFF111B21),
        surfaceVariant = Color(0xFFF0F2F5), onSurfaceVariant = Color(0xFF667781)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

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
    Box(Modifier.size(size).clip(CircleShape).background(avatarColor(key)), contentAlignment = Alignment.Center) {
        val b = bmp
        val ini = initials(name)
        when {
            b != null -> Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            ini.isNotEmpty() -> Text(ini, color = Color.White, fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.Bold)
            else -> Icon(Icons.Filled.Person, null, tint = Color.White, modifier = Modifier.size(size * 0.6f))
        }
    }
}

fun fmtTime(t: Long): String {
    val now = Calendar.getInstance(); val c = Calendar.getInstance().apply { timeInMillis = t }
    val sameYear = now.get(Calendar.YEAR) == c.get(Calendar.YEAR)
    val dayDiff = if (sameYear) now.get(Calendar.DAY_OF_YEAR) - c.get(Calendar.DAY_OF_YEAR) else 99
    val hm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(t))
    return when {
        dayDiff == 0 -> hm
        dayDiff == 1 -> "אתמול $hm"
        dayDiff in 2..6 -> SimpleDateFormat("EEEE", Locale("he")).format(Date(t)) + " $hm"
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

fun fmtDur(sec: Long): String = when {
    sec <= 0 -> ""
    sec < 60 -> "$sec שנ'"
    sec < 3600 -> "${sec / 60}:${"%02d".format(sec % 60)} דק'"
    else -> "${sec / 3600}:${"%02d".format((sec % 3600) / 60)} שע'"
}

fun isToday(t: Long): Boolean {
    val a = Calendar.getInstance(); val b = Calendar.getInstance().apply { timeInMillis = t }
    return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
}

@Composable
fun CallTypeIcon(c: Call, size: Dp = 16.dp) {
    val (res, color) = when {
        c.missed -> R.drawable.ic_missed to MissedRed
        c.outgoing -> R.drawable.ic_out to OutBlue
        else -> R.drawable.ic_in to InGreen
    }
    Icon(painterResource(res), null, tint = color, modifier = Modifier.size(size))
}

@Composable
fun RoundAction(icon: @Composable () -> Unit, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(76.dp).clickable(onClick = onClick).padding(vertical = 4.dp)) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

@Composable
fun TagChip(text: String, selected: Boolean, small: Boolean = false, onClick: (() -> Unit)? = null) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.clip(RoundedCornerShape(50)).background(bg)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = if (small) 8.dp else 14.dp, vertical = if (small) 2.dp else 7.dp)) {
        Text(text, fontSize = if (small) 11.sp else 14.sp, color = fg, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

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
                    Text("${Repo.nameFor(call)} · ${fmtTime(call.date)} ${fmtDur(call.duration)}", fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 120.dp), placeholder = { Text("על מה דיברנו, מה סוכם...") })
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
                Text("שמעתי: \"${Ui.heard}\"", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
