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

class MainActivity : ComponentActivity() {
    private val enabled = mutableStateOf(false)
    private val selected = mutableStateOf(false)
    private val analytics = mutableStateOf(UsageSnapshot())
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
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) refresh() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                        Text("Practice", style = MaterialTheme.typography.titleLarge)
                        var sample by remember { mutableStateOf("") }
                        OutlinedTextField(sample, { sample = it }, Modifier.fillMaxWidth(),
                            label = { Text("Type a sample") }, supportingText = { Text("Use test text only. Not saved by Keyboard.") })
                        TextButton(onClick = { sample = "" }) { Text("Clear sample") }
                        HorizontalDivider()
                        Text("Privacy", style = MaterialTheme.typography.titleLarge)
                        Text("This build has no network permission, learning, clipboard history, microphone access or raw typing telemetry.")
                        HorizontalDivider()
                        AnalyticsPanel(analytics.value,
                            onEnabled = { analytics.value = KeyboardAnalytics.ledger(this@MainActivity).setEnabled(it) },
                            onClear = { analytics.value = KeyboardAnalytics.ledger(this@MainActivity).clear() },
                            onRefresh = { analytics.value = KeyboardAnalytics.ledger(this@MainActivity).snapshot() })
                        HorizontalDivider()
                        Text("About", style = MaterialTheme.typography.titleLarge)
                        Text("$installedVersion · MIT\nEnglish (US) · Basic typing\nAdvanced features are not yet implemented.")
                    }
                }
            }
        }
    }
}
