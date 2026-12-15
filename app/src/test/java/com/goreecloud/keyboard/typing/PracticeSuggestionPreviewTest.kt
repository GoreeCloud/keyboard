package com.goreecloud.keyboard.typing

import org.junit.Assert.*
import org.junit.Test

class PracticeSuggestionPreviewTest {
    private val preview = PracticeSuggestionPreview(SuggestionEngine(listOf("the", "there", "their", "then", "hello")))

    @Test fun noRequestNeverProducesCandidates() {
        val result = preview.request("th")
        assertEquals(PracticeSuggestionPreview.Status.NOT_REQUESTED, result.status)
        assertTrue(result.suggestions.isEmpty())
    }

    @Test fun deliberatePreviewIsBoundedAndReadOnly() {
        val result = preview.request("th", explicitlyRequested = true)
        assertEquals(PracticeSuggestionPreview.Status.READY, result.status)
        assertEquals(listOf("the", "there", "their"), result.suggestions.map { it.word })
        assertTrue(result.suggestions.all { it.kind == SuggestionKind.COMPLETION })
        assertThrows(UnsupportedOperationException::class.java) {
            (result.suggestions as MutableList<Suggestion>).clear()
        }
    }

    @Test fun rejectsArbitraryTextInsteadOfExtractingWords() {
        for (sample in listOf("", "hello world", " email", "a@b", "123", "a".repeat(25), "é", "a\n")) {
            val result = preview.request(sample, true)
            assertEquals(PracticeSuggestionPreview.Status.INVALID_SAMPLE, result.status)
            assertTrue(result.suggestions.isEmpty())
        }
    }

    @Test fun explicitCorrectionDoesNotModifySampleOrRetainAuthorization() {
        val token = "teh"
        val result = preview.request(token, true)
        assertEquals("teh", token)
        assertEquals(Suggestion("the", SuggestionKind.CORRECTION, 1), result.suggestions.first())
        assertTrue(preview.request(token).suggestions.isEmpty())
    }

    @Test fun noMatchesAndRedactedDescription() {
        assertEquals(PracticeSuggestionPreview.Status.NO_MATCHES, preview.request("zz", true).status)
        val result = preview.request("HEL", true)
        assertEquals("HELLO", result.suggestions.first().word)
        assertFalse(result.toString().contains("HELLO"))
    }
}
