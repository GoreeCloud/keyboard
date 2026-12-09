package com.goreecloud.keyboard.typing

import org.junit.Assert.*
import org.junit.Test

class SuggestionEngineTest {
    private val engine = SuggestionEngine(listOf("the", "there", "their", "then", "ten", "hello", "help", "held", "world", "word"))

    @Test fun defaultAndPrivateRequestsFailClosed() {
        assertTrue(engine.suggest("he").isEmpty())
        assertTrue(engine.suggest("teh", allowed = false).isEmpty())
    }
    @Test fun prefixRankingIsStableAndBounded() {
        val expected = listOf("the", "there", "their")
        repeat(10) { assertEquals(expected, engine.suggest("th", true).map { it.word }) }
        assertTrue(engine.suggest("th", true).all { it.kind == SuggestionKind.COMPLETION })
    }
    @Test fun exactWordsAreNeverOfferedTypoCorrections() {
        val exact = engine.suggest("the", true)
        assertEquals(listOf("there", "their", "then"), exact.map { it.word })
        assertTrue(exact.all { it.kind == SuggestionKind.COMPLETION })
    }
    @Test fun adjacentTranspositionProducesExplicitCorrection() {
        val result = engine.suggest("teh", true).first()
        assertEquals(Suggestion("the", SuggestionKind.CORRECTION, 1), result)
    }
    @Test fun insertionDeletionAndSubstitution() {
        assertEquals(1, SuggestionEngine.editDistance("helo", "hello"))
        assertEquals(1, SuggestionEngine.editDistance("helloo", "hello"))
        assertEquals(1, SuggestionEngine.editDistance("hellp", "hello"))
        assertEquals(1, SuggestionEngine.editDistance("hlelo", "hello"))
        assertEquals(0, SuggestionEngine.editDistance("hello", "hello"))
        assertEquals(5, SuggestionEngine.editDistance("", "hello"))
        assertEquals(5, SuggestionEngine.editDistance("hello", ""))
    }
    @Test fun casingIsPreservedAndMixedCaseRejected() {
        assertEquals("Hello", engine.suggest("Hel", true).first().word)
        assertEquals("HELLO", engine.suggest("HEL", true).first().word)
        assertTrue(engine.suggest("hEL", true).isEmpty())
    }
    @Test fun disallowedTokenShapesAreIgnored() {
        listOf("", "abc123", "a@b.com", "a.b", "hello world", "résumé", "a".repeat(25), "🙂", "a\n")
            .forEach { assertTrue("Unexpected suggestions", engine.suggest(it, true).isEmpty()) }
    }
    @Test fun shortTokensAreNotCorrected() {
        assertTrue(engine.suggest("zz", true).isEmpty())
    }
    @Test fun completionWinsOverCorrection() {
        val e = SuggestionEngine(listOf("help", "hell", "held", "hello"))
        assertEquals(listOf("help", "hell", "held"), e.suggest("hel", true).map { it.word })
    }
    @Test fun repeatedCallsDoNotLearn() {
        val before = engine.suggest("th", true)
        repeat(20) { engine.suggest("hello", true); engine.suggest("teh", false) }
        assertEquals(before, engine.suggest("th", true))
    }
    @Test fun malformedOrOversizedLexiconFailsClosed() {
        assertThrows(IllegalArgumentException::class.java) { SuggestionEngine(listOf("invalid word")) }
        assertThrows(IllegalArgumentException::class.java) { SuggestionEngine(listOf("UPPERCASE")) }
        assertThrows(IllegalArgumentException::class.java) { SuggestionEngine(List(5001) { "a" }) }
    }
    @Test fun seedVocabularyIsValidAndUsefulForBasicExamples() {
        assertTrue(EnglishLexicon.words.size >= 250)
        val e = SuggestionEngine()
        assertTrue(e.suggest("keyb", true).any { it.word == "keyboard" })
        assertTrue(e.suggest("teh", true).any { it.word == "the" && it.kind == SuggestionKind.CORRECTION })
    }
}
