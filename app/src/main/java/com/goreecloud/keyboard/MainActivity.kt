package com.goreecloud.keyboard

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import com.goreecloud.keyboard.clipboard.ClipboardStudio
import com.goreecloud.keyboard.live.TypingData
import com.goreecloud.keyboard.surface.Glyph
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.typing.DictionaryCatalog
import com.goreecloud.keyboard.typing.DictionaryPackStudio
import com.goreecloud.keyboard.typing.DomainDictionary
import com.goreecloud.keyboard.typing.OnlineDictionaryPanel
import com.goreecloud.keyboard.typing.PersonalDictionaryStore

class MainActivity : ComponentActivity() {
    private val inFront get() = hasWindowFocus() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    private val clipboard by lazy { ClipboardStudio(this) { inFront } }
    private val lookup by lazy { OnlineDictionaryPanel(this) { inFront } }
    private val packs by lazy { DictionaryPackStudio(this, { inFront }) { TypingData.personalChanged(this) } }
    private val dictionary by lazy { PersonalDictionaryStore(this) }
    private var enabled by mutableStateOf(false)
    private var selected by mutableStateOf(false)
    private var analytics by mutableStateOf(UsageSnapshot())
    private var page by mutableStateOf(Page.HOME)
    private var setup by mutableStateOf(false)
    private var welcome by mutableStateOf(true)
    private var sample by mutableStateOf("")
    private var personal by mutableStateOf<Set<String>?>(null)
    private var status by mutableStateOf("")
    private var confirmClear by mutableStateOf(false)

    private fun readWords() {
        if (!hasWindowFocus()) return
        try { personal = dictionary.load(); status = "" }
        catch (_: Exception) { personal = null; status = "Your words cannot be opened. Nothing was changed." }
    }

    private fun changeWords(done: String, change: (Set<String>) -> Set<String>?) {
        if (personal == null || !hasWindowFocus()) return
        try {
            val next = change(dictionary.load())
            if (next == null) { status = "Not saved. Use one word with English letters only."; return }
            dictionary.save(next)
            personal = next
            status = done
            TypingData.personalChanged(this)
        } catch (_: Exception) { personal = null; status = "Your words cannot be opened. Open this page again to check." }
    }

    private fun close() {
        sample = ""
        personal = null
        status = ""
        confirmClear = false
        clipboard.close()
        lookup.close()
        packs.close()
    }

    private fun open(next: Page) {
        close()
        page = next
        // Pages that show saved text stay out of screenshots, screen recordings and the recent-apps picture.
        if (next.personal) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (next == Page.MY_WORDS) readWords()
        if (next == Page.PRIVACY) analytics = KeyboardAnalytics.ledger(this).snapshot()
    }

    private fun refresh() {
        val component = ComponentName(this, KeyboardService::class.java)
        enabled = getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { ComponentName(it.packageName, it.serviceName) == component }
        selected = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.let(ComponentName::unflattenFromString) == component
        analytics = KeyboardAnalytics.ledger(this).snapshot()
    }

