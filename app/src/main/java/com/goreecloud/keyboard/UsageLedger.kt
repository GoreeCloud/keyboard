package com.goreecloud.keyboard

/** Deliberately closed vocabulary: no text, timestamps, app identity or arbitrary event payload. */
internal enum class UsageFeature { LAYOUT_SWITCH, CAPS_LOCK_CHANGE }
internal enum class UsageConsent { OFF, ON, INVALID }

internal data class UsageSnapshot(
    val enabled: Boolean = false,
    val layoutSwitches: Long = 0,
    val capsLockChanges: Long = 0,
    val storageError: Boolean = false,
)

internal interface UsageStorage {
    /** Independent consent record; counters alone never authorize collection. */
    fun readConsent(): UsageConsent
    fun writeConsent(enabled: Boolean): Boolean
    fun read(): Map<String, Any?>
    /** Replace the entire dedicated counter record; report durable write success. */
    fun replace(values: Map<String, Any>): Boolean
}

/** Single-process ledger with independent durable consent and counter records. */
internal class UsageLedger(private val storage: UsageStorage) {
    private var blocked = false
    private val keys = setOf("schema", "layout_switches", "caps_lock_changes")
    private fun error(): UsageSnapshot {
        blocked = true
        return UsageSnapshot(storageError = true)
    }

    private fun load(): UsageSnapshot {
        if (blocked) return UsageSnapshot(storageError = true)
        return try {
            val consent = storage.readConsent()
            val values = storage.read()
            if (consent == UsageConsent.OFF && values.isEmpty()) return UsageSnapshot()
            // Legacy/orphan counters, malformed consent and missing counts never enable collection.
            if (consent != UsageConsent.ON) return error()
            val layout = values["layout_switches"] as? Long
            val caps = values["caps_lock_changes"] as? Long
            if (values.keys != keys || values["schema"] != 1 ||
                layout == null || caps == null || layout < 0 || caps < 0) error()
            else UsageSnapshot(true, layout, caps)
        } catch (_: Exception) { error() }
    }

    private fun writeConsent(enabled: Boolean): Boolean =
        try { storage.writeConsent(enabled) } catch (_: Exception) { false }

    private fun writeCounts(state: UsageSnapshot): Boolean {
        val values = if (state.enabled) mapOf<String, Any>(
            "schema" to 1, "layout_switches" to state.layoutSwitches,
            "caps_lock_changes" to state.capsLockChanges,
        ) else emptyMap()
        return try { storage.replace(values) } catch (_: Exception) { false }
    }

    /** Revoke first; always attempt deletion even if the independent gate write fails.
     * A single failure cannot leave both prerequisites for collection intact.
     * If both writes fail, durable withdrawal cannot be guaranteed after process death.
     */
    private fun disable(): UsageSnapshot {
        blocked = true
        val revoked = writeConsent(false)
        val deleted = writeCounts(UsageSnapshot())
        if (!revoked || !deleted) return error()
        blocked = false
        return load()
    }

    private fun enableFresh(): UsageSnapshot {
        // Publish affirmative consent only after a clean counter record is durable.
        if (!writeCounts(UsageSnapshot(enabled = true)) || !writeConsent(true)) {
            disable()
            return error()
        }
        return load()
    }

    @Synchronized fun snapshot(): UsageSnapshot = load()

    @Synchronized fun setEnabled(enabled: Boolean): UsageSnapshot {
        if (!enabled) return disable()
        val current = load()
        if (current.storageError || current.enabled) return current
        return enableFresh()
    }

    @Synchronized fun clear(): UsageSnapshot {
        val current = load()
        val disabled = disable()
        if (disabled.storageError || !current.enabled) return disabled
        return enableFresh()
    }

    @Synchronized fun record(feature: UsageFeature, permitted: Boolean) {
        if (!permitted || blocked) return
        val current = load()
        if (!current.enabled) return
        val next = when (feature) {
            UsageFeature.LAYOUT_SWITCH -> current.copy(layoutSwitches = increment(current.layoutSwitches))
            UsageFeature.CAPS_LOCK_CHANGE -> current.copy(capsLockChanges = increment(current.capsLockChanges))
        }
        if (next != current && !writeCounts(next)) {
            // Stop immediately and try to durably revoke even when the counter store failed.
            disable()
            error()
        }
    }

    private fun increment(value: Long): Long = if (value == Long.MAX_VALUE) value else value + 1
}
