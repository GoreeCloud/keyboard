package com.goreecloud.keyboard.typing

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test

class PersonalWordAdmissionTest {
    private val writes = mutableListOf<String>()
    private val editorOps = mutableListOf<String>()
    private fun connection() = Proxy.newProxyInstance(InputConnection::class.java.classLoader,
        arrayOf(InputConnection::class.java)) { _, method, args ->
        check(method.name == "setComposingText" && args?.size == 2 && args[1] == 1)
        editorOps.add(args[0].toString())
        true
    } as InputConnection
    private var current: SuggestionScope? = SuggestionScope(connection(), 1)
    private val input = OrderedCompositionInput({ current }, SuggestionEngine(listOf("hello")))
    private var accept = true
    private val gate = PersonalWordAdmission({ current?.let { input.acknowledged(it) } }, {
        writes.add(it); accept
    })
    private fun scope() = requireNotNull(current)
    private fun begin(inputType: Int = InputType.TYPE_CLASS_TEXT, options: Int = 0, enabled: Boolean = true): Boolean {
        val allowed = input.begin(scope(), inputType, options, enabled).allowed
        input.onSelection(scope(),10,10,10,10,-1,-1)
        return allowed
    }
    private fun type(c: Char, old: Int = 10) {
        assertEquals(OrderedCompositionInput.Status.AWAITING_ACK,input.letter(scope(),c).status)
        input.onSelection(scope(),old,old,old+1,old+1,10,old+1)
    }
    @Test fun explicitRequestAndConfirmEvenWithoutSuggestionCandidates() {
        assertTrue(begin())
        type('Z')
        assertNull(input.preview(scope()))
        assertNull(gate.request())
        val offer=requireNotNull(gate.request(true))
        assertEquals("z",offer.word)
        assertTrue(writes.isEmpty())
        assertEquals(PersonalWordAdmission.Result.SAVED,gate.confirm(offer,true))
        assertEquals(listOf("z"),writes)
        assertEquals(listOf("Z"),editorOps)
        assertNull(gate.request(true))
        assertEquals(PersonalWordAdmission.Result.STALE_OR_DENIED,gate.confirm(offer,true))
    }
    @Test fun pendingAndQueuedInputCannotOfferWord() {
        begin()
        input.letter(scope(),'h')
        assertNull(gate.request(true))
        input.letter(scope(),'e')
        input.onSelection(scope(),10,10,11,11,10,11)
        assertNull(gate.request(true))
        input.onSelection(scope(),11,11,12,12,10,12)
        assertEquals("he",gate.request(true)?.word)
    }
    @Test fun staleRevisionCannotConfirmOrConsumeNewOffer() {
        begin(); type('h')
        val old=requireNotNull(gate.request(true))
        type('e',11)
        val latest=requireNotNull(gate.request(true))
        assertEquals(PersonalWordAdmission.Result.STALE_OR_DENIED,gate.confirm(old,true))
        assertEquals(PersonalWordAdmission.Result.SAVED,gate.confirm(latest,true))
        assertEquals(listOf("he"),writes)
    }
    @Test fun selectionChangeAndScopeLossDenyPersistence() {
        begin(); type('h')
        val first=requireNotNull(gate.request(true))
        input.onSelection(scope(),11,11,10,10,10,11)
        assertEquals(PersonalWordAdmission.Result.STALE_OR_DENIED,gate.confirm(first,true))
        current=SuggestionScope(connection(),2)
        begin(); type('h')
        val second=requireNotNull(gate.request(true))
        current=null
        assertEquals(PersonalWordAdmission.Result.STALE_OR_DENIED,gate.confirm(second,true))
        assertTrue(writes.isEmpty())
    }
    @Test fun deniedEditorAndDefaultOffCannotOffer() {
        assertFalse(begin(enabled=false))
        assertNull(gate.request(true))
        current=SuggestionScope(connection(),2)
        assertFalse(begin(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertNull(gate.request(true))
        current=SuggestionScope(connection(),3)
        assertFalse(begin(options=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))
        assertNull(gate.request(true))
        assertTrue(writes.isEmpty())
        assertTrue(editorOps.isEmpty())
    }
    @Test fun uncertainSaveIsNotReplayedAndImplicitConfirmDenied() {
        begin(); type('h')
        val a=requireNotNull(gate.request(true))
        assertEquals(PersonalWordAdmission.Result.STALE_OR_DENIED,gate.confirm(a))
        assertTrue(writes.isEmpty())
        val b=requireNotNull(gate.request(true))
        accept=false
        assertEquals(PersonalWordAdmission.Result.NOT_SAVED_OR_UNKNOWN,gate.confirm(b,true))
        assertNull(gate.request(true))
        assertEquals(listOf("h"),writes)
    }
}
