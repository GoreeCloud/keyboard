package com.goreecloud.keyboard

import android.text.InputType as T
import android.view.inputmethod.EditorInfo as E
import org.junit.Assert.*
import org.junit.Test

class EditorPolicyTest {
    @Test fun textPasswordVariantsArePrivate() {
        listOf(T.TYPE_TEXT_VARIATION_PASSWORD, T.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            T.TYPE_TEXT_VARIATION_WEB_PASSWORD).forEach {
            val p = EditorPolicy.from(T.TYPE_CLASS_TEXT or it, 0)
            assertTrue(p.privateField); assertEquals(Layout.TEXT, p.layout)
        }
    }
    @Test fun numericPasswordIsPrivate() {
        val p = EditorPolicy.from(T.TYPE_CLASS_NUMBER or T.TYPE_NUMBER_VARIATION_PASSWORD, 0)
        assertTrue(p.privateField); assertEquals(Layout.NUMBER, p.layout)
    }
    @Test fun noLearningFlagIsPrivate() {
        assertTrue(EditorPolicy.from(T.TYPE_CLASS_TEXT, E.IME_FLAG_NO_PERSONALIZED_LEARNING).privateField)
        assertFalse(EditorPolicy.from(T.TYPE_CLASS_TEXT, 0).privateField)
    }
    @Test fun explicitPasteKeepsPrivacyAndRequiresEditorOptIn() {
        val token = "com.goreecloud.keyboard.EXPLICIT_PASTE_V1"
        val privateText = T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        val p = EditorPolicy.from(privateText, E.IME_FLAG_NO_PERSONALIZED_LEARNING, privateImeOptions = token)
        assertTrue(p.privateField); assertTrue(p.explicitPaste); assertFalse(p.allowsUsageAnalytics(privateText))
        assertFalse(EditorPolicy.from(privateText, E.IME_FLAG_NO_PERSONALIZED_LEARNING).explicitPaste)
        assertFalse(EditorPolicy.from(privateText, 0, privateImeOptions = token).explicitPaste)
        assertFalse(EditorPolicy.from(T.TYPE_CLASS_NUMBER, E.IME_FLAG_NO_PERSONALIZED_LEARNING, privateImeOptions = token).explicitPaste)
        assertFalse(EditorPolicy.from(privateText, E.IME_FLAG_NO_PERSONALIZED_LEARNING, privateImeOptions = token + "OTHER").explicitPaste)
    }
    @Test fun unknownEditorFailsClosed() {
        val p = EditorPolicy.from(T.TYPE_NULL, 0)
        assertTrue(p.privateField); assertEquals(Layout.UNSUPPORTED, p.layout)
    }
    @Test fun phoneDateAndNumberLayouts() {
        assertEquals(Layout.PHONE, EditorPolicy.from(T.TYPE_CLASS_PHONE, 0).layout)
        assertEquals(Layout.DATE, EditorPolicy.from(T.TYPE_CLASS_DATETIME, 0).layout)
        val p = EditorPolicy.from(T.TYPE_CLASS_NUMBER or T.TYPE_NUMBER_FLAG_DECIMAL or T.TYPE_NUMBER_FLAG_SIGNED, 0)
        assertTrue(p.decimal); assertTrue(p.signed)
        assertFalse(EditorPolicy.from(T.TYPE_CLASS_NUMBER, 0).decimal)
    }
    @Test fun optionalAnalyticsOnlyForOrdinaryNonPrivateText() {
        val ordinary = T.TYPE_CLASS_TEXT
        assertTrue(EditorPolicy.from(ordinary, 0).allowsUsageAnalytics(ordinary))
        assertFalse(EditorPolicy.from(ordinary, E.IME_FLAG_NO_PERSONALIZED_LEARNING).allowsUsageAnalytics(ordinary))
        for (type in listOf(T.TYPE_NULL, T.TYPE_CLASS_PHONE, T.TYPE_CLASS_DATETIME, T.TYPE_CLASS_NUMBER,
            ordinary or T.TYPE_TEXT_VARIATION_PASSWORD, ordinary or T.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            ordinary or T.TYPE_TEXT_VARIATION_WEB_PASSWORD, ordinary or T.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            ordinary or T.TYPE_TEXT_VARIATION_URI, ordinary or T.TYPE_TEXT_VARIATION_PERSON_NAME,
            ordinary or T.TYPE_TEXT_VARIATION_POSTAL_ADDRESS, ordinary or T.TYPE_TEXT_VARIATION_FILTER,
            ordinary or T.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)) {
            assertFalse("Unexpected analytics eligibility for input type " + type,
                EditorPolicy.from(type, 0).allowsUsageAnalytics(type))
        }
    }
    @Test fun standardAndCustomActions() {
        assertEquals(E.IME_ACTION_SEARCH, EditorPolicy.from(T.TYPE_CLASS_TEXT, E.IME_ACTION_SEARCH).action)
        assertEquals("Search", EditorPolicy.from(T.TYPE_CLASS_TEXT, E.IME_ACTION_SEARCH).actionLabel)
        assertEquals(42, EditorPolicy.from(T.TYPE_CLASS_TEXT, 0, 42, true).action)
        assertEquals("Action", EditorPolicy.from(T.TYPE_CLASS_TEXT, 0, 42, true).actionLabel)
        assertNull(EditorPolicy.from(T.TYPE_CLASS_TEXT, E.IME_ACTION_SEARCH or E.IME_FLAG_NO_ENTER_ACTION).action)
        assertNull(EditorPolicy.from(T.TYPE_CLASS_TEXT, E.IME_ACTION_NONE).action)
    }
}
