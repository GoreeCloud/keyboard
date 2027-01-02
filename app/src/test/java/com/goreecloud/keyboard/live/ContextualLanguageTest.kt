package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.swipe.SwipeCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextualLanguageTest {
    private val next = NextWordList.read("see you\tsoon tomorrow later\n".byteInputStream())
    @Test fun nearTieMayChangeButStrongGeometryWins() {
        val close = listOf(SwipeCandidate("son", -1.0), SwipeCandidate("soon", -1.1))
        assertEquals("soon", ContextualSwipe.rank(close, "see you ", next).first().word)
        val distant = listOf(SwipeCandidate("son", -1.0), SwipeCandidate("soon", -4.0))
        assertEquals(distant, ContextualSwipe.rank(distant, "see you ", next))
        assertEquals(close, ContextualSwipe.rank(close, null, next))
        assertEquals(close, ContextualSwipe.rank(close, "see https://you ", next))
        assertEquals(close.toSet(), ContextualSwipe.rank(close, "see you ", next).toSet())
    }

    @Test fun theSentenceRanksHalfTypedWordsFixesAndSwipes() {
        val lexicon = com.goreecloud.keyboard.swipe.SwipeLexicon(listOf("the" to 222, "some" to 167, "so" to 160, "soon" to 130, "sun" to 128, "son" to 126, "gas" to 119, "game" to 147)
            .map { com.goreecloud.keyboard.swipe.SwipeWord(it.first, it.second) })
        val helper = WordHelper(lexicon)
        val fits = NextWordEngine.fits(next, "see you ")
        assertEquals("some", helper.suggest("so", 1).single())
        assertEquals("soon", helper.suggest("so", 1, fits).single())
        assertEquals("only known words are ever offered", setOf("some", "soon", "son"), helper.suggest("so", 5, fits).toSet())
        assertEquals("a known word is never changed", null, helper.fix("son", false, fits))
        assertTrue(NextWordEngine.fits(next, "see you").isEmpty() && NextWordEngine.fits(null, "see you ").isEmpty())
    }

    private fun grammar(text: String) = GrammarRules.suggest("$text ")?.let { text.dropLast(it.original.trimEnd().length) + it.replacement.trimEnd() }

    @Test fun commonSlipsGetASuggestion() {
        mapOf("I is" to "I am", "They is" to "They are", "he don't" to "he doesn't", "I know that she have" to "I know that she has", "we was" to "we were", "they has" to "they have",
            "It could of been" to "It could have been", "You should of told" to "You should have told", "I have went" to "I have gone", "she had ate" to "she had eaten",
            "I didn't went" to "I didn't go", "he did not came" to "he did not come", "your welcome" to "you're welcome", "Your not" to "You're not", "I think their is" to "I think there is",
            "its a" to "it's a", "Its not" to "It's not", "this is better then that" to "this is better than that", "there are to many" to "there are too many", "it's to late" to "it's too late",
            "I like it alot" to "I like it a lot", "I ate a apple" to "I ate an apple", "wait a hour" to "wait an hour", "an car" to "a car", "an university" to "a university",
            "I saw the the" to "I saw the", "Is is" to "Is").forEach { (typed, meant) -> assertEquals(typed, meant, grammar(typed)) }
    }

    @Test fun rightSentencesAreLeftAlone() {
        listOf("I am", "You and I are", "did he have", "let it go", "make it go", "if he were", "could of course", "the cost of", "your right hand", "your car", "its own", "its color",
            "a user", "a one", "a European", "a university", "an hour", "an honest", "an FBI", "a US", "I want to go", "I had had", "that that", "better then", "and then he", "to go",
            "the word a is", "talk to us", "I have done", "I left", "we had left", "a is", "was it", "You are", "they're", "no no", "very very", "so so").forEach { assertNull(it, grammar(it)) }
        listOf("I is", "https://I is ", "x_I is ", "I IS ", "WE WAS ", "\u4f60I is ", "the words I is ", "I is\n").forEach { assertNull(it, GrammarRules.suggest(it)) }
        assertEquals("spaces stay", GrammarEdit("They is  ", "They are  "), GrammarRules.suggest("They is  "))
        assertNull("a cut window proves no start", GrammarRules.suggest("i is " + "x".repeat(NextWordEngine.CONTEXT_LIMIT - 6) + " "))
    }
}
