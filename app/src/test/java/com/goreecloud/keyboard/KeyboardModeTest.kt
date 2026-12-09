package com.goreecloud.keyboard

import org.junit.Assert.*
import org.junit.Test

class KeyboardModeTest {
    @Test fun initialModeIsLowercase() {
        val m = KeyboardMode()
        assertFalse(m.symbols)
        assertFalse(m.uppercase)
        assertEquals("Shift", m.shiftLabel)
        assertEquals("a", m.character('a'))
    }
    @Test fun shiftIsOneShot() {
        val m = KeyboardMode().toggleShift()
        assertEquals("Shift on", m.shiftLabel)
        assertEquals("A", m.character('a'))
        assertEquals(KeyboardMode(), m.afterCharacter())
    }
    @Test fun secondShiftCancelsShift() {
        assertEquals(KeyboardMode(), KeyboardMode().toggleShift().toggleShift())
    }
    @Test fun longPressLocksUntilExplicitCancellation() {
        val m = KeyboardMode().toggleCapsLock()
        assertEquals("Caps lock on", m.shiftLabel)
        assertEquals("A", m.character('a'))
        assertEquals(m, m.afterCharacter())
        assertEquals("B", m.afterCharacter().character('b'))
        assertEquals(KeyboardMode(), m.toggleCapsLock())
        assertEquals(KeyboardMode(), m.toggleShift())
    }
    @Test fun longPressWhileShiftedLocks() {
        assertEquals(LetterCase.CAPS_LOCK, KeyboardMode().toggleShift().toggleCapsLock().letterCase)
    }
    @Test fun symbolsClearUppercaseAndCannotActivateShift() {
        for (m in listOf(KeyboardMode(), KeyboardMode().toggleShift(), KeyboardMode().toggleCapsLock())) {
            val symbols = m.toggleSymbols()
            assertTrue(symbols.symbols)
            assertFalse(symbols.uppercase)
            assertEquals(LetterCase.LOWER, symbols.letterCase)
            assertEquals("1", symbols.character('1'))
            assertEquals(symbols, symbols.toggleShift())
            assertEquals(symbols, symbols.toggleCapsLock())
            assertEquals(symbols, symbols.afterCharacter())
            assertEquals(KeyboardMode(), symbols.toggleSymbols())
        }
    }
    @Test fun freshSessionDoesNotInheritPreviousCapsLock() {
        val previous = KeyboardMode().toggleCapsLock()
        assertTrue(previous.uppercase)
        assertFalse(KeyboardMode().uppercase)
    }

    @Test fun explicitCapsLockTransitionsCountOnceInBothDirections() {
        val lock = KeyboardMode().transition(ExplicitModeAction.CAPS_LOCK)
        assertEquals(LetterCase.CAPS_LOCK, lock.mode.letterCase)
        assertEquals(UsageFeature.CAPS_LOCK_CHANGE, lock.usage)
        val unlock = lock.mode.transition(ExplicitModeAction.CAPS_LOCK)
        assertEquals(KeyboardMode(), unlock.mode)
        assertEquals(UsageFeature.CAPS_LOCK_CHANGE, unlock.usage)
    }
    @Test fun symbolTransitionsNeverAlsoCountAutomaticCapsReset() {
        val locked = KeyboardMode().toggleCapsLock()
        val symbols = locked.transition(ExplicitModeAction.SYMBOLS)
        assertTrue(symbols.mode.symbols)
        assertEquals(LetterCase.LOWER, symbols.mode.letterCase)
        assertEquals(UsageFeature.LAYOUT_SWITCH, symbols.usage)
        val back = symbols.mode.transition(ExplicitModeAction.SYMBOLS)
        assertEquals(KeyboardMode(), back.mode)
        assertEquals(UsageFeature.LAYOUT_SWITCH, back.usage)
    }
    @Test fun capsActionInSymbolModeDoesNotCount() {
        val symbols = KeyboardMode(symbols = true)
        assertEquals(ModeTransition(symbols, null), symbols.transition(ExplicitModeAction.CAPS_LOCK))
    }
    @Test fun deniedEditorAndDisabledConsentStillDoNotRecordModeEvents() {
        val events = mutableMapOf<String, Any?>()
        val storage = object : UsageStorage {
            private var consent = UsageConsent.OFF
            override fun readConsent() = consent
            override fun writeConsent(enabled: Boolean): Boolean {
                consent = if (enabled) UsageConsent.ON else UsageConsent.OFF
                return true
            }
            override fun read(): Map<String, Any?> = events.toMap()
            override fun replace(values: Map<String, Any>): Boolean {
                events.clear(); events.putAll(values); return true
            }
        }
        val ledger = UsageLedger(storage)
        val usage = requireNotNull(KeyboardMode().transition(ExplicitModeAction.CAPS_LOCK).usage)
        ledger.record(usage, permitted = true)
        assertTrue(events.isEmpty())
        ledger.setEnabled(true)
        ledger.record(usage, permitted = false)
        assertEquals(0L, ledger.snapshot().capsLockChanges)
        ledger.record(usage, permitted = true)
        assertEquals(1L, ledger.snapshot().capsLockChanges)
    }
}
