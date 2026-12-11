package com.goreecloud.keyboard

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.goreecloud.keyboard.clipboard.ClipboardStudio
import com.goreecloud.keyboard.typing.PracticeSuggestionPreview
import com.goreecloud.keyboard.typing.SuggestionKind
import com.goreecloud.keyboard.typing.DictionaryCatalog
import com.goreecloud.keyboard.typing.DomainDictionary
import com.goreecloud.keyboard.typing.PersonalDictionaryStore
import com.goreecloud.keyboard.typing.SuggestionEngine
import com.goreecloud.keyboard.typing.OnlineDictionaryPanel
import com.goreecloud.keyboard.typing.DictionaryPackStudio
import com.goreecloud.keyboard.typing.PackCollectionCodec

class MainActivity : ComponentActivity() {
    private val clipboard by lazy { ClipboardStudio(this) { hasWindowFocus() && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) } }
    private val onlineDictionary by lazy {
        OnlineDictionaryPanel(this) {
            hasWindowFocus() && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
    }
    private val enabled = mutableStateOf(false)
    private val selected = mutableStateOf(false)
    private val analytics = mutableStateOf(UsageSnapshot())
    private val practice = mutableStateOf("")
    private val preview = mutableStateOf<PracticeSuggestionPreview.Result?>(null)
    private val packStudio by lazy {
        DictionaryPackStudio(this, { hasWindowFocus() && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) }) {
            preview.value = null
            addCandidate = null
        }
    }
    private val dictionaryStore by lazy { PersonalDictionaryStore(this) }
    private var personal by mutableStateOf<Set<String>>(emptySet())
    private var domains by mutableStateOf(setOf(DomainDictionary.ENCYCLOPEDIA, DomainDictionary.HOMELAB, DomainDictionary.TECHNOLOGY))
    private var dictionaryStatus by mutableStateOf("")
    private var dictionaryReady by mutableStateOf(false)
    private var addCandidate by mutableStateOf<String?>(null)
    private var confirmWordClear by mutableStateOf(false)
    private fun dictionaryOpen() {
        if (!hasWindowFocus()) return
        try {
            personal = dictionaryStore.load()
            dictionaryReady = true
            dictionaryStatus = ""
        } catch (_: Exception) {
            personal = emptySet()
            dictionaryReady = false
            dictionaryStatus = "Personal dictionary unavailable; no data overwritten."
        }
    }
    private fun dictionaryChange(change: (Set<String>) -> Set<String>?) {
        if (!dictionaryReady || !hasWindowFocus()) return
        try {
            val latest = dictionaryStore.load()
            val next = change(latest)
            if (next == null) { dictionaryStatus = "Word not saved: invalid or dictionary full."; return }
            dictionaryStore.save(next)
            personal = next
            dictionaryStatus = "Personal dictionary saved locally"
            preview.value = null
        } catch (_: Exception) {
            personal = emptySet()
            dictionaryReady = false
            dictionaryStatus = "Personal dictionary unavailable; reopen to verify."
        }
    }
    private fun clearPractice() {
        preview.value = null
        practice.value = ""
        addCandidate = null
        confirmWordClear = false
        personal = emptySet()
        dictionaryReady = false
        dictionaryStatus = ""
    }
    override fun onPause() {
        clearPractice()
        clipboard.close()
        onlineDictionary.close()
        packStudio.close()
        super.onPause()
    }
    private val component get() = ComponentName(this, KeyboardService::class.java)
    private fun refresh() {
        analytics.value = KeyboardAnalytics.ledger(this).snapshot()
        val manager = getSystemService(InputMethodManager::class.java)
        enabled.value = manager.enabledInputMethodList.any {
            ComponentName(it.packageName, it.serviceName) == component
        }
        selected.value = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.let(ComponentName::unflattenFromString) == component
    }
    override fun onResume() { super.onResume(); refresh() }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) refresh() else { clearPractice(); clipboard.close(); onlineDictionary.close(); packStudio.close() }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        analytics.value = KeyboardAnalytics.ledger(this).snapshot()
        @Suppress("DEPRECATION")
        val installedVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "Unknown version"
        setContent {
            KeyboardTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("Keyboard", style = MaterialTheme.typography.headlineMedium)
                        Text("GoreeCloud · Development build", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider()
                        Text("Setup", style = MaterialTheme.typography.titleLarge)
                        Text(if (enabled.value) "Keyboard enabled" else "Enable Keyboard in Android settings.")
                        Button(onClick = { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }) {
                            Text(if (enabled.value) "Open keyboard settings" else "Enable keyboard")
                        }
                        Text(if (selected.value) "Keyboard is the active input method." else "Choose Keyboard as your input method.")
                        OutlinedButton(enabled = enabled.value,
                            onClick = { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }) {
                            Text("Choose keyboard")
                        }
                        HorizontalDivider()
                        clipboard.Panel()
                        HorizontalDivider()
                        Text("Practice", style = MaterialTheme.typography.titleLarge)
                        OutlinedTextField(practice.value, {
                            preview.value = null
                            addCandidate = null
                            practice.value = it
                        }, Modifier.fillMaxWidth(),
                            label = { Text("Type a sample") }, supportingText = { Text("Use test text only. Cleared when leaving this screen.") })
                        TextButton(onClick = { clearPractice() }) { Text("Clear sample") }
                        Text("Rhythm Lab", style = MaterialTheme.typography.titleMedium)
                        Text("Preview offline English word completions and possible corrections. Enter one test word (1–24 ASCII letters), then request a preview. Nothing is automatically replaced or learned.")
                        OutlinedButton(onClick = {
                            addCandidate = null
                            preview.value = PracticeSuggestionPreview(SuggestionEngine(
                                PackCollectionCodec.vocabulary(domains, if (dictionaryReady) personal else emptySet(), packStudio.activePacks),
                                prefixOnly = (if (dictionaryReady) personal else emptySet()) + packStudio.activePacks.flatMap { it.words }
                            )).request(practice.value, explicitlyRequested = true)
                        }, enabled = practice.value.isNotEmpty()) {
                            Text("Preview word suggestions")
                        }
                        Text("Built-in offline dictionaries", style = MaterialTheme.typography.titleMedium)
                        Text("Curated starter terms, not a downloaded Wikipedia corpus. Choose topics for the practice suggestions.")
                        DomainDictionary.entries.forEach { domain ->
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Checkbox(checked = domain in domains, onCheckedChange = {
                                    domains = if (it) domains + domain else domains - domain
                                    preview.value = null
                                    addCandidate = null
                                })
                                Text(domain.label)
                            }
                        }
                        packStudio.Panel()
                        onlineDictionary.Panel()
                        Text("Personal dictionary", style = MaterialTheme.typography.titleMedium)
                        Text("Explicitly saved words only. No automatic learning or sync.")
                        if (!dictionaryReady) OutlinedButton(onClick = { dictionaryOpen() }) { Text("Open personal dictionary") }
                        else {
                            Text("${personal.size} saved words")
                            personal.sorted().forEach { word ->
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Text(word, Modifier.weight(1f))
                                    TextButton(onClick = { dictionaryChange { it - word } }) { Text("Remove word") }
                                }
                            }
                        }
                        TextButton(onClick = { confirmWordClear = true }) { Text("Clear personal dictionary") }
                        if (confirmWordClear) {
                            Text("Delete every saved personal word and its local key?")
                            TextButton(onClick = {
                                confirmWordClear = false
                                if (hasWindowFocus()) try {
                                    dictionaryStore.erase(); personal = emptySet(); preview.value = null
                                    addCandidate = null; dictionaryReady = true; dictionaryStatus = "Personal dictionary cleared"
                                } catch (_: Exception) {
                                    personal = emptySet(); dictionaryReady = false; dictionaryStatus = "Clear not verified"
                                }
                            }) { Text("Delete saved words") }
                            TextButton(onClick = { confirmWordClear = false }) { Text("Cancel") }
                        }
                        if (dictionaryStatus.isNotEmpty()) Text(dictionaryStatus)
                        preview.value?.let { result ->
                            val word = DictionaryCatalog.normalize(practice.value)
                            if (word != null && result.status != PracticeSuggestionPreview.Status.INVALID_SAMPLE) {
                                Text("Suggestion toolbar preview", style = MaterialTheme.typography.titleSmall)
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Text(word, Modifier.weight(1f))
                                    TextButton(onClick = {
                                        if (!dictionaryReady) dictionaryOpen()
                                        if (dictionaryReady) addCandidate = word
                                    }, enabled = word !in personal) { Text("+ Add word") }
                                }
                                if (addCandidate == word) {
                                    Text("Save this word locally? Do not save passwords or codes.")
                                    TextButton(onClick = {
                                        if (DictionaryCatalog.normalize(practice.value) == word && addCandidate == word)
                                            dictionaryChange { DictionaryCatalog.add(it, word) }
                                        addCandidate = null
                                    }) { Text("Confirm add word") }
                                    TextButton(onClick = { addCandidate = null }) { Text("Cancel") }
                                }
                            }
                            when (result.status) {
                                PracticeSuggestionPreview.Status.NOT_REQUESTED -> Unit
                                PracticeSuggestionPreview.Status.INVALID_SAMPLE ->
                                    Text("Use one word containing only English letters, up to 24 characters.")
                                PracticeSuggestionPreview.Status.NO_MATCHES ->
                                    Text("No matches in the current small English seed vocabulary.")
                                PracticeSuggestionPreview.Status.READY ->
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        result.suggestions.forEach { suggestion ->
                                            Text(suggestion.word, style = MaterialTheme.typography.titleSmall)
                                            Text(if (suggestion.kind == SuggestionKind.COMPLETION) "Completion preview" else "Possible correction",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                            }
                        }
                        HorizontalDivider()
                        Text("Privacy", style = MaterialTheme.typography.titleLarge)
                        Text("This build has no network permission, automatic clipboard history, automatic learning, microphone access or raw typing telemetry. Optional confirmed online dictionary lookups open an external browser or reference app.")
                        HorizontalDivider()
                        AnalyticsPanel(analytics.value,
                            onEnabled = { analytics.value = KeyboardAnalytics.ledger(this@MainActivity).setEnabled(it) },
                            onClear = { analytics.value = KeyboardAnalytics.ledger(this@MainActivity).clear() },
                            onRefresh = { analytics.value = KeyboardAnalytics.ledger(this@MainActivity).snapshot() })
                        HorizontalDivider()
                        Text("About", style = MaterialTheme.typography.titleLarge)
                        Text("$installedVersion · MIT\nEnglish (US) · Basic typing and Rhythm Lab preview\nLive suggestions and advanced features are not yet implemented.")
                    }
                }
            }
        }
    }
}
