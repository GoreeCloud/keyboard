package com.goreecloud.keyboard

import org.junit.Assert.*
import org.junit.Test

class UsageLedgerTest {
    private class Memory : UsageStorage {
        var values: Map<String, Any?> = emptyMap()
        var writes = 0
        var reads = 0
        var fail = false
        var failConsent = false
        var consent = UsageConsent.OFF
        var consentWrites = 0
        override fun readConsent() = consent
        override fun writeConsent(enabled: Boolean): Boolean {
            consentWrites++
            if (failConsent) return false
            consent = if (enabled) UsageConsent.ON else UsageConsent.OFF
            return true
        }
        override fun read(): Map<String, Any?> { reads++; return values }
        override fun replace(values: Map<String, Any>): Boolean {
            writes++
            if (fail) return false
            this.values = values.toMap()
            return true
        }
    }

    @Test fun absentConsentDoesNotWriteOrBackfill() {
        val store = Memory(); val ledger = UsageLedger(store)
        repeat(5) { ledger.record(UsageFeature.LAYOUT_SWITCH, true) }
        assertEquals(0, store.writes)
        assertEquals(0, store.consentWrites)
        assertFalse(ledger.snapshot().enabled)
        assertEquals(0L, ledger.setEnabled(true).layoutSwitches)
    }
    @Test fun typedCountersPersistAndPrivateEventsNeverReadOrWrite() {
        val store = Memory(); val ledger = UsageLedger(store)
        ledger.setEnabled(true)
        val reads = store.reads; val writes = store.writes
        ledger.record(UsageFeature.CAPS_LOCK_CHANGE, false)
        assertEquals(reads, store.reads); assertEquals(writes, store.writes)
        ledger.record(UsageFeature.CAPS_LOCK_CHANGE, true)
        ledger.record(UsageFeature.LAYOUT_SWITCH, true)
        assertEquals(UsageSnapshot(true, 1, 1), UsageLedger(store).snapshot())
        assertEquals(setOf("schema", "layout_switches", "caps_lock_changes"), store.values.keys)
    }
    @Test fun disableClearsAndPreventsFurtherWrites() {
        val store = Memory(); val ledger = UsageLedger(store)
        ledger.setEnabled(true); ledger.record(UsageFeature.LAYOUT_SWITCH, true)
        assertFalse(ledger.setEnabled(false).enabled)
        assertTrue(store.values.isEmpty())
        val writes = store.writes
        UsageLedger(store).record(UsageFeature.LAYOUT_SWITCH, true)
        assertEquals(writes, store.writes)
    }
    @Test fun clearPreservesValidConsentButNotCounts() {
        val store = Memory(); val ledger = UsageLedger(store)
        ledger.setEnabled(true); ledger.record(UsageFeature.CAPS_LOCK_CHANGE, true)
        assertEquals(UsageSnapshot(enabled = true), ledger.clear())
    }
    @Test fun unexpectedOrMalformedStateFailsClosedUntilCleared() {
        val store = Memory()
        store.values = mapOf<String, Any?>("schema" to 1, "layout_switches" to -1L, "caps_lock_changes" to 0L)
        val ledger = UsageLedger(store)
        assertTrue(ledger.snapshot().storageError)
        ledger.record(UsageFeature.LAYOUT_SWITCH, true)
        assertTrue(ledger.setEnabled(true).storageError)
        assertEquals(0, store.writes)
        assertFalse(ledger.clear().storageError)
        assertTrue(ledger.setEnabled(true).enabled)
    }
    @Test fun failedWriteBlocksCollectionUntilExplicitRecovery() {
        val store = Memory(); val ledger = UsageLedger(store)
        ledger.setEnabled(true); store.fail = true
        assertTrue(ledger.setEnabled(false).storageError)
        val writes = store.writes
        ledger.record(UsageFeature.LAYOUT_SWITCH, true)
        assertEquals(writes, store.writes)
        assertTrue(ledger.setEnabled(true).storageError)
        store.fail = false
        assertFalse(ledger.setEnabled(false).storageError)
        assertTrue(store.values.isEmpty())
    }
    @Test fun countSaturatesWithoutOverflowOrExtraWrite() {
        val store = Memory()
        store.consent = UsageConsent.ON
        store.values = mapOf<String, Any?>("schema" to 1, "layout_switches" to Long.MAX_VALUE, "caps_lock_changes" to 0L)
        val ledger = UsageLedger(store)
        ledger.record(UsageFeature.LAYOUT_SWITCH, true)
        assertEquals(Long.MAX_VALUE, ledger.snapshot().layoutSwitches)
        assertEquals(0, store.writes)
    }
    @Test fun unknownKeysAndSchemaAreNotAccepted() {
        for (values in listOf(
            mapOf<String, Any?>("schema" to 2, "layout_switches" to 0L, "caps_lock_changes" to 0L),
            mapOf<String, Any?>("schema" to 1, "layout_switches" to 0L, "caps_lock_changes" to 0L, "extra" to "unexpected"),
            mapOf<String, Any?>("schema" to 1, "layout_switches" to "1", "caps_lock_changes" to 0L)
        )) {
            val store = Memory(); store.consent = UsageConsent.ON; store.values = values
            assertTrue(UsageLedger(store).snapshot().storageError)
        }
    }

