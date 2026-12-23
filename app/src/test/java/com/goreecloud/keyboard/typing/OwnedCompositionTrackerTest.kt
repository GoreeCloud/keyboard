package com.goreecloud.keyboard.typing

import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class OwnedCompositionTrackerTest {
    private fun connection(): InputConnection = Proxy.newProxyInstance(
        InputConnection::class.java.classLoader,
        arrayOf(InputConnection::class.java),
    ) { _, _, _ -> error("Tracker must never call the editor") } as InputConnection

    private val editor = connection()
    private val tracker = OwnedCompositionTracker()
    private fun begin(authorized: Boolean = true) = tracker.begin(editor, 1, authorized)
    private fun snapshot(revision: Long = 1, generation: Long = 1, token: String = "teh",
        start: Int = 10, end: Int = start + token.length, cursor: Int = end) =
        OwnedComposition(generation, revision, start, end, cursor, cursor, token)
    private fun write(revision: Long = 1) = tracker.recordWrite(editor, snapshot(revision), 12)
    private fun callback(oldStart: Int = 12, oldEnd: Int = oldStart, newStart: Int = 13,
        newEnd: Int = newStart, start: Int = 10, end: Int = 13,
        connection: InputConnection = editor, generation: Long = 1) =
        tracker.onSelection(connection, generation, oldStart, oldEnd, newStart, newEnd, start, end)
    private fun current() = tracker.target(editor, 1)
    private fun acknowledge() {
        begin()
        assertTrue(write())
        callback()
        assertNotNull(current())
    }

    @Test fun defaultAndDeniedSessionNeverExposeTarget() {
        assertFalse(write())
        begin(false)
        assertFalse(write())
        callback()
        assertNull(current())
    }
    @Test fun onlyMatchingCallbackAcknowledgesOwnedWrite() {
        begin()
        assertTrue(write())
        assertNull(current())
        callback()
        val target = requireNotNull(current())
        assertSame(editor, target.connection)
        assertEquals("teh", target.composition.token)
        assertEquals(1L, target.composition.editRevision)
    }
    @Test fun callbackWithoutWriteDoesNotInferOwnership() {
        begin()
        callback()
        assertNull(current())
    }
    @Test fun incorrectSelectionOrRangeRevokesPendingWrite() {
        for (variation in 0..4) {
            begin()
            assertTrue(write())
            when (variation) {
                0 -> callback(oldStart = 11)
                1 -> callback(newStart = 12)
                2 -> callback(newEnd = 12)
                3 -> callback(start = 9)
                4 -> callback(end = -1)
            }
            assertNull(current())
            callback()
            assertNull(current())
        }
    }
    @Test fun connectionOrGenerationChangesInvalidateOwnership() {
        acknowledge()
        assertNull(tracker.target(connection(), 1))
        assertNull(current())
        acknowledge()
        callback(generation = 2)
        assertNull(current())
        acknowledge()
        callback(connection = connection())
        assertNull(current())
    }
    @Test fun newerWriteRevokesOlderAcknowledgementUntilConfirmed() {
        acknowledge()
        assertTrue(tracker.recordWrite(editor, snapshot(2, token = "test"), 13))
        assertNull(current())
        callback(oldStart = 13, newStart = 14, end = 14)
        assertEquals("test", current()?.composition?.token)
    }
    @Test fun staleRevisionsCannotRestoreOwnership() {
        acknowledge()
        assertFalse(write())
        assertNull(current())
        assertFalse(tracker.recordWrite(editor, snapshot(0), 12))
        callback()
        assertNull(current())
        assertTrue(write(2))
        callback()
        assertEquals(2L, current()?.composition?.editRevision)
    }
    @Test fun unexpectedSelectionAfterAcknowledgementRevokesTarget() {
        acknowledge()
        callback(oldStart = 13, newStart = 11)
        assertNull(current())
        callback(oldStart = 13)
        assertNull(current())
    }
    @Test fun unchangedDuplicateCallbackKeepsCurrentTarget() {
        acknowledge()
        callback(oldStart = 13)
        assertNotNull(current())
    }
    @Test fun explicitInvalidationAndFinishRevokeTargets() {
        acknowledge()
        tracker.invalidate()
        assertNull(current())
        assertFalse(write())
        assertTrue(write(2))
        tracker.finish()
        callback()
        assertNull(current())
        assertFalse(write(3))
    }
    @Test fun malformedWritesAreDenied() {
        begin()
        for (bad in listOf(snapshot(generation = 2), snapshot(start = -1),
            snapshot(token = "a b"), snapshot(cursor = 12), snapshot(end = 14))) {
            assertFalse(tracker.recordWrite(editor, bad, 12))
            assertNull(current())
        }
        assertFalse(tracker.recordWrite(editor, snapshot(), 9))
        assertFalse(tracker.recordWrite(connection(), snapshot(), 12))
    }
    @Test fun restartRequiresFreshWriteAndCallback() {
        acknowledge()
        begin()
        assertNull(current())
        callback()
        assertNull(current())
        assertTrue(write())
        callback()
        assertNotNull(current())
    }
}
