package com.ilan.contacts

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

// ====================================================================== data

/** a contact — or a group ("קבוצה": lookup starts with "grp:", name is the group's name, kids are its contacts) shown as one button */
data class WItem(val lookup: String, val name: String, val number: String, val photo: String?, val kids: List<WItem> = emptyList()) {
    val isGroup get() = lookup.startsWith("grp:")
}
/** action: open | call | sms | wa */
data class WConf(val items: List<WItem>, val action: String, val title: String)

val W_ACTIONS = listOf("open" to "פתיחת דף איש הקשר", "call" to "חיוג ישיר", "sms" to "הודעת טקסט", "wa" to "וואטסאפ")

object WidgetStore {
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun get(ctx: Context, id: Int): WConf? = runCatching {
        val o = JSONObject(prefs(ctx).getString("w$id", null) ?: return null)
        val a = o.getJSONArray("items")
        WConf((0 until a.length()).map { i -> item(a.getJSONObject(i)) },
            o.optString("action", "open"), o.optString("title", "אנשי קשר"))
    }.getOrNull()

    private fun item(x: JSONObject): WItem = WItem(x.getString("l"), x.optString("n"), x.optString("p"), x.optString("ph").ifEmpty { null },
        x.optJSONArray("k")?.let { k -> (0 until k.length()).map { item(k.getJSONObject(it)) } } ?: emptyList())
    private fun json(it: WItem): JSONObject = JSONObject().put("l", it.lookup).put("n", it.name).put("p", it.number).put("ph", it.photo ?: "")
        .apply { if (it.isGroup) put("k", JSONArray().apply { it.kids.forEach { k -> put(json(k)) } }) }

    fun put(ctx: Context, id: Int, c: WConf) {
        val a = JSONArray(); c.items.forEach { a.put(json(it)) }
        prefs(ctx).edit().putString("w$id", JSONObject().put("items", a).put("action", c.action).put("title", c.title).toString()).apply()
    }

    fun remove(ctx: Context, id: Int) { prefs(ctx).edit().remove("w$id").apply() }
}

/** fresh name / photo / number for a saved contact (it may have been renamed) */
private fun refresh(ctx: Context, it: WItem): WItem {
    if (it.isGroup) return it.copy(kids = it.kids.map { k -> refresh(ctx, k) })
    if (!has(ctx, Manifest.permission.READ_CONTACTS)) return it
    return runCatching {
        val uri = ContactsContract.Contacts.lookupContact(ctx.contentResolver, Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_LOOKUP_URI, it.lookup)) ?: return it
        var name = it.name; var photo = it.photo; var lookup = it.lookup
        ctx.contentResolver.query(uri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY, ContactsContract.Contacts.PHOTO_THUMBNAIL_URI, ContactsContract.Contacts.LOOKUP_KEY),
            null, null, null)?.use { c -> if (c.moveToFirst()) { name = c.getString(0) ?: name; photo = c.getString(1); lookup = c.getString(2) ?: lookup } }
        var number = it.number
        if (number.isBlank()) ctx.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID}=?", arrayOf(android.content.ContentUris.parseId(uri).toString()), null)?.use { c -> if (c.moveToFirst()) number = c.getString(0) ?: "" }
        WItem(lookup, name, number, photo)
    }.getOrDefault(it)
}

/** what a tap on a contact does */
fun widgetIntent(ctx: Context, action: String, it: WItem): Intent {
    val i = when {
        action == "call" && it.number.isNotBlank() ->
            Intent(if (has(ctx, Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(it.number)))
        action == "sms" && it.number.isNotBlank() -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(it.number)))
            .also { x -> if (ctx.packageManager.getLaunchIntentForPackage(Act.MESSAGES) != null) x.setPackage(Act.MESSAGES) }
        action == "wa" && it.number.isNotBlank() -> Intent(Intent.ACTION_VIEW, Act.waUri(it.number))
            .also { x -> if (ctx.packageManager.getLaunchIntentForPackage("com.whatsapp") != null) x.setPackage("com.whatsapp") }
        else -> Intent(ctx, MainActivity::class.java).putExtra("openLookup", it.lookup)
    }
    return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
}

// ====================================================================== icons drawn for the home screen

