package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.swipe.SwipeCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextualLanguageTest {
    private val language = Language(tinyModel("see you\tsoon tomorrow later"))
    @Test fun nearTieMayChangeButStrongGeometryWins() {
        fun rank(words: List<SwipeCandidate>, before: String?) = TypingController.rankSwipes(words, before, language)
        val close = listOf(SwipeCandidate("son", -1.0, -1.0, 126), SwipeCandidate("soon", -1.1, -1.1, 130))
        assertEquals("soon", rank(close, "see you ").first().word)
        assertEquals("the space is still to come", "soon", rank(close, "see you").first().word)
        val distant = listOf(SwipeCandidate("son", -1.0, -1.0, 126), SwipeCandidate("soon", -14.0, -14.0, 130))
        assertEquals(distant, rank(distant, "see you "))
        assertEquals(close, rank(close, null))
        assertEquals(close.toSet(), rank(close, "see you ").toSet())
    }

    @Test fun theSentenceRanksHalfTypedWordsFixesAndSwipes() {
        val lexicon = com.goreecloud.keyboard.swipe.SwipeLexicon(listOf("the" to 222, "some" to 167, "so" to 160, "soon" to 130, "sun" to 128, "son" to 126, "gas" to 119, "game" to 147)
            .map { com.goreecloud.keyboard.swipe.SwipeWord(it.first, it.second) })
        val helper = WordHelper(lexicon, language = language)
        val before = "see you "
        assertEquals("some", helper.suggest("so", 1).single())
        assertEquals("soon", helper.suggest("so", 1, before).single())
        assertEquals("only known words are ever offered", setOf("some", "soon", "son"), helper.suggest("so", 5, before).toSet())
        assertEquals("a known word is never changed", null, helper.fix("son", false, before))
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
        assertNull("a cut window proves no start", GrammarRules.suggest("i is " + "x".repeat(Language.REACH - 6) + " "))
    }
}
