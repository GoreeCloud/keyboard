package com.goreecloud.keyboard.typing

import android.text.InputType as T
import android.view.inputmethod.EditorInfo as E
import org.junit.Assert.*
import org.junit.Test

class SuggestionSessionTest {
    private val session = SuggestionSession(SuggestionEngine(listOf("the", "there", "their", "hello")))
    private fun start() = session.begin(T.TYPE_CLASS_TEXT, 0, userEnabled = true)
    private fun preview() = requireNotNull(session.request("teh"))

    @Test fun noEditorOrOptInMeansNoSuggestions() {
        assertNull(session.request("teh"))
        session.begin(T.TYPE_CLASS_TEXT, 0)
        assertNull(session.request("teh"))
    }
    @Test fun permittedProseAllowsExplicitSingleUseSelection() {
        start()
        val batch = preview()
        assertEquals("the", session.consume(batch, 0)?.word)
        assertNull(session.consume(batch, 0))
    }
    @Test fun privateAndIncognitoFieldsDenySuggestions() {
        val privateTypes = listOf(
            T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_PASSWORD,
            T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            T.TYPE_CLASS_NUMBER or T.TYPE_NUMBER_VARIATION_PASSWORD,
            T.TYPE_NULL
        )
        privateTypes.forEach {
            session.begin(it, 0, userEnabled = true)
            assertNull(session.request("teh"))
        }
        session.begin(T.TYPE_CLASS_TEXT, E.IME_FLAG_NO_PERSONALIZED_LEARNING, true)
        assertNull(session.request("teh"))
        session.begin(T.TYPE_CLASS_TEXT, 0, true, incognito = true)
        assertNull(session.request("teh"))
    }
    @Test fun structuredAndEditorOwnedFieldsAreExcluded() {
        listOf(T.TYPE_CLASS_NUMBER, T.TYPE_CLASS_PHONE, T.TYPE_CLASS_DATETIME,
            T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_URI,
            T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_PERSON_NAME,
            T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_FILTER,
            T.TYPE_CLASS_TEXT or T.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            T.TYPE_CLASS_TEXT or T.TYPE_TEXT_FLAG_AUTO_COMPLETE).forEach {
            session.begin(it, 0, true)
            assertNull(session.request("teh"))
        }
    }
    @Test fun editorChangeRevokesEvenIdenticalPreview() {
        start()
        val old = preview()
        start()
        val current = preview()
        assertNull(session.consume(old, 0))
        assertEquals("the", session.consume(current, 0)?.word)
    }
    @Test fun privacyTransitionAndFinishRevokeExistingBatch() {
        start()
        val old = preview()
        session.begin(T.TYPE_CLASS_TEXT, 0, true, true)
        assertNull(session.consume(old, 0))
        assertNull(session.request("teh"))
        start()
        val second = preview()
        session.finish()
        assertNull(session.consume(second, 0))
        assertNull(session.request("teh"))
    }
    @Test fun mutationAndNewRequestsInvalidateStaleBatch() {
        start()
        val beforeEdit = preview()
        session.invalidate()
        assertNull(session.consume(beforeEdit, 0))
        val beforeRequest = preview()
        val new = requireNotNull(session.request("hel"))
        assertNull(session.consume(beforeRequest, 0))
        assertEquals("hello", session.consume(new, 0)?.word)
    }
    @Test fun invalidRequestAndInvalidIndexRevokePreview() {
        start()
        val old = preview()
        assertNull(session.request("not a token"))
        assertNull(session.consume(old, 0))
        val current = preview()
        assertNull(session.consume(current, 99))
        assertNull(session.consume(current, 0))
    }
    @Test fun forgedBatchCannotBeConsumed() {
        start()
        val actual = preview()
        val forged = SuggestionSession.Batch(actual.candidates)
        assertNull(session.consume(forged, 0))
        assertEquals("the", session.consume(actual, 0)?.word)
    }
    @Test fun messagesAreAllowedButRequireOptIn() {
        for (variation in listOf(T.TYPE_TEXT_VARIATION_SHORT_MESSAGE, T.TYPE_TEXT_VARIATION_LONG_MESSAGE)) {
            session.begin(T.TYPE_CLASS_TEXT or variation, 0, true)
            assertNotNull(session.request("teh"))
        }
    }
}
