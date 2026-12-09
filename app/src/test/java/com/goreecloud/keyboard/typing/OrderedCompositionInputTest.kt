package com.goreecloud.keyboard.typing

import android.text.InputType as T
import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class OrderedCompositionInputTest {
    private val ops = mutableListOf<String>()
    private var accepted = true
    private val connection = Proxy.newProxyInstance(InputConnection::class.java.classLoader,
        arrayOf(InputConnection::class.java)) { _, method, args ->
        when (method.name) {
            "setComposingText" -> ops.add(args!![0].toString())
            "finishComposingText" -> ops.add("END")
            "commitText" -> ops.add("COMMIT:" + args!![0].toString())
            else -> error("Unexpected editor operation")
        }
        accepted
    } as InputConnection
    private var scope: SuggestionScope? = SuggestionScope(connection, 1)
    private val input = OrderedCompositionInput({ scope }, SuggestionEngine(listOf("the","there","hello")))
    private fun live() = requireNotNull(scope)
    private fun begin() {
        assertTrue(input.begin(live(), T.TYPE_CLASS_TEXT,0,true).allowed)
        input.onSelection(live(),10,10,10,10,-1,-1)
    }
    private fun ack(old: Int, end: Int, start: Int = 10) =
        input.onSelection(live(),old,old,end,end,start,end)

    @Test fun rapidLettersAndEndStayInOrder() {
        begin()
        assertEquals(OrderedCompositionInput.Status.AWAITING_ACK,input.letter(live(),'t').status)
        assertEquals(OrderedCompositionInput.Status.QUEUED,input.letter(live(),'h').status)
        assertEquals(OrderedCompositionInput.Status.QUEUED,input.letter(live(),'e').status)
        assertEquals(OrderedCompositionInput.Status.QUEUED,input.endWord(live()).status)
        assertEquals(OrderedCompositionInput.Status.QUEUED,input.letter(live(),'h').status)
        assertEquals(listOf("t"),ops)
        ack(10,11); ack(11,12); ack(12,13)
        assertEquals(listOf("t","th","the","END"),ops)
        assertNull(input.preview(live()))
        input.onSelection(live(),13,13,13,13,-1,-1)
        assertEquals(listOf("t","th","the","END","h"),ops)
        ack(13,14,13)
        assertNotNull(input.preview(live()))
    }

    @Test fun boundedQueueReportsNonAcceptanceWithoutExtraWrite() {
        begin(); input.letter(live(),'t')
        repeat(OrderedCompositionInput.CAPACITY) {
            assertEquals(OrderedCompositionInput.Status.QUEUED,input.letter(live(),'h').status)
        }
        assertEquals(OrderedCompositionInput.Status.BACKPRESSURE,input.letter(live(),'e').status)
        assertEquals(1,ops.size)
        assertEquals(OrderedCompositionInput.CAPACITY,input.finish())
    }

    @Test fun uncertainDispatchCancelsOnlyUnattemptedTail() {
        begin(); input.letter(live(),'t'); input.letter(live(),'h'); input.letter(live(),'e')
        accepted=false
        assertEquals(OrderedCompositionInput.Result(OrderedCompositionInput.Status.UNKNOWN,1),ack(10,11))
        assertEquals(listOf("t","th"),ops)
        assertEquals(0,input.finish())
    }

    @Test fun unexpectedAcknowledgementCancelsAllQueuedInput() {
        begin(); input.letter(live(),'t'); input.letter(live(),'h'); input.letter(live(),'e')
        assertEquals(OrderedCompositionInput.Result(OrderedCompositionInput.Status.CANCELLED,2),ack(9,11))
        assertEquals(listOf("t"),ops)
    }

    @Test fun scopeLossCancelsQueueWithoutReplayingIntoNewSession() {
        begin(); input.letter(live(),'t'); input.letter(live(),'h')
        scope=SuggestionScope(connection,2)
        assertEquals(OrderedCompositionInput.Result(OrderedCompositionInput.Status.CANCELLED,1),
            input.letter(live(),'e'))
        assertEquals(listOf("t"),ops)
    }

    @Test fun previewsCannotOvertakeQueuedInputAndDefaultOffCannotQueue() {
        assertFalse(input.begin(live(),T.TYPE_CLASS_TEXT,0).allowed)
        assertEquals(OrderedCompositionInput.Status.CANCELLED,input.letter(live(),'t').status)
        scope=SuggestionScope(connection,2); begin()
        input.letter(live(),'t'); input.letter(live(),'h')
        assertNull(input.preview(live()))
        assertEquals(listOf("t"),ops)
    }

    @Test fun idleRequiresKnownCursorAndNoPendingCommandsOrComposition() {
        assertTrue(input.begin(live(), T.TYPE_CLASS_TEXT,0,true).allowed)
        assertFalse(input.idle(live()))
        input.onSelection(live(),10,10,10,10,-1,-1)
        assertTrue(input.idle(live()))
        input.letter(live(),'t')
        assertFalse(input.idle(live()))
        input.endWord(live())
        ack(10,11)
        assertFalse(input.idle(live()))
        input.onSelection(live(),11,11,11,11,-1,-1)
        assertTrue(input.idle(live()))
        scope=null
        assertFalse(input.idle(SuggestionScope(connection,1)))
    }

    @Test fun delimiterAndFollowingLettersCannotOvertakeTermination() {
        begin(); input.letter(live(),'t')
        assertEquals(OrderedCompositionInput.Status.QUEUED,input.endWord(live()).status)
        assertEquals(OrderedCompositionInput.Status.QUEUED,input.delimiter(live(),' ').status)
        assertEquals(OrderedCompositionInput.Status.QUEUED,input.letter(live(),'h').status)
        ack(10,11)
        assertEquals(listOf("t","END"),ops)
        input.onSelection(live(),11,11,11,11,-1,-1)
        assertEquals(listOf("t","END","COMMIT: "),ops)
        assertNull(input.preview(live()))
        input.onSelection(live(),11,11,12,12,-1,-1)
        assertEquals(listOf("t","END","COMMIT: ","h"),ops)
        ack(12,13,12)
        assertNotNull(input.preview(live()))
    }

    @Test fun delimiterCannotReplaceAcknowledgedWord() {
        begin(); input.letter(live(),'t'); ack(10,11)
        assertEquals(OrderedCompositionInput.Status.NOT_ATTEMPTED,input.delimiter(live(),' ').status)
        assertEquals(listOf("t"),ops)
        assertNotNull(input.preview(live()))
    }

    @Test fun uncertainDelimiterNeverReplaysAndCancelsTail() {
        begin(); input.letter(live(),'t'); input.endWord(live())
        input.delimiter(live(),' '); input.letter(live(),'h'); ack(10,11)
        accepted=false
        assertEquals(OrderedCompositionInput.Result(OrderedCompositionInput.Status.UNKNOWN,1),
            input.onSelection(live(),11,11,11,11,-1,-1))
        assertEquals(listOf("t","END","COMMIT: "),ops)
        assertFalse(input.idle(live()))
    }

    @Test fun unsupportedDelimitersNeverEnterQueue() {
        begin(); input.letter(live(),'t')
        for(c in listOf('a','\n','é','\t')) {
            assertEquals(OrderedCompositionInput.Status.NOT_ATTEMPTED,input.delimiter(live(),c).status)
        }
        assertEquals(0,input.finish())
        assertEquals(listOf("t"),ops)
    }

    @Test fun invalidDelimiterAcknowledgementCancelsFollowingInput() {
        begin(); input.delimiter(live(),'.'); input.letter(live(),'h')
        assertEquals(OrderedCompositionInput.Result(OrderedCompositionInput.Status.CANCELLED,1),
            input.onSelection(live(),10,10,12,12,-1,-1))
        assertEquals(listOf("COMMIT:."),ops)
    }
}
