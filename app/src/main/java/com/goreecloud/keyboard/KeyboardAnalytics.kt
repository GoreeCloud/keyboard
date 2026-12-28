package com.goreecloud.keyboard

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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

@Composable internal fun AnalyticsPanel(snapshot: UsageSnapshot, onEnabled: (Boolean) -> Unit, onClear: () -> Unit) {
    PageHeading("Counts on this phone")
    if (snapshot.storageError) PageText("The counts cannot be read, so nothing is counted. Delete them to start again.")
    else SwitchRow(null, "Count how often I change layouts", "Only totals, never text, apps or times. Nothing leaves this phone.", snapshot.enabled, onEnabled)
    if (snapshot.enabled && !snapshot.storageError)
        PageText("Letters and symbols switched: ${snapshot.layoutSwitches}. Capitals locked: ${snapshot.capsLockChanges}.")
    if (snapshot.enabled || snapshot.storageError) SoftButton("Delete counts", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), onClick = onClear)
    if (snapshot.enabled) PageText("Turning this off also deletes the counts.")
}
