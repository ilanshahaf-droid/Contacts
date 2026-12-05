package com.ilan.contacts

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** small window over everything (from the missed-call notification): pick a ready message, it opens in "ההודעות שלי" */
class TemplatePickActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        val number = intent.getStringExtra("number").orEmpty()
        if (number.isBlank()) { finish(); return }
        val name = Caller.nameOf(this, number) ?: fmtNum(number)
        setContent { AppTheme { TemplatePicker(name, onPick = { t -> Act.sms(this, number, t); finish() }, onClose = { finish() }) } }
    }
}

@Composable
fun TemplatePicker(name: String, onPick: (String) -> Unit, onClose: () -> Unit) {
    val pal = LocalPal.current
    Box(Modifier.fillMaxSize().background(Color(0x66000000))
        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center) {
        Column(Modifier.padding(24.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(pal.card)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}.padding(vertical = 14.dp)) {
            Text("הודעה ל$name", fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            TemplateList(onPick)
            Text("ההודעה תיפתח ב\"ההודעות שלי\" לפני השליחה", fontSize = 12.sp, color = pal.sub, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }
    }
}

@Composable
fun TemplateList(onPick: (String) -> Unit) {
    val pal = LocalPal.current
    Store.templates().forEach { t ->
        Text(t, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().clickable { onPick(t) }.padding(horizontal = 20.dp, vertical = 12.dp))
    }
    Text("✏️ הודעה חדשה", fontSize = 16.sp, color = pal.sub, modifier = Modifier.fillMaxWidth().clickable { onPick("") }.padding(horizontal = 20.dp, vertical = 12.dp))
}

/** "מזכיר שנפגשים מחר ב-16:00" */
fun meetingReminderText(contactName: String, ev: CalEvent): String {
    val first = contactName.trim().substringBefore(' ')
    val days = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(),
        java.time.Instant.ofEpochMilli(ev.begin).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
    val day = when (days) { 0L -> "היום"; 1L -> "מחר"; else -> "ב" + dayLabel(ev.begin) }
    return "היי $first, מזכיר שנפגשים $day" + (if (ev.allDay) "" else " ב-${hm(ev.begin)}") + ". נתראה!"
}
