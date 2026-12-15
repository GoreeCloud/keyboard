package com.goreecloud.keyboard.typing

import android.text.InputType as T
import android.view.inputmethod.EditorInfo as E
import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class SuggestionCommitAdapterTest {
    private class RecordingEditor(
        private val accepted: Boolean = true,
        private val throws: Boolean = false,
    ) {
        val operations = mutableListOf<String>()
        val values = mutableListOf<Pair<String, Int>>()
        val connection = Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java),
        ) { _, method, args ->
            operations.add(method.name)
            check(method.name == "commitText" && args?.size == 2) { "Unexpected editor operation" }
            values.add(args[0].toString() to (args[1] as Int))
            if (throws) throw IllegalStateException("Synthetic editor failure")
            accepted
        } as InputConnection
    }

    private val editor = RecordingEditor()
    private fun composition(generation: Long = 1, revision: Long = 1, token: String = "teh",
        start: Int = 10, end: Int = start + token.length, cursor: Int = end) =
        OwnedComposition(generation, revision, start, end, cursor, cursor, token)
    private fun target(editor: RecordingEditor = this.editor, composition: OwnedComposition = composition()) =
        CompositionTarget(editor.connection, composition)

    private var live: CompositionTarget? = target()
    private val adapter = SuggestionCommitAdapter({ live },
        ComposingEditPlanner(SuggestionSession(SuggestionEngine(listOf("the", "there", "hello")))))
    private fun begin() = adapter.begin(T.TYPE_CLASS_TEXT, 0, true)
    private fun preview() = requireNotNull(adapter.preview())

    @Test fun oneExplicitTapCommitsOnlyTheReplacement() {
        begin()
        val candidate = preview()
        assertTrue(editor.operations.isEmpty())
        assertEquals(CommitResult.APPLIED, adapter.select(candidate, 0))
        assertEquals(listOf("commitText"), editor.operations)
        assertEquals(listOf("the" to 1), editor.values)
        assertEquals(CommitResult.STALE_OR_DENIED, adapter.select(candidate, 0))
        assertEquals(1, editor.operations.size)
    }

    @Test fun defaultAndPrivateEditorsNeverCommit() {
        assertNull(adapter.preview())
        adapter.begin(T.TYPE_CLASS_TEXT, 0)
        assertNull(adapter.preview())
        adapter.begin(T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_PASSWORD, 0, true)
        assertNull(adapter.preview())
        adapter.begin(T.TYPE_CLASS_TEXT, E.IME_FLAG_NO_PERSONALIZED_LEARNING, true)
        assertNull(adapter.preview())
        adapter.begin(T.TYPE_CLASS_TEXT, 0, true, incognito = true)
        assertNull(adapter.preview())
        assertTrue(editor.operations.isEmpty())
    }

    @Test fun connectionChangeRevokesPreviewEvenWithIdenticalMetadata() {
        begin()
        val candidate = preview()
        val other = RecordingEditor()
        live = target(other)
        assertEquals(CommitResult.STALE_OR_DENIED, adapter.select(candidate, 0))
        assertTrue(editor.operations.isEmpty())
        assertTrue(other.operations.isEmpty())
    }

    @Test fun staleMetadataCannotCauseAnEdit() {
        for (changed in listOf(composition(generation = 2), composition(revision = 2),
            composition(token = "tea"), composition(start = 11), composition(cursor = 11))) {
            begin()
            live = target()
            val candidate = preview()
            live = target(composition = changed)
            assertEquals(CommitResult.STALE_OR_DENIED, adapter.select(candidate, 0))
        }
        assertTrue(editor.operations.isEmpty())
    }

    @Test fun absentOrInvalidatedTargetIsDenied() {
        begin()
        val candidate = preview()
        live = null
        assertEquals(CommitResult.STALE_OR_DENIED, adapter.select(candidate, 0))
        assertNull(adapter.preview())
        assertTrue(editor.operations.isEmpty())
    }

    @Test fun lifecycleAndPrivacyChangesRevokeOldCandidates() {
        begin()
        val first = preview()
        adapter.clear()
        assertEquals(CommitResult.STALE_OR_DENIED, adapter.select(first, 0))
        val second = preview()
        adapter.finish()
        assertEquals(CommitResult.STALE_OR_DENIED, adapter.select(second, 0))
        begin()
        val third = preview()
        adapter.begin(T.TYPE_CLASS_TEXT, 0, true, incognito = true)
        assertEquals(CommitResult.STALE_OR_DENIED, adapter.select(third, 0))
        assertTrue(editor.operations.isEmpty())
    }

    @Test fun staleTapDoesNotConsumeNewPreview() {
        begin()
        val first = preview()
        val second = preview()
        assertEquals(CommitResult.STALE_OR_DENIED, adapter.select(first, 0))
        assertEquals(CommitResult.APPLIED, adapter.select(second, 0))
        assertEquals(1, editor.operations.size)
    }

    @Test fun rejectionAndExceptionNeverRetry() {
        for ((index, failed) in listOf(RecordingEditor(accepted = false), RecordingEditor(throws = true)).withIndex()) {
            live = target(failed, composition(generation = index.toLong() + 1))
            begin()
            val candidate = preview()
            assertEquals(CommitResult.EDITOR_REJECTED_OR_UNKNOWN, adapter.select(candidate, 0))
            assertEquals(CommitResult.STALE_OR_DENIED, adapter.select(candidate, 0))
            assertEquals(listOf("commitText"), failed.operations)
            assertNull(adapter.preview())
            adapter.clear()
            assertNull(adapter.preview())
            assertEquals(listOf("commitText"), failed.operations)
        }
    }

    @Test fun attemptedCompositionCannotBePreviewedAgainAcrossLifecycleCalls() {
        begin()
        assertEquals(CommitResult.APPLIED, adapter.select(preview(), 0))
        assertNull(adapter.preview())
        adapter.clear()
        assertNull(adapter.preview())
        adapter.finish()
        begin()
        assertNull(adapter.preview())
        assertEquals(1, editor.operations.size)
    }

    @Test fun newerRevisionAndGenerationCanBeUsedButOlderOnesCannot() {
        begin()
        live = target(composition = composition(generation = 3, revision = 5))
        assertEquals(CommitResult.APPLIED, adapter.select(preview(), 0))
        live = target(composition = composition(generation = 3, revision = 4))
        assertNull(adapter.preview())
        live = target(composition = composition(generation = 3, revision = 6))
        assertEquals(CommitResult.APPLIED, adapter.select(preview(), 0))
        live = target(composition = composition(generation = 4, revision = 0))
        assertEquals(CommitResult.APPLIED, adapter.select(preview(), 0))
        live = target(composition = composition(generation = 3, revision = 99))
        assertNull(adapter.preview())
        assertEquals(3, editor.operations.size)
    }

    @Test fun changingTokenOrConnectionDoesNotReviveAnAttemptedRevision() {
        begin()
        assertEquals(CommitResult.APPLIED, adapter.select(preview(), 0))
        val other = RecordingEditor()
        live = target(other, composition(token = "hel"))
        assertNull(adapter.preview())
        assertTrue(other.operations.isEmpty())
    }

    @Test fun deniedIndexDoesNotBurnAnUnattemptedRevision() {
        begin()
        assertEquals(CommitResult.STALE_OR_DENIED, adapter.select(preview(), 99))
        assertEquals(CommitResult.APPLIED, adapter.select(preview(), 0))
        assertEquals(1, editor.operations.size)
    }

    @Test fun lastMomentConnectionChangeIsDenied() {
        val other = RecordingEditor()
        var reads = 0
        val guarded = SuggestionCommitAdapter({
            if (++reads <= 2) target() else target(other)
        }, ComposingEditPlanner(SuggestionSession(SuggestionEngine(listOf("the")))))
        guarded.begin(T.TYPE_CLASS_TEXT, 0, true)
        val candidate = requireNotNull(guarded.preview())
        assertEquals(CommitResult.STALE_OR_DENIED, guarded.select(candidate, 0))
        assertTrue(editor.operations.isEmpty())
        assertTrue(other.operations.isEmpty())
    }

    @Test fun invalidCandidateIndexDoesNotMutateEditor() {
        begin()
        val candidate = preview()
        assertEquals(CommitResult.STALE_OR_DENIED, adapter.select(candidate, 99))
        assertEquals(CommitResult.STALE_OR_DENIED, adapter.select(candidate, 0))
        assertTrue(editor.operations.isEmpty())
    }
}
