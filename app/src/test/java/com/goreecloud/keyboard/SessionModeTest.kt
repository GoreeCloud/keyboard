package com.goreecloud.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Test

class SessionModeTest {
    private fun session(generation: Long = 7, type: Int = InputType.TYPE_CLASS_TEXT,
        options: Int = 0, active: Boolean = true, analytics: Boolean = true) =
        Session(generation, EditorPolicy.from(type, options), active, analytics)

    @Test fun staleAndInactiveCallbacksCannotMutateCurrentSession() {
        val s = session()
        assertNull(s.changeMode(6, SessionModeAction.CAPS_LOCK))
        assertNull(s.changeMode(8, SessionModeAction.SYMBOLS))
        assertNull(session(active = false).changeMode(7, SessionModeAction.SHIFT))
        assertNull(s.characterFor(6, s.mode, 'a'))
    }

    @Test fun serviceModeIsStableAcrossRenderingAndResetsAtNewSession() {
        val s = session()
        val locked = requireNotNull(s.changeMode(7, SessionModeAction.CAPS_LOCK))
        assertEquals(UsageFeature.CAPS_LOCK_CHANGE, locked.usage)
        val rerender = locked.session.copy()
        assertEquals("A", rerender.characterFor(7, rerender.mode, 'a'))
        assertEquals(rerender.mode, rerender.changeMode(7, SessionModeAction.CHARACTER_COMMITTED)?.session?.mode)
        val next = session(generation = 8)
        assertEquals(LetterCase.LOWER, next.mode.letterCase)
        assertNull(next.characterFor(7, rerender.mode, 'a'))
    }

    @Test fun delayedCharacterFromPreviousModeIsRejected() {
        val s = session()
        val shifted = requireNotNull(s.changeMode(7, SessionModeAction.SHIFT)).session
        assertNull(shifted.characterFor(7, s.mode, 'a'))
        assertEquals("A", shifted.characterFor(7, shifted.mode, 'a'))
        val committed = requireNotNull(shifted.changeMode(7, SessionModeAction.CHARACTER_COMMITTED))
        assertEquals(s.mode, committed.session.mode)
        assertNull(committed.usage)
        assertNull(committed.session.characterFor(7, shifted.mode, 'b'))
    }

    @Test fun privateEditorCanTypeButNeverProducesUsageEvents() {
        val privateEditor = session(options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        val locked = requireNotNull(privateEditor.changeMode(7, SessionModeAction.CAPS_LOCK))
        assertNull(locked.usage)
        assertEquals("A", locked.session.characterFor(7, locked.session.mode, 'a'))
        assertNull(locked.session.changeMode(7, SessionModeAction.SYMBOLS)?.usage)
    }

    @Test fun nonTextEditorsRejectAlphabeticModeChanges() {
        val numeric = session(type = InputType.TYPE_CLASS_NUMBER)
        assertNull(numeric.changeMode(7, SessionModeAction.CAPS_LOCK))
        assertNull(numeric.characterFor(7, numeric.mode, 'a'))
    }

    @Test fun analyticsDisabledOrIneligibleDoesNotPreventModeTransitions() {
        val s = session(analytics = false)
        val symbols = requireNotNull(s.changeMode(7, SessionModeAction.SYMBOLS))
        assertTrue(symbols.session.mode.symbols)
        assertNull(symbols.usage)
        assertEquals("1", symbols.session.characterFor(7, symbols.session.mode, '1'))
    }
}
