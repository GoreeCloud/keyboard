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

class MainActivity : ComponentActivity() {
    private val clipboard by lazy { ClipboardStudio(this) { hasWindowFocus() && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) } }
    private val enabled = mutableStateOf(false)
    private val selected = mutableStateOf(false)
    private val analytics = mutableStateOf(UsageSnapshot())
    private val practice = mutableStateOf("")
    private val preview = mutableStateOf<PracticeSuggestionPreview.Result?>(null)
    private val practiceEngine by lazy { PracticeSuggestionPreview() }
    private fun clearPractice() {
        preview.value = null
        practice.value = ""
    }
    override fun onPause() {
        clearPractice()
        clipboard.close()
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
        if (hasFocus) refresh() else { preview.value = null; clipboard.close() }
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
                            practice.value = it
                        }, Modifier.fillMaxWidth(),
                            label = { Text("Type a sample") }, supportingText = { Text("Use test text only. Cleared when leaving this screen.") })
                        TextButton(onClick = { clearPractice() }) { Text("Clear sample") }
                        Text("Rhythm Lab", style = MaterialTheme.typography.titleMedium)
                        Text("Preview offline English word completions and possible corrections. Enter one test word (1–24 ASCII letters), then request a preview. Nothing is automatically replaced or learned.")
                        OutlinedButton(onClick = {
                            preview.value = practiceEngine.request(practice.value, explicitlyRequested = true)
                        }, enabled = practice.value.isNotEmpty()) {
                            Text("Preview word suggestions")
                        }
                        preview.value?.let { result ->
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
                        Text("This build has no network permission, automatic clipboard history, learning, microphone access or raw typing telemetry.")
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
