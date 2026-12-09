package com.goreecloud.keyboard.typing

import android.text.InputType as T
import android.view.inputmethod.EditorInfo as E
import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class NativeComposingWriterTest {
    private class Editor {
        val ops = mutableListOf<Pair<String, String>>()
        var accept = true
        var throws = false
        var hook: (() -> Unit)? = null
        val connection = Proxy.newProxyInstance(InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)) { _, method, args ->
            if (method.name == "finishComposingText") {
                check(args.isNullOrEmpty())
                ops.add(method.name to "")
            } else {
                check(method.name in setOf("setComposingText", "commitText") &&
                    args?.size == 2 && args[1] == 1)
                ops.add(method.name to args[0].toString())
            }
            hook?.invoke()
            if (throws) throw IllegalStateException("Synthetic failure")
            accept
        } as InputConnection
    }
    private val editor = Editor()
    private var current: SuggestionScope? = SuggestionScope(editor.connection, 1)
    private val writer = NativeComposingWriter({ current },
        SuggestionEngine(listOf("the", "there", "their", "hello")))
    private fun scope() = requireNotNull(current)
    private fun begin() = assertTrue(writer.begin(scope(), T.TYPE_CLASS_TEXT, 0, true))
    private fun idle(cursor: Int = 10) =
        writer.onSelection(scope(), cursor, cursor, cursor, cursor, -1, -1)
    private fun ack(old: Int, end: Int, start: Int = 10) =
        writer.onSelection(scope(), old, old, end, end, start, end)
    private fun type(word: String) {
        word.forEachIndexed { i, c ->
            assertEquals(WriteOutcome.AWAITING_ACK, writer.append(scope(), c))
            assertNull(writer.preview())
            ack(10+i, 11+i)
        }
    }

    @Test fun firstWriteRequiresKnownCollapsedIdlePosition() {
        begin()
        assertEquals(WriteOutcome.NOT_ATTEMPTED, writer.append(scope(), 't'))
        assertTrue(editor.ops.isEmpty())
        idle()
        assertEquals(WriteOutcome.AWAITING_ACK, writer.append(scope(), 't'))
        assertEquals(listOf("setComposingText" to "t"), editor.ops)
        assertNull(writer.preview())
        ack(10, 11)
        assertNotNull(writer.preview())
    }

    @Test fun rapidInputReturnsBusyWithoutMutatingOrDroppingInsideWriter() {
        begin(); idle()
        assertEquals(WriteOutcome.AWAITING_ACK, writer.append(scope(), 't'))
        assertEquals(WriteOutcome.BUSY, writer.append(scope(), 'h'))
        assertEquals(1, editor.ops.size)
        ack(10, 11)
        assertEquals(WriteOutcome.AWAITING_ACK, writer.append(scope(), 'h'))
        ack(11, 12)
        assertEquals(listOf("setComposingText" to "t", "setComposingText" to "th"), editor.ops)
    }

    @Test fun exactOwnedSpanAndExplicitSelectionOnly() {
        begin(); idle(); type("teh")
        val preview = requireNotNull(writer.preview())
        assertEquals("the", preview.candidates.first().word)
        assertEquals(3, editor.ops.size)
        assertEquals(CommitResult.APPLIED, writer.select(preview, 0))
        assertEquals(listOf("setComposingText" to "t", "setComposingText" to "te",
            "setComposingText" to "teh", "commitText" to "the"), editor.ops)
        assertEquals(CommitResult.STALE_OR_DENIED, writer.select(preview, 0))
        assertNull(writer.preview())
        assertEquals(WriteOutcome.NOT_ATTEMPTED, writer.append(scope(), 'x'))
    }

    @Test fun stalePreviewCannotConsumeNewPreview() {
        begin(); idle(); type("t")
        val first = requireNotNull(writer.preview())
        assertEquals(WriteOutcome.AWAITING_ACK, writer.append(scope(), 'h'))
        ack(11,12)
        val second = requireNotNull(writer.preview())
        assertEquals(CommitResult.STALE_OR_DENIED, writer.select(first, 0))
        assertEquals(CommitResult.APPLIED, writer.select(second, 0))
        assertEquals("commitText" to "the", editor.ops.last())
    }

    @Test fun existingCompositionAndNonCollapsedSelectionAreNeverAdopted() {
        begin()
        writer.onSelection(scope(), 10,10,13,13,10,13)
        assertEquals(WriteOutcome.NOT_ATTEMPTED, writer.append(scope(), 't'))
        current = SuggestionScope(editor.connection, 2)
        begin()
        writer.onSelection(scope(), 10,10,10,12,-1,-1)
        assertEquals(WriteOutcome.NOT_ATTEMPTED, writer.append(scope(), 't'))
        assertTrue(editor.ops.isEmpty())
    }

    @Test fun staleOrMismatchedAcknowledgementBlocksFurtherWrites() {
        begin(); idle()
        assertEquals(WriteOutcome.AWAITING_ACK, writer.append(scope(), 't'))
        ack(9,11)
        ack(10,11)
        assertNull(writer.preview())
        assertEquals(WriteOutcome.NOT_ATTEMPTED, writer.append(scope(), 'h'))
        assertEquals(1, editor.ops.size)
    }

    @Test fun privacyAndDefaultOffDenyBeforeAnyWrite() {
        val cases = listOf(Triple(T.TYPE_CLASS_TEXT,0,false),
            Triple(T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_PASSWORD,0,true),
            Triple(T.TYPE_CLASS_TEXT,E.IME_FLAG_NO_PERSONALIZED_LEARNING,true),
            Triple(T.TYPE_CLASS_TEXT or T.TYPE_TEXT_FLAG_NO_SUGGESTIONS,0,true),
            Triple(T.TYPE_CLASS_TEXT or T.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,0,true))
        cases.forEachIndexed { i, c ->
            current = SuggestionScope(editor.connection, i.toLong()+1)
            assertFalse(writer.begin(scope(), c.first,c.second,c.third))
            idle()
            assertEquals(WriteOutcome.NOT_ATTEMPTED, writer.append(scope(), 't'))
            assertNull(writer.preview())
        }
        current = SuggestionScope(editor.connection, 10)
        assertFalse(writer.begin(scope(),T.TYPE_CLASS_TEXT,0,true,incognito=true))
        assertTrue(editor.ops.isEmpty())
    }

    @Test fun lostScopeAndConsentCannotCommitOrExtend() {
        begin(); idle(); type("teh")
        val preview = requireNotNull(writer.preview())
        val old = scope()
        current = null
        assertEquals(WriteOutcome.NOT_ATTEMPTED,writer.append(old,'x'))
        assertEquals(CommitResult.STALE_OR_DENIED,writer.select(preview,0))
        assertEquals(3,editor.ops.size)
    }

    @Test fun rejectedOrThrowingComposingIpcIsNeverRetried() {
        begin(); idle(); editor.accept=false
        assertEquals(WriteOutcome.UNKNOWN,writer.append(scope(),'t'))
        assertEquals(WriteOutcome.NOT_ATTEMPTED,writer.append(scope(),'t'))
        current=SuggestionScope(editor.connection,2)
        begin(); idle(); editor.accept=true; editor.throws=true
        assertEquals(WriteOutcome.UNKNOWN,writer.append(scope(),'t'))
        assertEquals(WriteOutcome.NOT_ATTEMPTED,writer.append(scope(),'t'))
        assertEquals(2,editor.ops.size)
        assertNull(writer.preview())
    }

    @Test fun reentrantSelectionDuringIpcIsAmbiguous() {
        begin(); idle()
        editor.hook={ack(10,11)}
        assertEquals(WriteOutcome.UNKNOWN,writer.append(scope(),'t'))
        assertNull(writer.preview())
        assertEquals(WriteOutcome.NOT_ATTEMPTED,writer.append(scope(),'h'))
        assertEquals(1,editor.ops.size)
    }

    @Test fun wordBoundAndNonAsciiCharactersDoNotInvokeIpc() {
        begin(); idle(); type("a".repeat(24))
        assertEquals(WriteOutcome.NOT_ATTEMPTED,writer.append(scope(),'a'))
        assertEquals(WriteOutcome.NOT_ATTEMPTED,writer.append(scope(),'é'))
        assertEquals(24,editor.ops.size)
    }

    @Test fun unrelatedMutationRevokesAndSameGenerationCannotRestart() {
        begin(); idle(); type("th")
        val preview=requireNotNull(writer.preview())
        writer.invalidate()
        assertEquals(CommitResult.STALE_OR_DENIED,writer.select(preview,0))
        assertFalse(writer.begin(scope(),T.TYPE_CLASS_TEXT,0,true))
        assertEquals(WriteOutcome.NOT_ATTEMPTED,writer.append(scope(),'e'))
        assertEquals(2,editor.ops.size)
    }

    @Test fun terminationPreservesTextAndAllowsFreshWordOnlyAfterAck() {
        begin(); idle(); type("teh")
        val old = requireNotNull(writer.preview())
        assertEquals(WriteOutcome.AWAITING_ACK, writer.endWord(scope()))
        assertEquals("finishComposingText" to "", editor.ops.last())
        assertNull(writer.preview())
        assertEquals(CommitResult.STALE_OR_DENIED, writer.select(old, 0))
        assertEquals(WriteOutcome.BUSY, writer.append(scope(), 'h'))
        assertEquals(WriteOutcome.BUSY, writer.endWord(scope()))
        writer.onSelection(scope(),13,13,13,13,-1,-1)
        assertEquals(WriteOutcome.AWAITING_ACK, writer.append(scope(),'h'))
        ack(13,14,13)
        assertEquals("setComposingText" to "h", editor.ops.last())
        assertEquals(5, editor.ops.size)
    }

    @Test fun terminationCannotAdoptOrFinishUnownedComposition() {
        begin(); idle()
        assertEquals(WriteOutcome.NOT_ATTEMPTED, writer.endWord(scope()))
        assertEquals(WriteOutcome.AWAITING_ACK, writer.append(scope(),'t'))
        assertEquals(WriteOutcome.BUSY, writer.endWord(scope()))
        assertEquals(1, editor.ops.size)
    }

    @Test fun wrongTerminationCallbackBlocksNewWord() {
        begin(); idle(); type("th")
        assertEquals(WriteOutcome.AWAITING_ACK, writer.endWord(scope()))
        writer.onSelection(scope(),12,12,12,12,10,12)
        writer.onSelection(scope(),12,12,12,12,-1,-1)
        assertEquals(WriteOutcome.NOT_ATTEMPTED, writer.append(scope(),'e'))
        assertEquals(3, editor.ops.size)
    }

    @Test fun failedTerminationCannotBeRetried() {
        begin(); idle(); type("th")
        editor.accept=false
        assertEquals(WriteOutcome.UNKNOWN, writer.endWord(scope()))
        assertEquals(WriteOutcome.NOT_ATTEMPTED, writer.endWord(scope()))
        assertEquals(WriteOutcome.NOT_ATTEMPTED, writer.append(scope(),'e'))
        assertEquals(3, editor.ops.size)
    }

    @Test fun reentrantTerminationCallbackIsUnknown() {
        begin(); idle(); type("th")
        editor.hook={writer.onSelection(scope(),12,12,12,12,-1,-1)}
        assertEquals(WriteOutcome.UNKNOWN, writer.endWord(scope()))
        assertEquals(WriteOutcome.NOT_ATTEMPTED, writer.append(scope(),'e'))
        assertEquals(3, editor.ops.size)
    }
}
