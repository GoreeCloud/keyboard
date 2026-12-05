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
}
