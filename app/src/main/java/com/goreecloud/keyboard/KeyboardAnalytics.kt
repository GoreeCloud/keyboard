package com.goreecloud.keyboard

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Activity and IME share one process and one private, backup-excluded store. */
internal object KeyboardAnalytics {
    private var instance: UsageLedger? = null
    @Synchronized fun ledger(context: Context): UsageLedger {
        return instance ?: UsageLedger(object : UsageStorage {
            private val prefs: SharedPreferences by lazy {
                context.applicationContext.getSharedPreferences("keyboard_local_usage_v1", Context.MODE_PRIVATE)
            }
            private val consent: SharedPreferences by lazy {
                context.applicationContext.getSharedPreferences("keyboard_local_usage_consent_v1", Context.MODE_PRIVATE)
            }
            override fun readConsent(): UsageConsent {
                val values = consent.all
                return when {
                    values.isEmpty() -> UsageConsent.OFF
                    values.keys == setOf("schema", "enabled") && values["schema"] == 1 &&
                        values["enabled"] == true -> UsageConsent.ON
                    else -> UsageConsent.INVALID
                }
            }
            override fun writeConsent(enabled: Boolean): Boolean {
                val editor = consent.edit().clear()
                if (enabled) editor.putInt("schema", 1).putBoolean("enabled", true)
                return editor.commit()
            }
            override fun read(): Map<String, Any?> = prefs.all.toMap()
            override fun replace(values: Map<String, Any>): Boolean {
                val editor = prefs.edit().clear()
                for ((key, value) in values) when (value) {
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    else -> return false
                }
                // These are infrequent explicit mode/settings actions, never keystrokes.
                // Use commit to acknowledge durable consent and deletion.
                return editor.commit()
            }
        }).also { instance = it }
    }
}

@Composable internal fun AnalyticsPanel(
    snapshot: UsageSnapshot,
    onEnabled: (Boolean) -> Unit,
    onClear: () -> Unit,
    onRefresh: () -> Unit,
) {
    Text("Analytics", style = MaterialTheme.typography.titleLarge)
    Text("Optional, on-device feature counts. Off by default. No text, app names, advertising, tracking or network transfer. Turning off analytics clears all counts.")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Enable local analytics", Modifier.weight(1f))
        Switch(checked = snapshot.enabled, onCheckedChange = onEnabled,
            enabled = !snapshot.storageError,
            modifier = Modifier.semantics { contentDescription = "Enable local analytics" })
    }
    if (snapshot.storageError) {
        Text("Analytics blocked. Consent or stored counts could not be verified. Clear analytics data to retry; deletion is not confirmed until storage succeeds.",
            color = MaterialTheme.colorScheme.error)
    } else if (snapshot.enabled) {
        Text("Since enabling or clearing counts", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Layout switches: ${snapshot.layoutSwitches}")
        Text("Explicit Caps Lock toggles: ${snapshot.capsLockChanges}")
        TextButton(onClick = onRefresh) { Text("Refresh counts") }
    } else {
        Text("Analytics off. No feature usage is recorded.")
    }
    OutlinedButton(onClick = onClear, enabled = snapshot.enabled || snapshot.storageError) {
        Text("Clear analytics data")
    }
    Text("Autocorrect, AI and swipe counters are not available in this build.",
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
