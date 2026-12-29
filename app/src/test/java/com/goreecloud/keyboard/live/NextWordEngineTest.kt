package com.goreecloud.keyboard.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NextWordEngineTest {
    @Test fun longestKnownContextWinsAndCaseIsIgnored() {
        assertEquals(listOf("soon", "tomorrow", "later"), NextWordEngine.predict("See YOU "))
        assertEquals(listOf("you", "the", "if"), NextWordEngine.predict("see "))
        assertEquals(listOf("for", "so", "again"), NextWordEngine.predict("Done. Thank you "))
        assertEquals(listOf("know", "check", "see"), NextWordEngine.predict("Please let me "))
        assertEquals(listOf("birthday", "to", "holidays"), NextWordEngine.predict("Happy "))
    }

    @Test fun unsupportedAndIncompleteContextsAbstain() {
        listOf("", " ", "see you", "see you.", "example.com see ", "x@y see ", "https://example.com/see ",
            "123 see ", "x_see ", "你好 see ", "foo.good ", "unrecognized ", "see you\t",
            "a".repeat(NextWordEngine.CONTEXT_LIMIT) + " see ").forEach {
            assertTrue(it, NextWordEngine.predict(it).isEmpty())
        }
    }

    @Test fun allResultsAreBoundedAndRepeatable() {
        val first = NextWordEngine.predict("I will ")
        repeat(1000) { assertEquals(first, NextWordEngine.predict("I will ")) }
        assertTrue(first.size <= 3 && first.distinct() == first)
    }
}
