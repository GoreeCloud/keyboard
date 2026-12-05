package com.goreecloud.keyboard.typing

import android.text.InputType as T
import android.view.inputmethod.EditorInfo as E
import org.junit.Assert.*
import org.junit.Test

class ComposingEditPlannerTest {
    private val planner = ComposingEditPlanner(SuggestionSession(SuggestionEngine(listOf("the", "there", "hello"))))
    private fun begin() = planner.begin(T.TYPE_CLASS_TEXT, 0, userEnabled = true)
    private fun snapshot(generation: Long = 1, revision: Long = 1,
        start: Int = 10, end: Int = 13, cursorStart: Int = end, cursorEnd: Int = end,
        token: String = "teh") = OwnedComposition(generation, revision, start, end, cursorStart, cursorEnd, token)
    private fun preview(s: OwnedComposition = snapshot()) = requireNotNull(planner.preview(s))

    @Test fun explicitSelectionReturnsOnlyTheOwnedRange() {
        begin()
        val batch = preview()
        val result = requireNotNull(planner.select(batch, 0, snapshot()))
        assertEquals("the", result.replacement)
        assertEquals(10, result.composingStart)
        assertEquals(13, result.composingEnd)
        assertEquals(1L, result.editorGeneration)
        assertEquals(1L, result.editRevision)
        assertNull(planner.select(batch, 0, snapshot()))
    }
    @Test fun defaultAndSensitiveEditorsProduceNoPreview() {
        assertNull(planner.preview(snapshot()))
        planner.begin(T.TYPE_CLASS_TEXT, 0)
        assertNull(planner.preview(snapshot()))
        planner.begin(T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_PASSWORD, 0, true)
        assertNull(planner.preview(snapshot()))
        planner.begin(T.TYPE_CLASS_TEXT, E.IME_FLAG_NO_PERSONALIZED_LEARNING, true)
        assertNull(planner.preview(snapshot()))
        planner.begin(T.TYPE_CLASS_TEXT, 0, true, incognito = true)
        assertNull(planner.preview(snapshot()))
    }
    @Test fun mismatchedEditorOrRevisionRevokesPreview() {
        for (changed in listOf(snapshot(generation = 2), snapshot(revision = 2))) {
            begin()
            val batch = preview()
            assertNull(planner.select(batch, 0, changed))
            assertNull(planner.select(batch, 0, snapshot()))
        }
    }
    @Test fun movedCursorOrSelectionNeverReplaces() {
        for (changed in listOf(snapshot(cursorStart = 11, cursorEnd = 11),
            snapshot(cursorStart = 10, cursorEnd = 13), snapshot(cursorStart = 13, cursorEnd = 10))) {
            begin()
            val batch = preview()
            assertNull(planner.select(batch, 0, changed))
        }
    }
    @Test fun differentRangeOrTokenNeverReplaces() {
        for (changed in listOf(snapshot(start = 11, end = 14), snapshot(token = "tea"))) {
            begin()
            val batch = preview()
            assertNull(planner.select(batch, 0, changed))
        }
    }
    @Test fun malformedSnapshotsFailClosed() {
        begin()
        for (invalid in listOf(snapshot(generation = -1), snapshot(revision = -1),
            snapshot(start = -1), snapshot(start = 15), snapshot(end = 14),
            snapshot(token = "téh"), snapshot(token = "123"),
            snapshot(start = 0, end = 25, token = "a".repeat(25)),
            snapshot(start = Int.MIN_VALUE, end = Int.MAX_VALUE))) {
            assertNull(planner.preview(invalid))
        }
    }
    @Test fun clearFinishAndPrivacyChangesRevokePreview() {
        begin()
        val first = preview()
        planner.clear()
        assertNull(planner.select(first, 0, snapshot()))
        val second = preview()
        planner.finish()
        assertNull(planner.select(second, 0, snapshot()))
        assertNull(planner.preview(snapshot()))
        begin()
        val third = preview()
        planner.begin(T.TYPE_CLASS_TEXT, 0, true, incognito = true)
        assertNull(planner.select(third, 0, snapshot()))
    }
    @Test fun staleTapCannotConsumeNewPreview() {
        begin()
        val stale = preview()
        val current = preview()
        assertNull(planner.select(stale, 0, snapshot()))
        assertEquals("the", planner.select(current, 0, snapshot())?.replacement)
    }
    @Test fun invalidIndexConsumesCurrentPreview() {
        begin()
        val batch = preview()
        assertNull(planner.select(batch, 100, snapshot()))
        assertNull(planner.select(batch, 0, snapshot()))
    }
    @Test fun completionRetainsCaseAndOwnedSpan() {
        begin()
        val s = snapshot(token = "Hel")
        val batch = preview(s)
        assertEquals("Hello", planner.select(batch, 0, s)?.replacement)
    }
    @Test fun transactionMetadataDoesNotPrintTokens() {
        begin()
        val s = snapshot()
        val result = requireNotNull(planner.select(preview(s), 0, s))
        assertFalse(s.toString().contains("teh"))
        assertFalse(result.toString().contains("the"))
    }
}
