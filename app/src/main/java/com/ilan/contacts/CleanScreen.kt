package com.ilan.contacts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanScreen(onContact: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val dups = Repo.duplicates()
    val noName = Repo.contacts.filter { it.noName }
    var confirm by remember { mutableStateOf<List<Contact>?>(null) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("ניקוי וכפילויות") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SectionTitle(if (dups.isEmpty()) "לא נמצאו כפילויות 👌" else "כפולים אפשריים (${dups.size})") }
            items(dups, key = { g -> "d" + g.joinToString("_") { it.id.toString() } }) { g ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        g.forEach { c ->
                            Row(Modifier.fillMaxWidth().clickable { onContact(c.lookup) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(c.name, c.photo, c.lookup, 40.dp); Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(c.name.ifBlank { "(בלי שם)" }, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(c.phones.joinToString(", ") { it.number }.ifBlank { "אין מספר" }, fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        Button(onClick = { confirm = g }, modifier = Modifier.align(Alignment.End)) { Text("מזג לאיש קשר אחד") }
                    }
                }
            }
            item { SectionTitle(if (noName.isEmpty()) "אין אנשי קשר בלי שם 👌" else "בלי שם (${noName.size})") }
            items(noName, key = { "n" + it.id }) { c ->
                Row(Modifier.fillMaxWidth().clickable { Act.edit(ctx, c) }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar("", c.photo, c.lookup, 40.dp); Spacer(Modifier.width(10.dp))
                    Text(c.phones.firstOrNull()?.number ?: c.name.ifBlank { "ריק" }, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { Act.edit(ctx, c) }) { Text("הוסף שם") }
                }
            }
        }
    }
    confirm?.let { g ->
        AlertDialog(onDismissRequest = { confirm = null },
            title = { Text("למזג ${g.size} אנשי קשר?") },
            text = { Text("כל המספרים והפרטים יישמרו באיש קשר אחד. אם צריך, אפשר להפריד אותם שוב דרך אנשי הקשר של הטלפון.", fontSize = 15.sp) },
            confirmButton = { TextButton(onClick = {
                toast(ctx, if (Act.merge(ctx, g)) "מוזג" else "המיזוג נכשל"); confirm = null }) { Text("מזג", fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("ביטול") } })
    }
}
