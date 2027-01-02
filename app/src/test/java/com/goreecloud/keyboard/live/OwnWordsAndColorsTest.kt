package com.goreecloud.keyboard.live

import androidx.compose.ui.graphics.Color
import com.goreecloud.keyboard.boardColors
import com.goreecloud.keyboard.clipShade
import com.goreecloud.keyboard.clipboard.ClipColor
import com.goreecloud.keyboard.clipboard.ClipboardCollection
import com.goreecloud.keyboard.pageColors
import com.goreecloud.keyboard.settings.Accent
import com.goreecloud.keyboard.settings.KeyboardChoices
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.settings.Style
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
        assertEquals(Style.WHITE, KeyboardChoices().style)
        fun read(vararg old: Pair<String, String>) = KeyboardSettings.read(mapOf(*old))
        assertEquals("an old value nobody chose", KeyboardChoices(), read("look" to "PHONE"))
        assertEquals("an old value somebody chose", Style.NIGHT, read("look" to "DARK").style)
        assertEquals(Style.NIGHT, read("shade" to "DARK").style)
        assertTrue(read("shade" to "PHONE").let { it.style == Style.WHITE && it.nightWithPhone })
        assertEquals(KeyboardChoices(), read("shade" to "LIGHT"))
    }

    private fun light(c: Color): Double {
        fun part(v: Float) = if (v <= .04045f) v / 12.92 else Math.pow((v + .055) / 1.055, 2.4)
        return .2126 * part(c.red) + .7152 * part(c.green) + .0722 * part(c.blue)
    }
    private fun contrast(a: Color, b: Color): Double { val x = light(a); val y = light(b); return (maxOf(x, y) + .05) / (minOf(x, y) + .05) }

    @Test fun everyColorCanBeReadInEveryStyle() {
        val problems = ArrayList<String>()
        fun need(name: String, ink: Color, ground: Color, least: Double) { val c = contrast(ink, ground); if (c < least) problems += "$name %.2f".format(c) }
        Accent.entries.forEach { accent ->
            Style.entries.map { it.label to boardColors(accent, it) }.plus(listOf("page" to pageColors(accent, false), "dark page" to pageColors(accent, true))).forEach { (style, c) ->
                val name = "$accent $style"
                listOf(c.board, c.key, c.special).forEach { ground -> need("$name text", c.onKey, ground, 4.5); need("$name soft", c.soft, ground, 4.5) }
                need("$name accent text", c.onAccent, c.accent, 4.5)
                need("$name tint text", c.onTint, c.tint, 4.5)
                need("$name ribbon", c.accent, c.key, 3.0)
                need("$name page", c.onKey.takeIf { style.endsWith("page") } ?: if (c.dark) Color.White else Color.Black, c.raised, 4.5)
            }
            assertEquals(Color.White, boardColors(accent, Style.WHITE).board)
        }
        assertEquals(problems.joinToString("\n"), 0, problems.size)
        ClipColor.entries.forEach { color -> listOf(false, true).forEach { dark ->
            val (ground, ink) = clipShade(color, dark)
            assertTrue("$color $dark", contrast(ink, ground) >= 4.5 && contrast(if (dark) Color.White else Color(0xFF1A1C1E), ground) >= 7)
        } }
    }
}
