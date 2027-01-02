package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.swipe.SwipeCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContextualLanguageTest {
    @Test fun nearTieMayChangeButStrongGeometryWins() {
        val close = listOf(SwipeCandidate("son", -1.0), SwipeCandidate("soon", -1.1))
        assertEquals("soon", ContextualSwipe.rank(close, "see you ").first().word)
        val distant = listOf(SwipeCandidate("son", -1.0), SwipeCandidate("soon", -2.0))
        assertEquals(distant, ContextualSwipe.rank(distant, "see you "))
        assertEquals(close, ContextualSwipe.rank(close, null))
        assertEquals(close, ContextualSwipe.rank(close, "https://see you "))
        assertEquals(close.toSet(), ContextualSwipe.rank(close, "see you ").toSet())
    }

    @Test fun grammarIsConservativeAndPreservesSpace() {
        assertEquals(GrammarEdit("I is ", "I am "), GrammarRules.suggest("I is "))
        assertEquals(GrammarEdit("They is  ", "They are  "), GrammarRules.suggest("They is  "))
        listOf("I am ", "He is ", "the words I is ", "I is", "https://I is ", "I IS ", "你 I is ", "I is " + " ".repeat(48))
            .forEach { assertNull(it, GrammarRules.suggest(it)) }
    }
}
