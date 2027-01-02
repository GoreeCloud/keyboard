package com.goreecloud.keyboard.live

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.goreecloud.keyboard.EditorPolicy
import com.goreecloud.keyboard.settings.KeyboardChoices
import com.goreecloud.keyboard.swipe.SwipeLexicon
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiAndRulesTest {
    private fun asset(name: String) = listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name")).first { it.isFile }.inputStream()
    private fun rules(type: Int, options: Int = 0) = typingRules(type, EditorPolicy.from(type, options), KeyboardChoices())

    @Test fun emojiAreFoundByOrdinaryWords() {
        val catalog = asset(EmojiCatalog.ASSET).use { EmojiCatalog.read(it) { true } }
        assertEquals(9, catalog.groups.size)
        assertTrue("🍕" in catalog.search("pizza")); assertTrue("🎂" in catalog.search("birthday cake")); assertTrue("🐱" in catalog.search("cat"))
        assertTrue("whole words come first", catalog.search("cat").take(8).all { it != "🎓" })
        assertTrue(catalog.search("  ").isEmpty()); assertTrue(catalog.search("qqqq").isEmpty())
        assertTrue(asset(EmojiCatalog.ASSET).use { EmojiCatalog.read(it) { text -> text != "🍕" } }.search("pizza").none { it == "🍕" })
    }

    @Test fun recentEmojiStayShortAndSafe() {
        val recent = RecentEmoji.add(RecentEmoji.STARTERS, "👍")
        assertEquals("👍", recent.first()); assertEquals(RecentEmoji.STARTERS.size, recent.size)
        assertEquals(recent, RecentEmoji.decode(RecentEmoji.encode(recent)))
        assertEquals(RecentEmoji.STARTERS, RecentEmoji.decode(null)); assertEquals(RecentEmoji.STARTERS, RecentEmoji.decode("x".repeat(300)))
    }

    @Test fun privateAndNumberFieldsGetNoHelp() {
        val text = InputType.TYPE_CLASS_TEXT
        listOf(text or InputType.TYPE_TEXT_VARIATION_PASSWORD, text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD, InputType.TYPE_CLASS_DATETIME, 0)
            .forEach { assertEquals(TypingRules(), rules(it)) }
        assertEquals(TypingRules(), rules(text, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))
    }

    @Test fun addressesKeepWhatWasTyped() {
        val mail = rules(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        assertTrue(mail.swipe); assertFalse(mail.fix || mail.suggest || mail.prose)
        val quiet = rules(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        assertTrue(quiet.prose); assertFalse(quiet.fix || quiet.suggest)
        val usual = TypingRules(swipe = true, suggest = true, fix = true, prose = true, readsNearby = true, predict = true, grammar = true, learn = true)
        assertEquals(usual, rules(InputType.TYPE_CLASS_TEXT))
        val plain = EditorPolicy.from(InputType.TYPE_CLASS_TEXT, 0)
        listOf(KeyboardChoices(learn = false), KeyboardChoices(privately = true)).forEach { assertFalse(typingRules(InputType.TYPE_CLASS_TEXT, plain, it).learn) }
        assertFalse(mail.learn || quiet.learn)
        assertEquals(usual.copy(predict = false), typingRules(InputType.TYPE_CLASS_TEXT, plain, KeyboardChoices(predict = false)))
    }

    @Test fun ownWordsAndTopicsCanBeSwipedAndAreKept() {
        val base = SwipeLexicon(listOf(com.goreecloud.keyboard.swipe.SwipeWord("the", 222), com.goreecloud.keyboard.swipe.SwipeWord("Smith", 90)))
        val all = TypingData.withPersonal(base, setOf("goree", "smith"), setOf("proxmox", "the"))
        assertEquals(mapOf("the" to 222, "goree" to 170, "Smith" to 170, "smith" to 169, "proxmox" to 100), all.words.associate { it.word to it.frequency })
        assertNull(WordHelper(all).fix("goree")); assertNull("saved in small letters", WordHelper(all).fix("smith")); assertEquals("Smith", WordHelper(all).suggest("smith").first())
        assertEquals("Smith", WordHelper(TypingData.withPersonal(base, setOf("Smith"), emptySet())).fix("smith"))
        assertTrue(base === TypingData.withPersonal(base, emptySet(), emptySet()))
    }

    @Test fun theBundledListHelpsWithoutChangingGoodWords() {
        val helper = asset(SwipeLexicon.ASSET).use { WordHelper(SwipeLexicon.read(it), setOf("goree", "zyxt")) }
        mapOf("teh" to "the", "dont" to "don't", "im" to "I'm", "i" to "I", "recieve" to "receive", "tomorow" to "tomorrow",
            "wierd" to "weird", "becuase" to "because", "thier" to "their", "friday" to "Friday").forEach { (typed, word) -> assertEquals(typed, word, helper.fix(typed)) }
        listOf("the", "well", "were", "its", "march", "will", "mark", "app", "grandma", "Goree", "zyxt", "lol", "OK", "NASA", "Kaylee").forEach { assertNull(it, helper.fix(it)) }
        assertEquals("tomorrow", helper.suggest("tomo").first())
        assertEquals("Tomorrow", helper.suggest("Tomorr").first())
        assertTrue(helper.suggest("123").isEmpty())
        // Each key press may ask about a new word. This must stay far below the time of one screen frame (16 ms).
        val slips = listOf("becuase", "tomorow", "wierd", "recieve", "definately", "goverment", "seperate", "untill", "sucess", "adress")
        repeat(20) { slips.forEach { helper.fix(it) } }
        // The middle of many rounds, so that another program on the computer does not decide.
        val average = (1..41).map { val before = System.nanoTime(); slips.forEach { helper.forget(); helper.fix(it) }; (System.nanoTime() - before) / 1e7 }.sorted()[20]
        println("HELP $average ms for one unknown word")
        assertTrue("$average ms", average < 12)
    }
}
