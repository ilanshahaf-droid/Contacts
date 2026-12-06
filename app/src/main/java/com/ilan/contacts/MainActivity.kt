package com.ilan.contacts

import android.Manifest
import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

sealed class Screen {
    data object Home : Screen()
    data class Person(val lookup: String) : Screen()
    data class Number(val number: String) : Screen()
    data object Clean : Screen()
    data object Settings : Screen()
    data object Recordings : Screen()
}

class MainActivity : ComponentActivity() {
    private var stack by mutableStateOf(listOf<Screen>(Screen.Home))
    private var voiceOnResume = false

    private val observer = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) { Repo.refresh(this@MainActivity) }
    }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        registerObservers(); Repo.refresh(this)
    }

    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val t = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!t.isNullOrBlank()) handleVoice(t)
    }

    fun go(s: Screen) { stack = stack + s }
    fun back() { if (stack.size > 1) stack = stack.dropLast(1) }
    private fun home() { stack = listOf(Screen.Home) }

    fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "למשל: התקשר לדני · למי לא חזרתי")
        try { voiceLauncher.launch(i) } catch (_: Exception) { toast(this, "זיהוי דיבור לא זמין במכשיר") }
    }

    private fun handleVoice(text: String) {
        Ui.heard = text
        when (val c = Voice.parse(text)) {
            is Cmd.ShowReturn -> { home(); Ui.tab = "recent"; Ui.recentFilter = "return" }
            is Cmd.ShowToday -> { home(); Ui.tab = "recent"; Ui.recentFilter = "today" }
            is Cmd.Search -> { home(); Ui.tab = "all"; Ui.q = c.q }
            is Cmd.Do -> Ui.cmd = c
        }
    }

    private fun askPermissions() {
        val p = listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALL_LOG,
            Manifest.permission.CALL_PHONE, Manifest.permission.READ_CALENDAR, RecRepo.perm(),
            Manifest.permission.READ_SMS, Manifest.permission.READ_PHONE_STATE, Manifest.permission.WRITE_CALL_LOG) +
            (if (android.os.Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList())
        val missing = p.filter { !has(this, it) }
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray())
    }

    private var observing = false
    private fun registerObservers() {
        if (observing) return
        runCatching {
            contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer)
            if (has(this, Manifest.permission.READ_CALL_LOG)) contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, observer)
            observing = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        if (!Repo.loaded) Repo.loadSnapshot(this)
        Ui.tab = Store.settings.lastTab
        enableEdgeToEdge()
        askPermissions()
        registerObservers()
        Daily.schedule(this)
        Thread { runCatching { Notifs.missed(applicationContext) } }.start()
        handleIntent(intent)
        setContent { AppTheme { Surface(Modifier.fillMaxSize(), color = LocalPal.current.bg) { Root() } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        Repo.refresh(this)
        ContactsWidget.updateAll(this)
        CloudSync.onOpen(this)
        if (voiceOnResume) { voiceOnResume = false; mainHandler.postDelayed({ startVoice() }, 250) }
    }

    override fun onDestroy() {
        runCatching { contentResolver.unregisterContentObserver(observer) }
        super.onDestroy()
    }

    /** launcher shortcuts */
    private fun handleIntent(i: Intent?) {
        i?.getStringExtra("openLookup")?.takeIf { it.isNotBlank() }?.let { lk -> i.removeExtra("openLookup"); stack = listOf(Screen.Home, Screen.Person(lk)) }
        i?.getStringExtra("tab")?.takeIf { it in listOf("keypad", "recent", "all", "fav") }?.let { t -> i.removeExtra("tab"); stack = listOf(Screen.Home); Ui.tab = t }
        i?.getStringExtra("openNumber")?.takeIf { it.isNotBlank() }?.let { n -> i.removeExtra("openNumber"); stack = listOf(Screen.Home, Screen.Number(n)) }
        when (i?.action) {
            "com.ilan.contacts.RETURN" -> { home(); Ui.tab = "recent"; Ui.recentFilter = "return" }
            "com.ilan.contacts.SEARCH" -> { home(); Ui.tab = "all"; Ui.focusSearch++ }
            "com.ilan.contacts.KEYPAD" -> { home(); Ui.tab = "keypad" }
            "com.ilan.contacts.MISSED" -> { home(); Ui.tab = "recent"; Ui.recentFilter = "missed" }
            "com.ilan.contacts.VOICE" -> { home(); voiceOnResume = true }
            else -> return
        }
        i.action = Intent.ACTION_MAIN
    }

    @Composable
    private fun Root() {
        val cur = stack.last()
        BackHandler(enabled = stack.size > 1 || Ui.q.isNotEmpty() || (Ui.tab == "keypad" && Ui.dialState.value.isNotEmpty())) {
            when { stack.size > 1 -> back(); Ui.q.isNotEmpty() -> Ui.q = ""; else -> Ui.dialState.value = "" }
        }
        Box(Modifier.fillMaxSize()) {
            when (cur) {
                is Screen.Home -> HomeScreen(
                    onContact = { go(Screen.Person(it)) }, onNumber = { go(Screen.Number(it)) }, onVoice = { startVoice() },
                    onClean = { go(Screen.Clean) }, onSettings = { go(Screen.Settings) }, onRecordings = { go(Screen.Recordings) })
                is Screen.Person -> {
                    val c = Repo.byLookup[cur.lookup]
                    if (c == null && Repo.loaded) mainHandler.post { back() } else if (c != null) PersonScreen(c, "", ::back)
                }
                is Screen.Number -> {
                    val c = Repo.contactFor(norm(cur.number))     // number was just saved -> show the contact
                    PersonScreen(c, cur.number, ::back)
                }
                is Screen.Clean -> CleanScreen(onContact = { go(Screen.Person(it)) }, onBack = ::back)
                is Screen.Settings -> SettingsScreen(::back)
                is Screen.Recordings -> RecordingsScreen(onContact = { go(Screen.Person(it)) }, onBack = ::back)
            }
        }
        Ui.cmd?.let { cmd -> if (cmd is Cmd.Do) CmdDialog(cmd) { Ui.cmd = null } }
    }
}