    @Test fun failedDeletionCannotRestoreConsentAfterRestart() {
        val store = Memory(); val ledger = UsageLedger(store)
        ledger.setEnabled(true); ledger.record(UsageFeature.LAYOUT_SWITCH, true)
        store.fail = true
        assertTrue(ledger.setEnabled(false).storageError)
        assertEquals(UsageConsent.OFF, store.consent)
        val writes = store.writes
        val restarted = UsageLedger(store)
        assertTrue(restarted.snapshot().storageError)
        restarted.record(UsageFeature.LAYOUT_SWITCH, true)
        assertEquals(writes, store.writes)
        store.fail = false
        assertFalse(restarted.clear().enabled)
        assertTrue(store.values.isEmpty())
    }

    @Test fun failedConsentRevocationWithSuccessfulDeletionCannotRestoreCollection() {
        val store = Memory(); val ledger = UsageLedger(store)
        ledger.setEnabled(true)
        store.failConsent = true
        assertTrue(ledger.setEnabled(false).storageError)
        assertTrue(store.values.isEmpty())
        assertTrue(UsageLedger(store).snapshot().storageError)
    }

    @Test fun legacyCountersNeverImplyConsent() {
        val store = Memory()
        store.values = mapOf("schema" to 1, "layout_switches" to 8L, "caps_lock_changes" to 2L)
        val ledger = UsageLedger(store)
        assertTrue(ledger.snapshot().storageError)
        assertTrue(ledger.setEnabled(true).storageError)
        assertEquals(0, store.writes)
        assertFalse(ledger.clear().enabled)
        assertEquals(UsageSnapshot(enabled = true), ledger.setEnabled(true))
    }

    @Test fun failedGrantLeavesNoActiveConsentOrCounts() {
        val store = Memory(); store.failConsent = true
        val ledger = UsageLedger(store)
        assertTrue(ledger.setEnabled(true).storageError)
        assertTrue(store.values.isEmpty())
        assertFalse(UsageLedger(store).snapshot().enabled)
    }

    @Test fun malformedConsentCannotAuthorizeValidCounts() {
        val store = Memory(); val ledger = UsageLedger(store)
        ledger.setEnabled(true)
        store.consent = UsageConsent.INVALID
        assertTrue(UsageLedger(store).snapshot().storageError)
    }

    @Test fun failedCounterUpdateRevokesConsentAndStopsAfterRestart() {
        val store = Memory(); val ledger = UsageLedger(store)
        ledger.setEnabled(true)
        store.fail = true
        ledger.record(UsageFeature.LAYOUT_SWITCH, true)
        assertTrue(ledger.snapshot().storageError)
        assertEquals(UsageConsent.OFF, store.consent)
        assertTrue(UsageLedger(store).snapshot().storageError)
    }

    @Test fun simultaneousWriteFailureReportsUnverifiedWithdrawal() {
        val store = Memory(); val ledger = UsageLedger(store)
        ledger.setEnabled(true)
        store.fail = true; store.failConsent = true
        assertTrue(ledger.setEnabled(false).storageError)
        val writes = store.writes
        ledger.record(UsageFeature.LAYOUT_SWITCH, true)
        assertEquals(writes, store.writes)
        // Both persistent writes failed: only in-process blocking is proven.
        assertTrue(UsageLedger(store).snapshot().enabled)
    }
}
