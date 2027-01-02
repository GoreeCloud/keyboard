package com.goreecloud.keyboard.live

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NextWordEngineTest {
    private val small = list("a\tgood", "a good\tday time", "i\tam", "see\tif the", "see you\tsoon tomorrow later", "you\tare")
    private val shipped = File("src/main/assets/${NextWordList.ASSET}").inputStream().use(NextWordList::read)
    private fun list(vararg lines: String) = NextWordList.read(("# made up\n" + lines.joinToString("\n") + "\n").byteInputStream())

    @Test fun theLongerKnownContextWinsAndCaseIsIgnored() {
        assertEquals(listOf("soon", "tomorrow", "later"), NextWordEngine.predict(small, "See YOU "))
        assertEquals(listOf("are"), NextWordEngine.predict(small, "love you "))
        assertEquals(listOf("if", "the"), NextWordEngine.predict(small, "see "))
        assertEquals(listOf("day", "time"), NextWordEngine.predict(small, "Have a  good "))
        assertEquals("every context can be found", 6, listOf("a", "a good", "i", "see", "see you", "you").count { small.after(it).isNotEmpty() })
        assertTrue(listOf("", "b", "se", "see y", "see you soon", "zebra", "a goo").all { small.after(it).isEmpty() })
    }

    @Test fun onlyPlainWordsRightBeforeTheCursorCount() {
        listOf("", " ", "see you", "see you.", "see you. ", "see you, ", "https://example.com/see ", "x@y.see ", "x_see ", "see2 ", "see\n ", "see you\t")
            .forEach { assertTrue(it, NextWordEngine.predict(small, it).isEmpty()) }
        assertEquals("a finished sentence is no context", listOf("are"), NextWordEngine.predict(small, "I can see. You "))
        assertEquals("the line before is no context", listOf("are"), NextWordEngine.predict(small, "see\nyou "))
        assertTrue(NextWordEngine.predict(null, "see you ").isEmpty())
    }

    @Test fun aWordCutByTheWindowIsNotUsed() {
        val cut = "x".repeat(NextWordEngine.CONTEXT_LIMIT - 8) + "see you "
        assertEquals(NextWordEngine.CONTEXT_LIMIT, cut.length)
        assertEquals("only the last word is whole", listOf("are"), NextWordEngine.predict(small, cut))
        assertTrue("one cut word", NextWordEngine.predict(small, "x".repeat(NextWordEngine.CONTEXT_LIMIT - 1) + " ").isEmpty())
        assertTrue(NextWordEngine.predict(small, "x$cut").isEmpty())
    }

    @Test fun aDamagedListIsRefused() {
        listOf("b\tx\na\ty\n", "a\tx\na\ty\n", "a\n", "a\t\n", "a\t" + "b ".repeat(32) + "b\n", "a\tb_c_d_e\n", "a\t_b\n", "^ a\tb\n", "A\tb\n", "a b c\td\n", "a\tb", "# only\n", "a\t<b>\n").forEach {
            assertThrows(it, IllegalArgumentException::class.java) { NextWordList.read(it.byteInputStream()) }
        }
    }

    @Test fun theShippedListIsUsefulAndKind() {
        assertTrue(shipped.size in 20_000..60_000)
        mapOf("See you " to "soon", "Happy " to "birthday", "How are " to "you", "I want to " to "go", "Would you " to "like").forEach { (text, word) ->
            assertTrue(text, word in NextWordEngine.predict(shipped, text))
        }
        listOf("women are ", "men are ", "girls are ", "muslims ", "black women ", "americans are ").forEach {
            assertTrue(it, shipped.after(it.trim()).isEmpty())
        }
        val offered = File("src/main/assets/${NextWordList.ASSET}").readLines().filter { !it.startsWith("#") }
            .flatMap { it.substringAfter('\t').lowercase().split(' ') }.toSet()
        val unwelcome = listOf("kill", "die", "suicide", "dead", "murder", "rape", "sex", "hate", "drunk", "gun", "stupid", "ugly", "fat", "tom", "mary")
        assertEquals(emptyList<String>(), unwelcome.filter { it in offered })
    }

    @Test fun phrasesAndSentenceStartsAreOffered() {
        val list = list("^\tI the how", "as soon\tas be as_possible", "soon\tas")
        assertEquals(listOf("as", "be", "as possible"), NextWordEngine.predict(list, "as soon "))
        assertEquals(listOf("I", "The", "How"), NextWordEngine.predict(list, "I am here. "))
        assertTrue("an empty box keeps its tools", NextWordEngine.predict(list, "  ").isEmpty())
        assertTrue("a phrase helps no single swipe", "as_possible" !in NextWordEngine.fits(list, "as soon ").keys)
        assertEquals(listOf("as", "be"), NextWordEngine.fits(list, "as soon ").entries.sortedByDescending { it.value }.map { it.key })
        assertTrue("as possible" in NextWordEngine.predict(shipped, "Call me as soon "))
    }

    @Test fun aLookupIsFast() {
        repeat(2_000) { NextWordEngine.predict(shipped, "I want to ") }
        val began = System.nanoTime()
        repeat(2_000) { NextWordEngine.predict(shipped, "I want to ") }
        val each = (System.nanoTime() - began) / 2_000 / 1e6
        println("next words: $each ms each")
        assertTrue("$each ms", each < 0.5)
    }
}