private fun photoBitmap(ctx: Context, photo: String?): Bitmap? = photo?.let { p ->
    runCatching { ctx.contentResolver.openInputStream(Uri.parse(p))?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
}

private fun drawAvatar(ctx: Context, c: Canvas, it: WItem, cx: Float, cy: Float, r: Float) {
    if (it.isGroup) { drawGroup(ctx, c, it.kids, cx, cy, r); return }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val ph = photoBitmap(ctx, it.photo)
    if (ph != null) {
        val size = (r * 2).toInt().coerceAtLeast(1)
        val sc = Bitmap.createScaledBitmap(ph, size, size, true)
        paint.shader = BitmapShader(sc, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(android.graphics.Matrix().apply { setTranslate(cx - r, cy - r) })
        }
        c.drawCircle(cx, cy, r, paint)
    } else {
        paint.color = avatarColors[(it.lookup.hashCode() and 0x7fffffff) % avatarColors.size].toInt()
        c.drawCircle(cx, cy, r, paint)
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = r * 0.8f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        c.drawText(initials(it.name).ifEmpty { "?" }, cx, cy - (t.descent() + t.ascent()) / 2, t)
    }
}

/** a group inside a folder: a small rounded square with up to four tiny photos */
private fun drawGroup(ctx: Context, c: Canvas, kids: List<WItem>, cx: Float, cy: Float, r: Float) {
    c.drawRoundRect(RectF(cx - r, cy - r, cx + r, cy + r), r * 0.5f, r * 0.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFDDE3F0.toInt() })
    val pad = r * 0.22f; val cell = (r * 2 - pad * 2) / 2; val rr = cell / 2 - r * 0.04f
    kids.take(4).forEachIndexed { i, k -> drawAvatar(ctx, c, k, cx - r + pad + cell * (i % 2) + cell / 2, cy - r + pad + cell * (i / 2) + cell / 2, rr) }
}

/** one contact: round photo; several: a folder with up to four small photos (like a home-screen folder) */
fun widgetIcon(ctx: Context, conf: WConf, sizePx: Int = 192): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val s = sizePx.toFloat()
    if (conf.items.size == 1 && !conf.items[0].isGroup) {
        drawAvatar(ctx, c, conf.items[0], s / 2, s / 2, s / 2 - 4)
    } else {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xDDF2F4F8.toInt() }
        c.drawRoundRect(RectF(4f, 4f, s - 4, s - 4), s * 0.27f, s * 0.27f, bg)
        val pad = s * 0.14f; val cell = (s - pad * 2) / 2; val r = cell / 2 - s * 0.03f
        conf.items.take(4).forEachIndexed { i, it ->
            val col = i % 2; val row = i / 2
            drawAvatar(ctx, c, it, pad + cell * col + cell / 2, pad + cell * row + cell / 2, r)
        }
    }
    return bmp
}

// ====================================================================== the widget

class ContactsWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val app = ctx.applicationContext
        val pr = goAsync()
        Thread { try { ids.forEach { render(app, mgr, it) } } finally { pr.finish() } }.start()
    }

    override fun onDeleted(ctx: Context, ids: IntArray) { ids.forEach { WidgetStore.remove(ctx, it) } }

    companion object {
        fun render(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val v = RemoteViews(ctx.packageName, R.layout.widget_contacts)
            val conf0 = WidgetStore.get(ctx, id)
            if (conf0 == null || conf0.items.isEmpty()) {
                v.setTextViewText(R.id.wc_label, "בחר אנשי קשר")
                v.setOnClickPendingIntent(R.id.wc_root, PendingIntent.getActivity(ctx, 5000 + id,
                    Intent(ctx, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                mgr.updateAppWidget(id, v); return
            }
            val conf = conf0.copy(items = conf0.items.map { refresh(ctx, it) })
            WidgetStore.put(ctx, id, conf)
            v.setImageViewBitmap(R.id.wc_icon, widgetIcon(ctx, conf))
            val single = conf.items.size == 1 && !conf.items[0].isGroup
            v.setTextViewText(R.id.wc_label, when { single -> conf.items[0].name.substringBefore(' ').ifBlank { conf.items[0].name }
                conf.items.size == 1 -> conf.items[0].name; else -> conf.title })
            val pi = if (single) PendingIntent.getActivity(ctx, 6000 + id, widgetIntent(ctx, conf.action, conf.items[0]),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            else PendingIntent.getActivity(ctx, 7000 + id, Intent(ctx, WidgetFolderActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.wc_root, pi)
            mgr.updateAppWidget(id, v)
        }

        fun updateAll(ctx: Context) {
            val app = ctx.applicationContext
            Thread {
                runCatching {
                    val mgr = AppWidgetManager.getInstance(app)
                    mgr.getAppWidgetIds(ComponentName(app, ContactsWidget::class.java)).forEach { render(app, mgr, it) }
                }
            }.start()
        }
    }
}

// ====================================================================== folder window (several contacts)

class WidgetFolderActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        val conf = WidgetStore.get(this, id)
        if (conf == null) { finish(); return }
        setContent { AppTheme { FolderView(conf, onSaveOrder = { items ->
            WidgetStore.put(this, id, conf.copy(items = items))
            val app = applicationContext
            Thread { ContactsWidget.render(app, AppWidgetManager.getInstance(app), id) }.start()
        }, onEdit = {
            startActivity(Intent(this, WidgetConfigActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            finish()
        }, onClose = { finish() }) } }
    }
}

@Composable
private fun FolderView(conf: WConf, onSaveOrder: (List<WItem>) -> Unit, onEdit: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val pal = LocalPal.current
    var order by remember { mutableStateOf(conf.items) }
    // a group opened inside the folder (a widget that is just one group opens straight into it)
    val onlyGroup = conf.items.size == 1 && conf.items[0].isGroup
    var open by remember { mutableStateOf(if (onlyGroup) conf.items[0] else null) }
    val reorder = remember { Reorder(canMove = { true }, onMove = { from, to ->
        val g = open
        if (g == null) {
            val a = order.indexOfFirst { it.lookup == from }; val b = order.indexOfFirst { it.lookup == to }
            order = order.moved(a, b)
        } else {
            val a = g.kids.indexOfFirst { it.lookup == from }; val b = g.kids.indexOfFirst { it.lookup == to }
            val ng = g.copy(kids = g.kids.moved(a, b)); open = ng
            order = order.map { if (it.lookup == ng.lookup) ng else it }
        }
    }, onEnd = { onSaveOrder(order) }) }
    val shown = open?.kids ?: order
    Box(Modifier.fillMaxSize().background(Color(0x66000000))
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center) {
        Column(Modifier.padding(26.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(pal.card)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(top = 18.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (open != null && !onlyGroup) Text("→", fontSize = 22.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    .clickable { open = null }.padding(end = 10.dp, start = 2.dp))
                Text(open?.name ?: conf.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(W_ACTIONS.firstOrNull { it.first == conf.action }?.second ?: "", fontSize = 12.sp, color = pal.sub)
            }
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.heightIn(max = 460.dp).padding(top = 8.dp), contentPadding = PaddingValues(8.dp)) {
                items(shown, key = { it.lookup }) { it ->
                    Column((if (reorder.key == it.lookup) Modifier else Modifier.animateItem()).reorderItem(reorder, it.lookup)
                        .clip(RoundedCornerShape(18.dp)).clickable {
                        if (it.isGroup) { open = it; return@clickable }
                        runCatching { ctx.startActivity(widgetIntent(ctx, conf.action, it)) }
                        onClose()
                    }.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (it.isGroup) GroupTile(it.kids, 60.dp) else Avatar(it.name, it.photo, it.lookup, 60.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(it.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                            fontWeight = if (it.isGroup) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.padding(horizontal = 4.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("לחיצה ארוכה וגרירה — שינוי הסדר", fontSize = 11.sp, color = pal.sub, modifier = Modifier.weight(1f))
                TextButton(onClick = onEdit) { Text("עריכה") }
            }
        }
    }
}

/** a group's button: rounded square with up to four small photos, like a folder on the home screen */
@Composable
fun GroupTile(kids: List<WItem>, size: androidx.compose.ui.unit.Dp) {
    val pal = LocalPal.current
    val cell = size * 0.42f
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(pal.barSel), contentAlignment = Alignment.Center) {
        Column(verticalArrangement = Arrangement.spacedBy(size * 0.04f)) {
            kids.take(4).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(size * 0.04f)) { row.forEach { k -> Avatar(k.name, k.photo, k.lookup, cell) } }
            }
        }
    }
}

// ====================================================================== setup screen (opens when the widget is added, or from "עריכה")

class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        if (!Repo.loaded) Repo.loadSnapshot(this)
        Repo.refresh(this)
        val old = WidgetStore.get(this, id)
        setContent { AppTheme { ConfigView(old) { conf ->
            WidgetStore.put(this, id, conf)
            val app = applicationContext
            Thread { ContactsWidget.render(app, AppWidgetManager.getInstance(app), id) }.start()
            setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            finish()
        } } }
    }
}

@Composable
private fun ConfigView(old: WConf?, onSave: (WConf) -> Unit) {
    val pal = LocalPal.current
    val selected = remember { mutableStateListOf<WItem>().also { l -> old?.items?.let { l.addAll(it) } } }
    var action by remember { mutableStateOf(old?.action ?: "open") }
    var title by remember { mutableStateOf(old?.title ?: "אנשי קשר") }
    var editing by remember { mutableStateOf<WItem?>(null) }       // a group being created / edited
    val ed = editing
    if (ed != null) {
        GroupEditor(ed, onDone = { g ->
            val i = selected.indexOfFirst { it.lookup == g.lookup }
            if (i >= 0) selected[i] = g else selected.add(0, g)
            editing = null
        }, onDelete = { selected.removeAll { it.lookup == ed.lookup }; editing = null }, onCancel = { editing = null })
        return
    }
    val groups = selected.filter { it.isGroup }
    Column(Modifier.fillMaxSize().background(pal.bg).statusBarsPadding().navigationBarsPadding()) {
        Text("ווידג'ט אנשי קשר", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 22.dp, top = 18.dp))
        Text(if (selected.size > 1 || groups.isNotEmpty()) "${selected.size} פריטים — כפתור אחד שנפתח לתיקייה" else "בחר איש קשר אחד או כמה, או צור קבוצה",
            fontSize = 13.sp, color = pal.sub, modifier = Modifier.padding(start = 22.dp, bottom = 8.dp))
        DayHeader("לחיצה על איש קשר")
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(W_ACTIONS) { (k, l) -> TagChip(l, action == k) { action = k } }
        }
        if (selected.size > 1) {
            DayHeader("שם התיקייה")
            TextField(title, { title = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), singleLine = true, shape = RoundedCornerShape(20.dp),
                colors = TextFieldDefaults.colors(focusedContainerColor = pal.card, unfocusedContainerColor = pal.card,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
        }
        // groups: one button in the folder that opens to its own contacts
        DayHeader("קבוצות")
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(groups, key = { it.lookup }) { g -> TagChip("👥 ${g.name} (${g.kids.size}) ✎", true) { editing = g } }
            item { TagChip("+ קבוצה חדשה", false) { editing = WItem("grp:" + System.currentTimeMillis(), "", "", null) } }
        }
        ContactPicker(selected, Modifier.weight(1f))
        Button(onClick = { onSave(WConf(selected.toList(), action, title.ifBlank { "אנשי קשר" })) }, enabled = selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp), shape = RoundedCornerShape(26.dp)) {
            Text(if (selected.isEmpty()) "בחר לפחות איש קשר אחד" else "שמור", fontSize = 16.sp)
        }
    }
}

/** create / edit a group: its name and who is in it */
@Composable
private fun GroupEditor(g: WItem, onDone: (WItem) -> Unit, onDelete: () -> Unit, onCancel: () -> Unit) {
    val pal = LocalPal.current
    var name by remember { mutableStateOf(g.name) }
    val kids = remember { mutableStateListOf<WItem>().also { it.addAll(g.kids) } }
    val isNew = g.name.isBlank() && g.kids.isEmpty()
    androidx.activity.compose.BackHandler(onBack = onCancel)
    Column(Modifier.fillMaxSize().background(pal.bg).statusBarsPadding().navigationBarsPadding()) {
        Text(if (isNew) "קבוצה חדשה" else "עריכת קבוצה", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 22.dp, top = 18.dp))
        Text("כפתור אחד בתיקייה, שנפתח לאנשי הקשר שבחרת כאן", fontSize = 13.sp, color = pal.sub, modifier = Modifier.padding(start = 22.dp, bottom = 8.dp))
        DayHeader("שם הקבוצה")
        TextField(name, { name = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), singleLine = true, shape = RoundedCornerShape(20.dp),
            placeholder = { Text("למשל: חברים") },
            colors = TextFieldDefaults.colors(focusedContainerColor = pal.card, unfocusedContainerColor = pal.card,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
        DayHeader("מי בקבוצה (${kids.size})")
        ContactPicker(kids, Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!isNew) TextButton(onClick = onDelete) { Text("מחק קבוצה", color = MissedRed) }
            TextButton(onClick = onCancel) { Text("ביטול") }
            Spacer(Modifier.weight(1f))
            Button(onClick = { onDone(g.copy(name = name.trim(), kids = kids.toList())) }, enabled = name.isNotBlank() && kids.isNotEmpty(),
                modifier = Modifier.height(50.dp), shape = RoundedCornerShape(25.dp)) {
                Text(when { name.isBlank() -> "תן שם לקבוצה"; kids.isEmpty() -> "בחר אנשי קשר"; else -> "שמור קבוצה" }, fontSize = 15.sp)
            }
        }
    }
}

/** pick contacts (from all / favorites / a tag, with search) into [selected] */
@Composable
private fun ContactPicker(selected: androidx.compose.runtime.snapshots.SnapshotStateList<WItem>, modifier: Modifier) {
    val pal = LocalPal.current
    var q by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("all") }   // all | fav | tag:<name>
    val list = Repo.contacts.filter { c ->
        !c.noName && (q.isBlank() || c.name.contains(q.trim(), true)) && when {
            source == "fav" -> c.starred
            source.startsWith("tag:") -> source.removePrefix("tag:") in Store.tagsOf(c.lookup)
            else -> true
        }
    }.sortedBy { c -> if (source == "all" && selected.any { it.lookup == c.lookup }) 0 else 1 }
    Column(modifier) {
        DayHeader("בחירה מתוך")
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { TagChip("כל אנשי הקשר", source == "all") { source = "all" } }
            item { TagChip("⭐ מועדפים", source == "fav") { source = "fav" } }
            items(Store.tags) { t -> TagChip("🏷️ $t", source == "tag:$t") { source = "tag:$t" } }
        }
        Spacer(Modifier.height(8.dp))
        TextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp), singleLine = true, shape = RoundedCornerShape(28.dp),
            placeholder = { Text("חיפוש") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
            colors = TextFieldDefaults.colors(focusedContainerColor = pal.card, unfocusedContainerColor = pal.card,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
        if (source != "all" && list.isNotEmpty()) {
            val allOn = list.all { c -> selected.any { it.lookup == c.lookup } }
            TextButton(onClick = {
                if (allOn) selected.removeAll { s -> list.any { it.lookup == s.lookup } }
                else list.filter { c -> selected.none { it.lookup == c.lookup } }
                    .forEach { c -> selected += WItem(c.lookup, c.name, c.phones.firstOrNull()?.number ?: "", c.photo) }
            }, modifier = Modifier.padding(horizontal = 12.dp)) { Text(if (allOn) "בטל את כולם (${list.size})" else "בחר את כולם (${list.size})") }
        } else Spacer(Modifier.height(8.dp))
        if (list.isEmpty()) Text(if (source == "fav") "אין מועדפים" else "אין אנשי קשר בבחירה הזו", color = pal.sub,
            modifier = Modifier.padding(24.dp))
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(list, key = { _, c -> c.id }) { i, c ->
                val on = selected.any { it.lookup == c.lookup }
                Column(Modifier.groupItem(i == 0, i == list.size - 1)) {
                    Row(Modifier.fillMaxWidth().clickable {
                        if (on) selected.removeAll { it.lookup == c.lookup }
                        else selected += WItem(c.lookup, c.name, c.phones.firstOrNull()?.number ?: "", c.photo)
                    }.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(c.name, c.photo, c.lookup, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(c.name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Checkbox(on, null)
                    }
                    if (i != list.size - 1) RowDivider(64.dp)
                }
            }
        }
    }
}
