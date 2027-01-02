package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.clipboard.ClipColor
import com.goreecloud.keyboard.clipboard.ClipboardCollection
import com.goreecloud.keyboard.keyboardColors
import com.goreecloud.keyboard.settings.Accent
import com.goreecloud.keyboard.settings.KeyboardChoices
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.settings.Look
import com.goreecloud.keyboard.swipe.SwipeLexicon
import com.goreecloud.keyboard.swipe.SwipeWord
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class OwnWordsAndColorsTest {
    private val list = SwipeLexicon(listOf("the" to 222, "hope" to 150, "hop" to 120, "iPhone" to 95, "English" to 140, "NASA" to 90, "form" to 150, "from" to 200, "fro" to 40)
        .map { SwipeWord(it.first, it.second) })
    private fun helper(vararg own: String) = WordHelper(TypingData.withPersonal(list, own.toSet(), setOf("proxmox")))

    @Test fun ownWordsAreWrittenAsTheyWereSaved() {
        val help = helper("GoreeCloud", "mcGee", "english")
        assertEquals("GoreeCloud", help.fix("goreecloud"))
        assertEquals("at the start of a sentence too", "GoreeCloud", help.fix("Goreecloud", true))
        assertEquals("mcGee", help.fix("mcgee"))
        assertNull("the person's way wins over the list", help.fix("english"))
        assertNull(help.fix("GoreeCloud"))
        assertNull("all capitals are left alone", help.fix("GOREECLOUD"))
        assertTrue("GoreeCloud" in help.suggest("goree"))
        assertTrue("GoreeCloud" in help.suggest("Goree"))
    }

    @Test fun aNameThatIsAlsoAWordIsOfferedButNeverForced() {
        val help = helper("Hope")
        assertNull(help.fix("hope"))
        assertNull(help.fix("Hope"))
        assertEquals("Hope", help.suggest("hope").first())
        assertEquals("finishing gives the ordinary word", "hope", help.suggest("hop").first())
        val words = TypingData.withPersonal(list, setOf("Hope"), emptySet()).words
        assertTrue("a swipe finds the ordinary word first", words.first { it.word == "hope" }.frequency > words.first { it.word == "Hope" }.frequency)
    }

    @Test fun bothWaysOfWritingCanBeSaved() {
        val words = TypingData.withPersonal(list, setOf("Mimi", "MiMi"), setOf("mimi")).words.map { it.word }
        assertTrue("Mimi" in words && "MiMi" in words)
        assertFalse("a pack does not add a third way", "mimi" in words)
        assertNull(helper("Mimi", "MiMi").fix("mimi"))
    }

    @Test fun listedNamesKeepTheirInnerCapitals() {
        val help = helper()
        assertEquals("iPhone", help.fix("iphone"))
        assertEquals("iPhone", help.fix("Iphone", true))
        assertEquals("NASA", help.fix("nasa"))
        assertNull(help.fix("Nasa"))
        assertEquals("iPhone", help.suggest("Ipho").first())
    }

    @Test fun aRareWordIsKeptButTheEverydayWordIsOffered() {
        val help = helper()
        assertNull(help.fix("fro"))
        assertTrue("from" in help.suggest("fro", 3))
        assertFalse("never for a common word", "from" in help.suggest("form", 5))
    }

    @Test fun theBundledListHoldsMoreThanAHundredThousandWords() {
        val words = File("src/main/assets/${SwipeLexicon.ASSET}").inputStream().use(SwipeLexicon::read).words
        assertTrue("${words.size}", words.count { !it.word.endsWith("'s") } >= 100_000)
        assertEquals("no word twice", words.size, words.map { it.word.lowercase() }.toSet().size)
    }

    @Test fun everyCopiedTextGetsAColorByWhatItIs() {
        mapOf("https://example.com/a?b=1" to ClipColor.BLUE, "www.example.org" to ClipColor.BLUE, "example.com" to ClipColor.BLUE,
            "someone@example.com" to ClipColor.GREEN, "(555) 010-1234" to ClipColor.GREEN, "+1 555 010 1234" to ClipColor.GREEN,
            "482913" to ClipColor.AMBER, "$1,249.99" to ClipColor.AMBER, "01/02/2027" to ClipColor.AMBER, "6:21" to ClipColor.AMBER,
            "See you at 6" to ClipColor.PURPLE, "Look at https://example.com now" to ClipColor.PURPLE, "ok.then" to ClipColor.PURPLE,
            "1".repeat(20_000) to ClipColor.PURPLE)
            .forEach { (text, color) -> assertEquals(text.take(40), color, ClipColor.of(text)) }
        val now = 1_000_000L
        val kept = requireNotNull(ClipboardCollection().capture("example.com", now))
        assertEquals(ClipColor.BLUE, kept.items.single().color)
        val changed = kept.color(kept.items.single().id, ClipColor.RED)
        assertEquals("a color that the person chose stays", ClipColor.RED, requireNotNull(changed.capture("example.com", now + 5)).items.single().color)
    }

    @Test fun theKeyboardIsWhiteUntilThePersonChoosesOtherwise() {
        assertEquals(Look.LIGHT, KeyboardChoices().look)
        assertEquals("an old value nobody chose", Look.LIGHT, KeyboardSettings.read(mapOf("look" to "PHONE")).look)
        assertEquals("an old value somebody chose", Look.DARK, KeyboardSettings.read(mapOf("look" to "DARK")).look)
        val chosen = KeyboardChoices(look = Look.PHONE)
        assertEquals(chosen, KeyboardSettings.read(KeyboardSettings.write(chosen)))
        fun light(c: androidx.compose.ui.graphics.Color): Double {
            fun part(v: Float) = if (v <= .04045f) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4)
            return .2126 * part(c.red) + .7152 * part(c.green) + .0722 * part(c.blue)
        }
        fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double {
            val x = light(a); val y = light(b)
            return (maxOf(x, y) + .05) / (minOf(x, y) + .05)
        }
        Accent.entries.forEach { accent -> listOf(false, true).forEach { dark ->
            val c = keyboardColors(accent, dark)
            if (!dark) assertEquals(androidx.compose.ui.graphics.Color.White, c.board)
            listOf(c.board, c.key, c.special, c.page, c.raised).forEach { ground ->
                assertTrue("$accent $dark text", contrast(c.onKey, ground) >= 7)
                assertTrue("$accent $dark soft text", contrast(c.soft, ground) >= 4.5)
                // No brown: red, green and blue stay close, and blue is never the weakest.
                assertTrue("$accent $dark tone", ground.blue >= ground.red)
            }
            assertTrue(contrast(c.onAccent, c.accent) >= 4.5 && contrast(c.onTint, c.tint) >= 4.5)
        } }
    }
}
