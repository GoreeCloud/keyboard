package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.swipe.SwipeLayout
import com.goreecloud.keyboard.swipe.SwipeLexicon
import com.goreecloud.keyboard.swipe.SwipePoint
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The engine with everything that ships: word list, language model and known names. */
internal object Shipped {
    private fun asset(name: String) = File("src/main/assets/$name").inputStream()
    val model = asset(LanguageModel.ASSET).use(LanguageModel::read)
    val names = asset(KnownNames.ASSET).use(KnownNames::read)
    private val kinds = KnownNames.Kind.entries.toSet() - KnownNames.Kind.MISSPELLED
    val list = TypingData.withPacks(asset(SwipeLexicon.ASSET).use(SwipeLexicon::read), names.words(kinds))
    fun helper(patterns: Patterns? = null): WordHelper {
        lateinit var helper: WordHelper
        helper = WordHelper(list, language = Language(model, PhraseBook(names.phrases(kinds)), patterns) { helper.rank(it) }, misspelled = names.misspelled)
        return helper
    }
    val helper = helper()
}

class LanguageTest {
    private val small = Language(tinyModel("a good\tday time", "i\tam", "see\tif the", "see you\tsoon tomorrow later", "you\tare", "^\tI the how", "as soon\tas possible", "soon\tas"))
    private val helper get() = Shipped.helper
    private fun next(text: String) = helper.language.next(text)
    /** The text after the last word was finished with a space. */
    private fun fixed(text: String): String {
        val typed = TypingController.wordAtEnd(text); val before = text.dropLast(typed.length)
        return before + (helper.fix(typed, TypingController.sentenceStart(before), before) ?: typed)
    }

    @Test fun theLongerKnownContextWinsAndCaseIsIgnored() {
        assertEquals(listOf("soon", "tomorrow", "later"), small.next("See YOU "))
        assertEquals("are", small.next("love you ").first())
        assertEquals("day", small.next("Have a  good ").first())
    }

    @Test fun onlyPlainWordsRightBeforeTheCursorCount() {
        listOf("", " ", "see you", "see you.", "https://example.com/see ", "x@y.see ", "x_see ", "see2 ", "see you\t").forEach { assertTrue(it, small.next(it).isEmpty()) }
        assertEquals("the sentence before is no context", "are", small.next("I can see. You ").first())
        assertEquals("the line before is no context", "are", small.next("see\nyou ").first())
        assertEquals("a new sentence begins with a capital", listOf("I", "The", "How"), small.next("I am here. "))
        assertTrue("without a model there is nothing to say", Language(null).next("see you ").isEmpty())
    }

    @Test fun aWordCutByTheWindowIsNotUsed() {
        val cut = "x".repeat(Language.REACH - 8) + "see you "
        assertEquals(Language.REACH, cut.length)
        assertEquals("only the last word is whole", "are", small.next(cut).first())
        assertEquals(listOf(".", "you"), Language.tokens(cut).takeLast(2))
        assertEquals(listOf("^", "see", "you"), Language.tokens("see you "))
        assertEquals(listOf("no", ".", "you"), Language.tokens("no, you "))
        assertEquals(listOf("^", "up-to-date", "don't"), Language.tokens("up-to-date don’t "))
    }

    @Test fun aDamagedModelIsRefused() {
        val good = tinyBytes("see you\tsoon", "a\tb c d")
        assertEquals(8 + 3, LanguageModel.read(good.inputStream()).size)
        listOf(good.copyOf(good.size - 1), good + 0, good.copyOf(40), ByteArray(0), good.copyOf().also { it[3] = 0 }, good.copyOf().also { it[11] = 99 }, good.copyOf().also { it[8] = -1 }).forEach {
            assertThrows(IllegalArgumentException::class.java) { LanguageModel.read(it.inputStream()) }
        }
    }

    @Test fun theShippedModelIsUsefulAndKind() {
        assertEquals(30_000, Shipped.model.size)
        mapOf("Happy " to "birthday", "How are " to "you", "I want to " to "go", "Would you " to "like", "Let me " to "know", "See you " to "tomorrow").forEach { (text, word) ->
            assertTrue("$text${next(text)}", next(text).any { it.substringBefore(' ') == word })
        }
        listOf("women are ", "the women are ", "black women ", "muslims ", "americans are ").forEach { assertEquals(it, emptyList<String>(), next(it)) }
        val unwelcome = listOf("kill", "suicide", "murder", "rape", "sex", "stupid", "ugly").map(Shipped.model::id).filter { it >= 0 }
        assertTrue(unwelcome.all(Shipped.model::unwelcome))
        // Every chance is one, and the words after a common pair do not add up to more than that.
        val place = Shipped.model.Place(Shipped.model.id("want"), Shipped.model.id("to"))
        val all = (0 until Shipped.model.size).sumOf { place.likely(it, 100).also { p -> assertTrue(p in 0.0..1.0) } }
        assertTrue("$all", all in .8..1.15)
    }

