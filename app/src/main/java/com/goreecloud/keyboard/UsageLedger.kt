package com.goreecloud.keyboard

/** Deliberately closed vocabulary: no text, timestamps, app identity or arbitrary event payload. */
internal enum class UsageFeature { LAYOUT_SWITCH, CAPS_LOCK_CHANGE }

internal data class UsageSnapshot(
    val enabled: Boolean = false,
    val layoutSwitches: Long = 0,
    val capsLockChanges: Long = 0,
    val storageError: Boolean = false,
)

internal interface UsageStorage {
    fun read(): Map<String, Any?>
    /** Replace the entire dedicated record; report durable write success. */
    fun replace(values: Map<String, Any>): Boolean
}

/** Single-process, fail-closed ledger. No writes for denied or private events. */
internal class UsageLedger(private val storage: UsageStorage) {
    private var blocked = false
    private val keys = setOf("schema", "layout_switches", "caps_lock_changes")

    private fun load(): UsageSnapshot {
        if (blocked) return UsageSnapshot(storageError = true)
        return try {
            val values = storage.read()
            if (values.isEmpty()) return UsageSnapshot()
            val layout = values["layout_switches"] as? Long
            val caps = values["caps_lock_changes"] as? Long
            if (values.keys != keys || values["schema"] != 1 ||
                layout == null || caps == null || layout < 0 || caps < 0) {
                blocked = true
                UsageSnapshot(storageError = true)
            } else UsageSnapshot(true, layout, caps)
        } catch (_: Exception) {
            blocked = true
            UsageSnapshot(storageError = true)
        }
    }

    private fun save(state: UsageSnapshot): UsageSnapshot {
        val values = if (state.enabled) mapOf<String, Any>(
            "schema" to 1, "layout_switches" to state.layoutSwitches,
            "caps_lock_changes" to state.capsLockChanges,
        ) else emptyMap()
        val success = try { storage.replace(values) } catch (_: Exception) { false }
        blocked = !success
        return if (success) state else UsageSnapshot(storageError = true)
    }

    @Synchronized fun snapshot(): UsageSnapshot = load()

    // Consent can only be granted via the explicit settings action.
    @Synchronized fun setEnabled(enabled: Boolean): UsageSnapshot {
        if (!enabled) return save(UsageSnapshot())
        val current = load()
        if (current.storageError || current.enabled) return current
        return save(UsageSnapshot(enabled = true))
    }

    @Synchronized fun clear(): UsageSnapshot {
        val current = load()
        return save(UsageSnapshot(enabled = current.enabled && !current.storageError))
    }

    @Synchronized fun record(feature: UsageFeature, permitted: Boolean) {
        if (!permitted || blocked) return
        val current = load()
        if (!current.enabled) return
        val next = when (feature) {
            UsageFeature.LAYOUT_SWITCH -> current.copy(layoutSwitches = increment(current.layoutSwitches))
            UsageFeature.CAPS_LOCK_CHANGE -> current.copy(capsLockChanges = increment(current.capsLockChanges))
        }
        if (next != current) save(next)
    }

    private fun increment(value: Long): Long = if (value == Long.MAX_VALUE) value else value + 1
}
