package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.swipe.SwipeDecoder
import com.goreecloud.keyboard.swipe.SwipeLayout
import com.goreecloud.keyboard.swipe.SwipeLexicon
import com.goreecloud.keyboard.swipe.SwipePoint
import com.goreecloud.keyboard.swipe.SwipeWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TypingControllerTest {
    private class FakeEditor(var text: String = "", var cursor: Int = text.length) : EditorPort {
        var selection = false
        var reads = 0
        var broken = false
        var refuseCommit = false
        var partialCommit = false
        override fun before(count: Int): String? { reads++; return if (broken) null else text.substring(maxOf(0, cursor - count), cursor) }
        override fun after(count: Int): String? { reads++; return if (broken) null else text.substring(cursor, minOf(text.length, cursor + count)) }
        override fun hasSelection() = selection
        override fun commit(text: String): Boolean {
            if (refuseCommit) return false
            this.text = this.text.substring(0, cursor) + text + this.text.substring(cursor); cursor += text.length; return !partialCommit
        }
        override fun replaceBefore(count: Int, text: String): Boolean {
            if (count > cursor) return false
            this.text = this.text.substring(0, cursor - count) + text + this.text.substring(cursor); cursor += text.length - count; return true
        }
        override fun moveBy(characters: Int): Boolean { cursor = (cursor + characters).coerceIn(0, text.length); return true }
    }

    private val lexicon = SwipeLexicon(listOf("the" to 222, "I" to 196, "to" to 190, "don't" to 185, "at" to 180, "too" to 170, "hello" to 150,
        "help" to 149, "English" to 144, "dinner" to 120, "tomorrow" to 120, "tom" to 100).map { SwipeWord(it.first, it.second) })
    private val language = Language(tinyModel(*NEXT))
    private val everything = TypingRules(swipe = true, suggest = true, fix = true, prose = true, readsNearby = true)

    private fun controller(editor: FakeEditor, rules: TypingRules = everything) = TypingController { editor }.apply {
        words = WordHelper(lexicon, language = language); decoder = SwipeDecoder(lexicon, SwipeLayout.qwerty()); start(rules)
    }
    private fun path(word: String): List<SwipePoint> {
        val centers = SwipeLayout.qwerty().centers
        val keys = word.map { centers.getValue(it) }
        return keys.zipWithNext().flatMap { (a, b) -> (0..8).map { SwipePoint(a.x + (b.x - a.x) * it / 8, a.y + (b.y - a.y) * it / 8) } }
    }
    private fun TypingController.type(text: String) = text.forEach { if (it == ' ') space(0) else character(it.toString()) }

    @Test fun swipedWordsGetSpacesAndUndoRestoresTheText() {
        val editor = FakeEditor("Dinner")
        val typing = controller(editor)
        assertTrue(typing.swipe(path("at"), Casing.AS_LISTED))
        assertEquals("Dinner at", editor.text)
        assertTrue(typing.swipe(path("hello"), Casing.AS_LISTED))
        assertEquals("Dinner at hello", editor.text)
        assertTrue(typing.undo())
        assertEquals("Dinner at", editor.text)
        assertFalse("only the last word is undone", typing.undo())
    }

    @Test fun anotherWordReplacesTheSwipedOne() {
        val editor = FakeEditor("go ")
        val typing = controller(editor)
        typing.swipe(path("to"), Casing.AS_LISTED)
        val other = typing.strip.chips.indexOfFirst { it?.text == "too" }
        assertTrue(typing.choose(other))
        assertEquals("go too", editor.text)
        assertEquals("too", typing.strip.chips[1]?.text)
        assertTrue(typing.undo())
        assertEquals("go ", editor.text)
    }

    @Test fun aLetterAfterASwipeStartsANewWordButPunctuationDoesNot() {
        val editor = FakeEditor()
        val typing = controller(editor)
        typing.swipe(path("hello"), Casing.CAPITAL)
        typing.character(",")
        assertEquals("Hello,", editor.text)
        typing.swipe(path("hello"), Casing.UPPER)
        typing.character("a")
        assertEquals("Hello, HELLO a", editor.text)
    }

    @Test fun aSwipeIsNotUndoneAfterTheTextChanged() {
        val editor = FakeEditor()
        val typing = controller(editor)
        typing.swipe(path("hello"), Casing.AS_LISTED)
        editor.text = "other text"; editor.cursor = 10
        assertFalse(typing.undo())
        assertEquals("other text", editor.text)
        typing.swipe(path("hello"), Casing.AS_LISTED)
        editor.cursor = 3
        typing.selectionChanged()
        assertFalse(typing.choose(0))
        assertEquals("other text hello", editor.text)
    }

    @Test fun slipsAreFixedAndDeleteBringsBackWhatWasTyped() {
        val editor = FakeEditor()
        val typing = controller(editor)
        typing.type("teh ")
        assertEquals("the ", editor.text)
        assertEquals(Chip("teh", ChipKind.KEEP_TYPED), typing.strip.chips[0])
        assertTrue(typing.undo())
        assertEquals("teh ", editor.text)
        typing.type("dont english i ")
        assertEquals("teh don't English I ", editor.text)
    }

    @Test fun namesCodesAndUnknownFieldsAreLeftAlone() {
        val editor = FakeEditor("see ")
        val typing = controller(editor)
        typing.type("Teh teh2 x_teh ")
        assertEquals("see Teh teh2 x_teh ", editor.text)
        val plain = FakeEditor()
        val off = controller(plain, TypingRules(readsNearby = true))
        off.type("teh  ")
        assertEquals("teh  ", plain.text)
        assertTrue(off.strip.chips.isEmpty())
        assertFalse(off.swipe(path("hello"), Casing.AS_LISTED))
    }

    @Test fun privateFieldsAreNeverRead() {
        val editor = FakeEditor("secret")
        val typing = controller(editor, TypingRules())
        editor.reads = 0
        typing.type("a b ")
        typing.swipe(path("hello"), Casing.AS_LISTED); typing.undo(); typing.deleteOne(); typing.deleteWords(3); typing.moveCursor(-2)
        typing.selectionChanged(); typing.refresh()
        assertEquals("secreta b ", editor.text)
        assertEquals(0, editor.reads)
        assertTrue(typing.strip.chips.isEmpty())
    }

    @Test fun twoQuickSpacesMakeAFullStop() {
        val editor = FakeEditor("hello")
        val typing = controller(editor)
        typing.space(1000); typing.space(1300)
        assertEquals("hello. ", editor.text)
        typing.space(1400)
        assertEquals("hello.  ", editor.text)
        val slow = FakeEditor("hello")
        controller(slow).apply { space(1000); space(1900) }
        assertEquals("hello  ", slow.text)
    }

    @Test fun choosingFinishesTheWord() {
        val editor = FakeEditor("see you ")
        val typing = controller(editor)
        typing.type("tom")
        assertEquals(Chip("tom", ChipKind.MAIN), typing.strip.chips[1])
        assertTrue(typing.choose(typing.strip.chips.indexOfFirst { it?.text == "tomorrow" }))
        assertEquals("see you tomorrow ", editor.text)
    }

    @Test fun suggestionsStopInsideAWordAndWithASelection() {
        val editor = FakeEditor("tomorrow", 3)
        val typing = controller(editor)
        typing.refresh()
        assertTrue(typing.strip.chips.isEmpty())
        editor.cursor = 8; editor.selection = true
        typing.refresh()
        assertTrue(typing.strip.chips.isEmpty())
    }

    @Test fun wordsCanBeDeletedBySlidingAndReturned() {
        val editor = FakeEditor("one two  three")
        val typing = controller(editor)
        typing.deleteWords(2)
        assertEquals("one ", editor.text)
        typing.deleteWords(1)
        assertEquals("one two  ", editor.text)
        typing.deleteWords(9)
        assertEquals("", editor.text)
        typing.deleteWords(0)
        assertEquals("one two  three", editor.text)
        typing.endDeleteWords()
        typing.deleteWords(1)
        assertEquals("one two  ", editor.text)
    }

    @Test fun emojiAreOneStepForDeleteAndForTheCursor() {
        val editor = FakeEditor("a👨‍👩‍👧é")
        val typing = controller(editor)
        typing.moveCursor(-1)
        assertEquals(editor.text.length - 1, editor.cursor)
        assertTrue(typing.deleteOne())
        assertTrue(editor.text.startsWith("a") && editor.text.length < "a👨‍👩‍👧é".length)
        typing.moveCursor(-50)
        assertEquals(0, editor.cursor)
        typing.moveCursor(50)
        assertEquals(editor.text.length, editor.cursor)
    }

    @Test fun anEditorThatSaysNothingStillTakesText() {
        val editor = FakeEditor().apply { broken = true }
        val typing = controller(editor)
        typing.type("teh ")
        assertTrue(typing.swipe(path("hello"), Casing.AS_LISTED))
        assertEquals("teh hello", editor.text)
        assertFalse(typing.undo())
        assertFalse(typing.deleteOne())
    }

    @Test fun staleSuggestionCannotReplaceNewlyTypedText() {
        val editor = FakeEditor("tom")
        val typing = controller(editor)
        typing.refresh()
        val shown = typing.strip
        val index = shown.chips.indexOfFirst { it?.text == "tomorrow" }
        assertTrue(index >= 0)
        typing.character("a")
        assertFalse(typing.choose(index, shown))
        assertEquals("toma", editor.text)
    }

    @Test fun unreportedEditorMutationAndSelectionBlockSuggestion() {
        val editor = FakeEditor("tom")
        val typing = controller(editor)
        typing.refresh()
        val shown = typing.strip
        val index = shown.chips.indexOfFirst { it?.text == "tomorrow" }
        editor.text = "tomorrow"; editor.cursor = 3
        assertFalse(typing.choose(index, shown))
        assertEquals("tomorrow", editor.text)
        editor.text = "tom"; editor.cursor = 3; typing.refresh()
        editor.selection = true
        assertFalse(typing.choose(index))
        assertEquals("tom", editor.text)
    }

    @Test fun rejectedWordRestoreDoesNotLoseThePendingFragment() {
        val editor = FakeEditor("one two")
        val typing = controller(editor)
        typing.deleteWords(1)
        editor.refuseCommit = true
        typing.deleteWords(0)
        assertEquals("one ", editor.text)
        editor.refuseCommit = false
        typing.deleteWords(0)
        assertEquals("one two", editor.text)
    }

    @Test fun ambiguousWordRestoreIsNotReplayed() {
        val editor = FakeEditor("one two")
        val typing = controller(editor)
        typing.deleteWords(1)
        editor.partialCommit = true
        typing.deleteWords(0)
        assertEquals("one two", editor.text)
        editor.partialCommit = false
        typing.deleteWords(0)
        assertEquals("one two", editor.text)
    }

    @Test fun nextWordPreviewIsGatedAndDoesNotEdit() {
        val editor = FakeEditor("see you ")
        val typing = controller(editor, everything.copy(predict = true))
        assertEquals(listOf("soon", "tomorrow", "later"), typing.nextWordPreview())
        assertEquals("see you ", editor.text)
        assertTrue(typing.strip.chips.isEmpty())
        editor.selection = true
        assertTrue(typing.nextWordPreview().isEmpty())
        editor.selection = false
        editor.text = "see you now"; editor.cursor = 8
        assertTrue(typing.nextWordPreview().isEmpty())
        editor.broken = true
        assertTrue(typing.nextWordPreview().isEmpty())
        editor.broken = false
        editor.reads = 0
        typing.start(TypingRules())
        assertTrue(typing.nextWordPreview().isEmpty())
        assertEquals(0, editor.reads)
        typing.start(TypingRules(readsNearby = true, prose = true))
        assertTrue(typing.nextWordPreview().isEmpty())
        assertEquals(0, editor.reads)
    }

    @Test fun livePredictionCommitsOnlyTheChosenWord() {
        val editor = FakeEditor("see you")
        val typing = controller(editor, everything.copy(predict = true))
        typing.space(1000)
        assertEquals("the most likely word is in the middle", listOf("tomorrow", "soon", "later"), typing.strip.chips.map { it?.text })
        val shown = typing.strip
        assertTrue(typing.choose(1, shown))
        assertEquals("see you soon ", editor.text)
        assertFalse(typing.choose(1, shown))
        assertEquals("see you soon ", editor.text)
    }

    @Test fun grammarRequiresExplicitSelectionAndRevalidates() {
        val editor = FakeEditor("I is ")
        val typing = controller(editor, everything.copy(grammar = true))
        typing.refresh()
        assertEquals("I is ", editor.text)
        assertEquals(ChipKind.GRAMMAR, typing.strip.chips.first()?.kind)
        val shown = typing.strip
        editor.text = "He are "; editor.cursor = editor.text.length
        assertFalse(typing.choose(0, shown))
        assertEquals("He are ", editor.text)
        typing.refresh()
        assertTrue(typing.choose(0))
        assertEquals("He is ", editor.text)
        assertTrue(typing.undo())
        assertEquals("He are ", editor.text)
    }

    @Test fun grammarAndPredictionsNeverReadPrivateText() {
        val editor = FakeEditor("I is ")
        val typing = controller(editor, TypingRules())
        editor.reads = 0
        typing.refresh()
        assertTrue(typing.strip.chips.isEmpty())
        assertFalse(typing.choose(0))
        assertEquals(0, editor.reads)
    }

    private fun chosen(text: String, word: String): Pair<FakeEditor, TypingController> {
        val editor = FakeEditor(text)
        val typing = controller(editor)
        typing.edited()
        assertTrue(typing.choose(typing.strip.chips.indexOfFirst { it?.text == word }))
        return editor to typing
    }

    @Test fun punctuationTakesThePlaceOfTheSpaceAfterASuggestion() {
        listOf(".", ",", "?", "!").forEach { mark ->
            val (editor, typing) = chosen("tomor", "tomorrow")
            assertEquals("tomorrow ", editor.text)
            assertTrue(typing.character(mark))
            assertEquals("tomorrow$mark", editor.text)
            typing.character(mark)
            assertEquals("only our own space is taken", "tomorrow$mark$mark", editor.text)
        }
        val (editor, typing) = chosen("tomor", "tomorrow")
        typing.type(":)")
        assertEquals("tomorrow :)", editor.text)
    }

    @Test fun aSpaceTypedByThePersonStays() {
        val editor = FakeEditor()
        val typing = controller(editor)
        typing.type("hello ")
        typing.character(".")
        assertEquals("hello .", editor.text)
    }

    @Test fun theSpaceAfterASuggestionIsNotDoubledAndStillMakesAFullStop() {
        val (editor, typing) = chosen("tomor", "tomorrow")
        typing.space(1_000)
        assertEquals("tomorrow ", editor.text)
        typing.space(1_200)
        assertEquals("tomorrow. ", editor.text)
        val (second, later) = chosen("tomor", "tomorrow")
        later.space(1_000)
        later.space(5_000)
        assertEquals("a slow second space is an ordinary one", "tomorrow  ", second.text)
    }

    @Test fun aMovedCursorOrSelectionLeavesTheSuggestedSpaceAlone() {
        val (editor, typing) = chosen("tomor", "tomorrow")
        editor.cursor = 3
        typing.selectionChanged()
        editor.cursor = editor.text.length
        typing.selectionChanged()
        typing.character(".")
        assertEquals("tomorrow .", editor.text)
        val (other, selecting) = chosen("tomor", "tomorrow")
        other.selection = true
        selecting.space(0)
        assertEquals("tomorrow  ", other.text)
    }

    @Test fun slipsAreFixedBeforePunctuationAndDeleteBringsThemBack() {
        listOf(".", ",", "?", "!", ";", ":").forEach { mark ->
            val editor = FakeEditor()
            val typing = controller(editor)
            typing.type("teh$mark")
            assertEquals("the$mark", editor.text)
            assertEquals("teh", typing.strip.chips[0]?.text)
            assertTrue(typing.undo())
            assertEquals("teh$mark", editor.text)
            assertFalse(typing.undo())
        }
    }

    @Test fun webAddressesKeepWhatWasTyped() {
        val editor = FakeEditor("see ")
        val typing = controller(editor)
        typing.type("teh.")
        assertEquals("see the.", editor.text)
        typing.type("com")
        assertEquals("see teh.com", editor.text)
        val path = FakeEditor()
        controller(path).type("teh:/")
        assertEquals("teh:/", path.text)
        val joined = FakeEditor()
        controller(joined).type("teh,at")
        assertEquals("a forgotten space is not an address", "the,at", joined.text)
    }

    @Test fun punctuationFixesFollowTheSameLimits() {
        fun after(rules: TypingRules, typed: String, start: String = ""): String {
            val editor = FakeEditor(start)
            controller(editor, rules).type(typed)
            return editor.text
        }
        assertEquals("teh.", after(everything.copy(fix = false), "teh."))
        assertEquals("teh.", after(everything.copy(prose = false), "teh."))
        assertEquals("a name inside a sentence", "see Teh.", after(everything, "Teh.", "see "))
        assertEquals("part of a path", "/teh.", after(everything, "teh.", "/"))
        val private = FakeEditor()
        controller(private, TypingRules()).type("teh.")
        assertEquals("teh.", private.text)
        assertEquals("a private field is never read", 0, private.reads)
    }

    private fun learner(editor: FakeEditor, patterns: Patterns, rules: TypingRules = everything.copy(predict = true, learn = true)) = controller(editor, rules).apply {
        words = WordHelper(lexicon, language = Language(tinyModel(*NEXT), patterns = patterns)); start(rules)
    }

    @Test fun finishedWordsAreCountedWhenTheNextOneComes() {
        val patterns = Patterns()
        val editor = FakeEditor()
        val typing = learner(editor, patterns)
        repeat(3) { typing.type("help the zorbix. ") }
        typing.start(TypingRules())
        assertEquals(listOf("zorbix"), patterns.ownWords())
        assertEquals("zorbix", patterns.next("help", "the").first())
        typing.start(everything.copy(predict = true, learn = true))
        typing.type("help the ")
        assertEquals("what this person writes here comes first", "zorbix", typing.nextWordPreview().first())
    }

    @Test fun aCapitalAloneDoesNotHideTheNextWords() {
        val editor = FakeEditor()
        val typing = TypingController { editor }.apply { words = WordHelper(lexicon, language = Language(tinyModel("^ i\tam", "i\tam"))); start(everything.copy(predict = true)) }
        typing.type("i ")
        assertEquals("I ", editor.text)
        assertEquals(listOf("am"), typing.strip.chips.map { it?.text })
        assertTrue(typing.choose(0))
        assertEquals("I am ", editor.text)
        val other = FakeEditor()
        controller(other).apply { type("i "); assertTrue(undo()) }
        assertEquals("i ", other.text)
    }

    @Test fun nothingIsCountedWhereItIsNotAllowed() {
        val patterns = Patterns()
        listOf(TypingRules(), everything.copy(predict = true), everything.copy(prose = false)).forEach { rules ->
            val typing = learner(FakeEditor(), patterns, rules)
            typing.type("help the zorbix. see you ")
            typing.swipe(path("hello"), Casing.AS_LISTED)
            typing.start(TypingRules())
            assertTrue(patterns.isEmpty)
        }
    }

    @Test fun whatIsTakenBackIsNotCountedAndNotFixedAgain() {
        val patterns = Patterns()
        val editor = FakeEditor()
        val typing = learner(editor, patterns)
        typing.swipe(path("hello"), Casing.AS_LISTED)
        assertTrue(typing.undo())
        typing.start(everything.copy(predict = true, learn = true))
        assertTrue("an undone swipe leaves nothing", patterns.isEmpty)
        typing.type("teh ")
        assertEquals("the ", editor.text)
        assertTrue(typing.undo())
        typing.type("teh ")
        assertEquals("the person meant it", "teh teh ", editor.text)
        typing.type("at ")
        assertTrue(patterns.knows("teh"))
        val quiet = FakeEditor()
        controller(quiet).apply { type("teh "); undo(); type("teh ") }
        assertEquals("also without learning, until the keyboard ends", "teh teh ", quiet.text)
    }

    @Test fun joinedWordsAndHyphensWorkInTheEditor() {
        val list = SwipeLexicon(listOf("the" to 222, "to" to 190, "open" to 160, "source" to 150, "detect" to 115, "open-source" to 100).map { SwipeWord(it.first, it.second) })
        val editor = FakeEditor("I want ")
        val typing = TypingController { editor }.apply { words = WordHelper(list); start(everything) }
        typing.type("todetect ")
        assertEquals("I want to detect ", editor.text)
        assertTrue(typing.undo())
        assertEquals("I want todetect ", editor.text)
        editor.text = "it is open source"; editor.cursor = editor.text.length
        typing.edited()
        val join = typing.strip.chips.indexOfFirst { it?.kind == ChipKind.JOIN }
        assertEquals("open-source", typing.strip.chips[join]?.text)
        assertTrue(typing.choose(join))
        assertEquals("it is open-source ", editor.text)
        typing.type("open-s")
        assertTrue(typing.choose(typing.strip.chips.indexOfFirst { it?.text == "open-source" }))
        assertEquals("it is open-source open-source ", editor.text)
    }

    @Test fun nothingHappensWithoutAnEditor() {
        val typing = TypingController { null }.apply { start(everything) }
        assertFalse(typing.character("a")); assertFalse(typing.space(0)); assertFalse(typing.undo()); assertFalse(typing.choose(0))
        assertNull(typing.strip.chips.firstOrNull())
    }

    @Test fun wordAtEndKnowsWhereWordsBegin() {
        mapOf("say hello" to "hello", "don't" to "don't", "a1b" to "", "x@home" to "", "(yes" to "yes", "naïve" to "", "" to "", "end " to "")
            .forEach { (text, word) -> assertEquals(text, word, TypingController.wordAtEnd(text)) }
        assertTrue(TypingController.sentenceStart("Done. ")); assertTrue(TypingController.sentenceStart("a\n")); assertFalse(TypingController.sentenceStart("and "))
    }

    private companion object {
        val NEXT = arrayOf("good\tmorning night luck", "how are\tyou things", "i am\tgoing ready sorry", "let me\tknow check see",
            "see\tyou the if", "see you\tsoon tomorrow later", "thank you\tfor so again")
    }
}