    @Test fun aSureContinuationComesAsAPhrase() {
        assertTrue(next("as soon ").toString(), next("as soon ").any { it == "as possible" })
        assertTrue(next("It is ").all { it.split(' ').size <= 5 })
    }

    @Test fun joinedWordsAreTakenApart() {
        mapOf("I want todetect" to "I want to detect", "I want tobdetect" to "I want to detect", "this isthe" to "this is the", "ofcourse" to "of course", "inthe" to "in the", "thankyou" to "thank you",
            "goodmorning" to "good morning", "she said Icould" to "she said I could", "I heard Tomwas" to "I heard Tom was", "howare" to "how are").forEach { (typed, meant) -> assertEquals(typed, meant, fixed(typed)) }
        listOf("together", "nobody", "into", "maybe", "another", "without", "became", "important", "notebook").forEach { assertEquals(it, fixed(it)) }
    }

    @Test fun hyphensBelongToWords() {
        assertEquals("up-to-date", fixed("uptodate"))
        listOf("up-to-date", "first-party", "open-source", "well-known", "self-hosted", "state-of-the-art").forEach { assertTrue(it, helper.listed(it)); assertEquals(it, fixed(it)) }
        assertTrue("open-source" in helper.suggest("open-so")); assertTrue("up-to-date" in helper.suggest("up-to-"))
        assertEquals("open-source", helper.hyphenated("open source")); assertEquals("Up-to-date", helper.hyphenated("Up to date")); assertNull(helper.hyphenated("blue house"))
        assertEquals("two words that belong to nothing are left alone", "red-blue", fixed("red-blue"))
        assertEquals("up-to-date", TypingController.wordAtEnd("is up-to-date")); assertEquals("", TypingController.wordAtEnd("a--b")); assertEquals("", TypingController.wordAtEnd("-flag"))
    }

    @Test fun namesAreKnownAndFinished() {
        assertTrue("Swift" in next("I like Taylor "))
        assertTrue("a name of several words ends where it is no longer sure", next("playing Grand Theft ").any { it == "Auto" })
        listOf("Lakers", "Beyoncé", "Minecraft", "GoreeCloud", "Wardveil").forEach { assertTrue(it, helper.listed(it)) }
        assertEquals("GoreeCloud", fixed("goreecloud"))
        listOf("I want to ", "a time to ", "you are the ", "how to get away with ", "it is a ").forEach { assertTrue("$it${next(it)}", next(it).none { word -> word[0].isUpperCase() && ' ' in word || word == "Kill" || word == "Murder" }) }
        assertTrue(next("he talked about suicide ").none { it[0].isUpperCase() })
        assertTrue("an everyday word leads to no name", next("I like the ").none { it.startsWith("Beatles") })
    }

    @Test fun commonMisspellingsAreFixed() {
        var right = 0; var all = 0
        val wrong = ArrayList<String>()
        PAIRS.trim().split(Regex("\\s*\\|\\s*")).forEach { pair ->
            val (typed, meant) = pair.split(' ', limit = 2)
            all++
            if (fixed("the $typed") == "the $meant") right++ else wrong += "$typed > ${fixed("the $typed")}"
        }
        assertTrue("$right of $all, wrong: $wrong", right >= all * .96)
    }

    @Test fun whereTheFingerWasDecidesBetweenNeighbours() {
        val keys = SwipeLayout.qwerty().centers
        fun touches(word: String, slipAt: Int, towards: Char) = word.mapIndexed { i, c -> keys.getValue(c).let { own -> if (i != slipAt) own else keys.getValue(towards).let { SwipePoint((own.x + it.x) / 2, (own.y + it.y) / 2) } } }
        // "gook" with the last finger between k and l, or between k and d's side: the letters alone cannot say it.
        val lexicon = SwipeLexicon(listOf("cat" to 120, "car" to 120).map { com.goreecloud.keyboard.swipe.SwipeWord(it.first, it.second) })
        val plain = WordHelper(lexicon)
        assertEquals("car", plain.fix("cae", touches = touches("cae", 2, 'r')))
        assertEquals("without places the nearer key wins", "car", plain.fix("cae"))
        // "cay" is as far from "cat" as from "car", but here the finger leaned to t.
        assertEquals("cat", plain.fix("cay", touches = touches("cay", 2, 't')))
    }

