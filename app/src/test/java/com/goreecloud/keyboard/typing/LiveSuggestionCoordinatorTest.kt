package com.goreecloud.keyboard.typing

import android.text.InputType as T
import android.view.inputmethod.EditorInfo as E
import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class LiveSuggestionCoordinatorTest {
    private class Editor(private val accepts: Boolean = true, private val throws: Boolean = false) {
        val writes = mutableListOf<String>()
        val connection = Proxy.newProxyInstance(InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)) { _, method, args ->
            check(method.name == "commitText" && args?.size == 2 && args[1] == 1)
            writes.add(args[0].toString())
            if (throws) throw IllegalStateException("Synthetic IPC failure")
            accepts
        } as InputConnection
    }
    private val editor = Editor()
    private var current: SuggestionScope? = SuggestionScope(editor.connection, 1)
    private val coordinator = LiveSuggestionCoordinator({ current }, SuggestionEngine(listOf("the", "there", "hello")))
    private fun scope() = requireNotNull(current)
    private fun begin() = assertTrue(coordinator.begin(scope(), T.TYPE_CLASS_TEXT, 0, true))
    private fun receipt(revision: Long = 1, token: String = "teh", origin: SuggestionScope = scope()) =
        OwnedComposition(origin.generation, revision, 10, 10 + token.length,
            10 + token.length, 10 + token.length, token)
    private fun acknowledge(origin: SuggestionScope = scope()) =
        coordinator.onSelection(origin, 10, 10, 13, 13, 10, 13)
    private fun ready(revision: Long = 1): ComposingEditPlanner.Preview {
        assertTrue(coordinator.recordWrite(scope(), receipt(revision), 10))
        acknowledge()
        return requireNotNull(coordinator.preview())
    }

    @Test fun noOwnershipFromCallbackAloneAndNoPreviewBeforeAcknowledgement() {
        begin()
        acknowledge()
        assertNull(coordinator.preview())
        assertTrue(coordinator.recordWrite(scope(), receipt(), 10))
        assertNull(coordinator.preview())
        acknowledge()
        assertNotNull(coordinator.preview())
        assertTrue(editor.writes.isEmpty())
    }

    @Test fun explicitSelectionConsumesOwnershipOnce() {
        begin()
        val p = ready()
        assertEquals(CommitResult.APPLIED, coordinator.select(p, 0))
        assertEquals(listOf("the"), editor.writes)
        assertNull(coordinator.preview())
        assertEquals(CommitResult.STALE_OR_DENIED, coordinator.select(p, 0))
        assertFalse(coordinator.recordWrite(scope(), receipt(), 10))
    }

    @Test fun deniedEditorsNeverRetainReceipts() {
        val cases = listOf(
            Triple(T.TYPE_CLASS_TEXT, 0, false),
            Triple(T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_PASSWORD, 0, true),
            Triple(T.TYPE_CLASS_TEXT, E.IME_FLAG_NO_PERSONALIZED_LEARNING, true),
            Triple(T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 0, true),
            Triple(T.TYPE_CLASS_TEXT or T.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0, true),
            Triple(T.TYPE_CLASS_NUMBER, 0, true))
        for ((i, case) in cases.withIndex()) {
            current = SuggestionScope(editor.connection, i.toLong() + 1)
            assertFalse(coordinator.begin(scope(), case.first, case.second, case.third))
            assertFalse(coordinator.recordWrite(scope(), receipt(), 10))
            acknowledge()
            assertNull(coordinator.preview())
        }
        assertTrue(editor.writes.isEmpty())
    }

    @Test fun incognitoAndUnknownScopeDenied() {
        assertFalse(coordinator.begin(scope(), T.TYPE_CLASS_TEXT, 0, true, incognito = true))
        val other = SuggestionScope(Editor().connection, 2)
        assertFalse(coordinator.begin(other, T.TYPE_CLASS_TEXT, 0, true))
        assertNull(coordinator.preview())
    }

    @Test fun connectionChangeRevokesEvenWhenGenerationMatches() {
        begin()
        val p = ready()
        val other = Editor()
        current = SuggestionScope(other.connection, 1)
        assertEquals(CommitResult.STALE_OR_DENIED, coordinator.select(p, 0))
        assertNull(coordinator.preview())
        assertTrue(editor.writes.isEmpty())
        assertTrue(other.writes.isEmpty())
    }

    @Test fun mismatchedSelectionRevokesAndCannotBeRecoveredByCallback() {
        begin()
        val p = ready()
        coordinator.onSelection(scope(), 13, 13, 12, 12, 10, 13)
        acknowledge()
        assertNull(coordinator.preview())
        assertEquals(CommitResult.STALE_OR_DENIED, coordinator.select(p, 0))
        assertTrue(editor.writes.isEmpty())
    }

    @Test fun newReceiptRevokesPriorPreviewAndStaleTapDoesNotConsumeNewOne() {
        begin()
        val first = ready()
        val second = ready(2)
        assertEquals(CommitResult.STALE_OR_DENIED, coordinator.select(first, 0))
        assertEquals(CommitResult.APPLIED, coordinator.select(second, 0))
        assertEquals(listOf("the"), editor.writes)
    }

    @Test fun invalidationAndFinishRequireNewOwnershipAndNewGeneration() {
        begin()
        val first = ready()
        coordinator.invalidate()
        assertEquals(CommitResult.STALE_OR_DENIED, coordinator.select(first, 0))
        assertFalse(coordinator.recordWrite(scope(), receipt(), 10))
        val second = ready(2)
        coordinator.finish()
        assertEquals(CommitResult.STALE_OR_DENIED, coordinator.select(second, 0))
        assertFalse(coordinator.begin(scope(), T.TYPE_CLASS_TEXT, 0, true))
        current = SuggestionScope(editor.connection, 2)
        begin()
        assertNotNull(ready())
        assertTrue(editor.writes.isEmpty())
    }

    @Test fun staleOriginCannotCreateOwnershipInNewSession() {
        begin()
        val old = scope()
        current = SuggestionScope(editor.connection, 2)
        begin()
        assertFalse(coordinator.recordWrite(old, receipt(origin = old), 10))
        acknowledge(old)
        assertNull(coordinator.preview())
        assertTrue(editor.writes.isEmpty())
    }

    @Test fun ambiguousIpcIsNeverRetried() {
        for ((i, bad) in listOf(Editor(accepts = false), Editor(throws = true)).withIndex()) {
            current = SuggestionScope(bad.connection, i.toLong() + 1)
            begin()
            val p = ready()
            assertEquals(CommitResult.EDITOR_REJECTED_OR_UNKNOWN, coordinator.select(p, 0))
            assertEquals(CommitResult.STALE_OR_DENIED, coordinator.select(p, 0))
            assertNull(coordinator.preview())
            assertFalse(coordinator.recordWrite(scope(), receipt(), 10))
            assertEquals(listOf("the"), bad.writes)
        }
    }
}