    override fun onPause() { close(); super.onPause() }
    override fun onResume() { super.onResume(); refresh() }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) { refresh(); if (page == Page.MY_WORDS && personal == null) readWords() } else close()
    }

    /** Another app may open a page by name, such as `saved`. It can only show the page; it cannot change anything. */
    private fun requested(intent: Intent?): Page? = intent?.getStringExtra("page")?.let { name -> Page.entries.find { it.name.equals(name, ignoreCase = true) } }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requested(intent)?.let { setup = false; open(it) }
    }

    private fun openLink(address: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)).addCategory(Intent.CATEGORY_BROWSABLE)) }
        catch (_: Exception) { status = "No browser is available. The address is $address" }
    }

    private fun pick() = getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    private fun allow() = startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        KeyboardSettings.open(this)
        TypingData.load(this)
        refresh()
        val asked = requested(intent)
        setup = asked == null && !KeyboardSettings.choices.setupDone
        open(asked ?: Page.HOME)
        @Suppress("DEPRECATION")
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown version"
        setContent {
            KeyboardTheme {
                val dark = LocalKeyboardColors.current.dark
                SideEffect {
                    WindowInsetsControllerCompat(window, window.decorView).apply {
                        // The first setup page has a color field behind the status bar: dark in light mode, pale in dark mode.
                        isAppearanceLightStatusBars = if (setup && welcome) dark else !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
                Surface(Modifier.fillMaxSize(), color = LocalKeyboardColors.current.page) {
                    if (setup) SetupWizard(enabled, selected, ::allow, ::pick, { welcome = it }) { KeyboardSettings.change { it.copy(setupDone = true) }; setup = false }
                    else key(page) { Current(version) }
                }
            }
        }
    }

    @Composable private fun Current(version: String) {
        val back = { open(page.parent ?: Page.HOME) }
        BackHandler(page != Page.HOME, back)
        when (page) {
            Page.HOME -> HomePage(enabled && selected, ::open) { setup = true }
            Page.TYPING -> TypingPage(back, sample) { sample = it }
            Page.LOOK -> LookPage(back)
            Page.SAVED -> SettingsPage(page.title, back) {
                SwitchRow(Glyph.SAVED, "Keep what I copy", "Text marked as secret is never kept", KeyboardSettings.choices.history) { on ->
                    KeyboardSettings.change { it.copy(history = on) }
                }
                Padded { clipboard.Panel() }
            }
            Page.WORDS -> WordsPage(back, ::open)
            Page.MY_WORDS -> MyWords(back)
            Page.TOPICS -> Topics(back)
            Page.PACKS -> SettingsPage(page.title, back) { Padded { packs.Panel() } }
            Page.LOOKUP -> SettingsPage(page.title, back) { Padded { lookup.Panel() } }
            Page.PRIVACY -> SettingsPage(page.title, back) {
                PageText("Keyboard has no permission to use the internet, the microphone, your contacts or your files.")
                PageText("To suggest, fix and undo words, it looks at a few characters beside the cursor while you type. It never does this in password boxes, and it never stores or logs what you type.")
                PageText("It keeps what you save yourself: your words, word packs, the last emoji you used and these settings. It also keeps what you copy, for 10 minutes or as long as it is pinned; you can turn that off under Emoji and saved items. Text that an app marks as secret is never kept. Words, copied text and packs are encrypted. Nothing is included in backups.")
                AnalyticsPanel(analytics,
                    onEnabled = { analytics = KeyboardAnalytics.ledger(this@MainActivity).setEnabled(it) },
                    onClear = { analytics = KeyboardAnalytics.ledger(this@MainActivity).clear() })
            }
            Page.AI -> AiPage(back)
            Page.LABS -> LabsPage(back)
            Page.SUPPORT -> { SupportPage(version, back, ::openLink) }
        }
        if (status.isNotEmpty() && page == Page.SUPPORT) Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) { PageText(status) }
    }

    @Composable private fun Padded(content: @Composable ColumnScope.() -> Unit) =
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)

    @Composable private fun MyWords(back: () -> Unit) = SettingsPage(Page.MY_WORDS.title, back) {
        val colors = LocalKeyboardColors.current
        var draft by remember { mutableStateOf("") }
        PageText("Names and words that Keyboard should suggest, swipe and never change. Capitals count: a word is written the way you save it. They stay encrypted on this phone. Do not save passwords or codes.")
        val words = personal
        if (words != null) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(colors.raised).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) Text("Add a word", Modifier.clearAndSetSemantics { }, colors.soft, fontSize = 16.sp)
                    BasicTextField(draft, { draft = it.take(24) }, Modifier.fillMaxWidth().semantics { contentDescription = "Add a word" },
                        textStyle = TextStyle(colors.onKey, fontSize = 16.sp), singleLine = true, cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false))
                }
                SoftButton("Save word", enabled = draft.isNotBlank()) {
                    val word = draft
                    changeWords("Saved on this phone") { DictionaryCatalog.add(it, word) }
                    if (status == "Saved on this phone") draft = ""
                }
            }
            if (status.isNotEmpty()) PageText(status)
            if (words.isEmpty()) PageText("No words saved yet.")
            words.sortedWith(String.CASE_INSENSITIVE_ORDER.thenBy { it }).forEach { word ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(word, Modifier.weight(1f), colors.onKey, fontSize = 17.sp)
                    TextButton(onClick = { changeWords("Removed") { it - word } }) { Text("Remove word") }
                }
            }
        } else if (status.isNotEmpty()) PageText(status)
        if (words == null || words.isNotEmpty()) Padded {
            if (!confirmClear) TextButton(onClick = { confirmClear = true }) { Text("Delete all words") }
            else {
                Text("Delete every saved word and its key?", color = colors.onKey)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("Delete saved words") {
                        confirmClear = false
                        if (hasWindowFocus()) try { dictionary.erase(); personal = emptySet(); status = "All words deleted"; TypingData.personalChanged(this@MainActivity) }
                        catch (_: Exception) { personal = null; status = "The words may not be deleted. Try again." }
                    }
                    TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
                }
            }
        }
    }

    @Composable private fun Topics(back: () -> Unit) = SettingsPage(Page.TOPICS.title, back) {
        PageText("Turn on subjects you write about. Their words are then suggested, can be swiped and are left alone.")
        val on = KeyboardSettings.choices.topics
        DomainDictionary.entries.forEach { topic ->
            SwitchRow(null, topic.label, "${topic.words.size} words", topic in on) { add ->
                KeyboardSettings.change { it.copy(topics = if (add) it.topics + topic else it.topics - topic) }
                TypingData.personalChanged(this@MainActivity)
            }
        }
    }
}