    @Test fun theHabitsOfAPersonChangeWhatIsExpected() {
        val patterns = Patterns()
        val own = Shipped.helper(patterns)
        assertTrue(own.language.next("please water the ").none { it.startsWith("dahlias") })
        repeat(4) { patterns.learn("water", "the", "dahlias", true) }
        assertEquals("dahlias", own.language.next("please water the ").first().substringBefore(' '))
        assertEquals("dahlias", own.suggest("d", 1, "please water the ").single())
        assertNull("a new word is no slip once it was written often", run { repeat(3) { patterns.learn(null, "^", "Zorbix", false) }; own.fix("zorbix", false, "the ") })
        assertEquals(listOf("Zorbix"), patterns.ownWords())
        assertTrue("Zorbix" in own.suggest("zorb", 3, "the "))
    }

    @Test fun habitsAreBoundedAndSurviveStorage() {
        val patterns = Patterns()
        repeat(200) { patterns.learn("see", "you", "tomorrow", true) }
        repeat(9_000) { patterns.learn("w" + letters(it / 3), "x" + letters(it / 2), "y" + letters(it), false) }
        assertTrue(patterns.size <= 3_000)
        assertTrue("what is written often stays", patterns.next("see", "you").firstOrNull() == "tomorrow")
        val bytes = patterns.encode()
        assertTrue("${bytes.size}", bytes.size < 550_000)
        assertFalse(patterns.changed)
        val again = Patterns.decode(bytes)
        assertEquals(patterns.size, again.size)
        assertEquals(patterns.mix("see", "you", "tomorrow", .01), again.mix("see", "you", "tomorrow", .01), 1e-9)
        assertTrue(again.mix("see", "you", "tomorrow", .01) > .3)
        listOf(bytes.copyOf(bytes.size - 1), bytes + 0, ByteArray(4), byteArrayOf(0, 0, 0, 2, 127, 0, 0, 0)).forEach { damaged -> assertTrue(runCatching { Patterns.decode(damaged) }.isFailure) }
        patterns.learn("a", "b", "pass1234", false); patterns.learn("a", "b", "two words", false); patterns.learn("a", "b", "x".repeat(40), false)
        assertEquals("only plain words are ever kept", again.size, patterns.size)
    }
    private fun letters(number: Int) = number.toString().map { 'a' + (it - '0') }.joinToString("")

    @Test fun helpIsFast() {
        fun each(name: String, run: () -> Unit) {
            repeat(60) { run() }
            val times = (1..30).map { val began = System.nanoTime(); run(); (System.nanoTime() - began) / 1e6 }.sorted()
            println("$name: ${times[15]} ms")
            // The middle of thirty runs, so that a busy computer does not decide.
            assertTrue("$name ${times[15]} ms", times[15] < 40)
        }
        each("next words") { next("I want to ") }
        each("first letter") { helper.forget(); helper.suggest("t", 3, "I want to ") }
        each("unknown word") { helper.forget(); helper.suggest("definatly", 3, "I am "); helper.fix("definatly", false, "I am ") }
    }

    private companion object {
        const val PAIRS = """recieve receive|seperate separate|definately definitely|untill until|occured occurred|begining beginning|tommorrow tomorrow|neccessary necessary|accomodate accommodate|embarass embarrass|goverment government|
            enviroment environment|calender calendar|wich which|becuase because|freind friend|thier their|peice piece|beleive believe|acheive achieve|adress address|arguement argument|buisness business|comming coming|diffrent different|
            finaly finally|foriegn foreign|fourty forty|happend happened|immediatly immediately|independant independent|intresting interesting|knowlege knowledge|libary library|noticable noticeable|oppurtunity opportunity|probly probably|realy really|
            recomend recommend|remeber remember|resturant restaurant|rythm rhythm|saftey safety|similiar similar|succesful successful|suprise surprise|thats that's|truely truly|wierd weird|writting writing|youre you're|alot a lot|aswell as well|
            noone no one|todya today|taht that|adn and|hte the|jsut just|konw know|liek like|cna can|waht what|abotu about|peopel people|dont don't|doesnt doesn't|cant can't|wont won't|im I'm|ive I've|ngiht night|mroning morning|tonite tonight"""
    }
}
