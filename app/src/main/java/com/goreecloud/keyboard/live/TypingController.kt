package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.swipe.SwipeDecoder
import com.goreecloud.keyboard.swipe.SwipePoint
import java.text.BreakIterator
import java.util.Locale

/** The few editor actions that typing help needs. Every call works on the editor that has focus now. */
internal interface EditorPort {
    /** At most [count] characters before the cursor, or null when the editor does not say. */
    fun before(count: Int): String?
    fun after(count: Int): String?
    fun hasSelection(): Boolean
    fun commit(text: String): Boolean
    /** Replaces the [count] characters before the cursor in one step. */
    fun replaceBefore(count: Int, text: String): Boolean
    fun moveBy(characters: Int): Boolean
}

/** What this field allows. A private field allows nothing, and the text around its cursor is never read. */
internal data class TypingRules(
    val swipe: Boolean = false,
    val suggest: Boolean = false,
    val fix: Boolean = false,
    /** Spaces between swiped words, and a full stop on two spaces. Off for addresses. */
    val prose: Boolean = false,
    val readsNearby: Boolean = false,
    val predict: Boolean = false,
    val grammar: Boolean = false,
)

internal enum class ChipKind { WORD, MAIN, KEEP_TYPED, NEXT, GRAMMAR }
internal data class Chip(val text: String, val kind: ChipKind, val original: String? = null)

/** The row above the keys. [fresh] rises when a new word arrives, so that the screen can animate it once. */
internal data class Strip(val chips: List<Chip?> = emptyList(), val fresh: Int = 0)

/**
 * Decides what a key, a swipe or a suggestion writes. No Android classes and no storage.
 *
 * It reads a few characters beside the cursor, only when [TypingRules.readsNearby] allows it, uses them for the
 * current key press and drops them. Before replacing anything it checks that the text is still what it wrote.
 */
internal class TypingController(private val editor: () -> EditorPort?) {
    private class Swiped(val inserted: String, val word: String, val others: List<String>)
    /** [end] is what ended the word: a space or a punctuation mark. */
    private class Fixed(val from: String, val to: String, val end: String = " ")

    var words: WordHelper? = null
    var decoder: SwipeDecoder? = null
    var nextWords: NextWordList? = null
    /** Short letters and the text they stand for. */
    var snippets: Map<String, String> = emptyMap()
    var doubleSpace = true
    var strip = Strip()
        private set
    private var rules = TypingRules()
    private var swiped: Swiped? = null
    private var fixed: Fixed? = null
    private var lastSpace: Long? = null
    /** What a tapped suggestion wrote, with the space that we added. That space makes room for punctuation. */
    private var chosen: String? = null
    private val removed = ArrayList<String>()

    fun start(rules: TypingRules) {
        this.rules = rules
        words?.forget()
        forget()
        strip = Strip(fresh = strip.fresh)
    }

    private fun forget() {
        swiped = null
        fixed = null
        lastSpace = null
        chosen = null
        removed.clear()
    }

    private fun nearby(count: Int = NEARBY): String? = if (rules.readsNearby) editor()?.before(count) else null

    /** One typed character. After a swiped word, a letter starts a new word by itself. */
    fun character(text: String): Boolean {
        val port = editor() ?: return false
        if (rules.prose) {
            if (text in CLOSING && closeUp(port, text)) return true
            if (text in ENDING && fixBefore(port, text)) return true
            if (address(port, text)) return true
        }
        val space = swiped != null && rules.prose && text.first().isLetterOrDigit() &&
            nearby(1)?.lastOrNull()?.isLetterOrDigit() == true
        val done = port.commit(if (space) " $text" else text)
        edited()
        return done
    }

    /** "hello " and a full stop become "hello.", but only when the space is ours and still there. */
    private fun closeUp(port: EditorPort, text: String): Boolean {
        val word = chosen ?: return false
        if (!endsWith(word) || !port.replaceBefore(1, text)) return false
        edited()
        return true
    }

    /** A slip is also fixed when punctuation ends the word. Delete brings back what was typed. */
    private fun fixBefore(port: EditorPort, text: String): Boolean {
        if (!rules.fix && snippets.isEmpty() || swiped != null || port.hasSelection()) return false
        val before = nearby() ?: return false
        val typed = wordAtEnd(before)
        if (typed.isEmpty() || insideWord(port)) return false
        val better = snippet(typed) ?: (if (rules.fix) words?.fix(typed, sentenceStart(before.dropLast(typed.length)), fits(before, typed)) else null) ?: return false
        if (!port.replaceBefore(typed.length, better + text)) return false
        forget()
        fixed = Fixed(typed, better, text)
        refresh(newWord = true)
        return true
    }

    /** "edit.com", "i.e" or "host:80": text straight after the mark is no new sentence, so the fix is taken back. */
    private fun address(port: EditorPort, text: String): Boolean {
        val fix = fixed ?: return false
        if (fix.end != "." && fix.end != ":" || !text.first().isLetterOrDigit() && text != "/") return false
        if (!endsWith(fix.to + fix.end)) return false
        if (!port.replaceBefore(fix.to.length + fix.end.length, fix.from + fix.end + text)) return false
        edited()
        return true
    }

    fun space(now: Long): Boolean {
        val port = editor() ?: return false
        // The suggestion already added this space. Pressing it again must not write a second one.
        if (rules.prose && chosen?.let(::endsWith) == true) {
            forget()
            lastSpace = now
            refresh()
            return true
        }
        val before = nearby()
        val earlier = lastSpace
        val doubled = doubleSpace && rules.prose && before != null && earlier != null && now - earlier in 0..DOUBLE_SPACE_MS &&
            before.length >= 2 && before.last() == ' ' && before[before.length - 2].isLetterOrDigit()
        val typed = if (before == null || doubled || swiped != null || port.hasSelection()) "" else wordAtEnd(before)
        val better = if (typed.isEmpty() || insideWord(port)) null
            else snippet(typed) ?: if (rules.fix) words?.fix(typed, sentenceStart(before.orEmpty().dropLast(typed.length)), fits(before.orEmpty(), typed)) else null
        val done = when {
            doubled -> port.replaceBefore(1, ". ")
            better != null -> port.replaceBefore(typed.length, "$better ")
            else -> port.commit(" ")
        }
        forget()
        if (done) {
            if (better != null) fixed = Fixed(typed, better)
            if (!doubled) lastSpace = now
        }
        refresh(newWord = better != null)
        return done
    }

    /** Puts a whole new text in the place of [old], which must still stand before the cursor. Delete brings the old one back. */
    fun replace(old: String, new: String): Boolean {
        val port = editor() ?: return false
        if (old.isEmpty() || port.hasSelection() || port.before(old.length) != old || !port.replaceBefore(old.length, new)) return false
        forget()
        fixed = Fixed(old, new, "")
        refresh(newWord = true)
        return true
    }

    /** The text that [typed] stands for. Only in running text, never in an address. */
    private fun snippet(typed: String): String? = if (rules.prose) snippets[typed.lowercase(Locale.ROOT)] else null

    /** Undoes the last swipe or fix. False means that nothing was undone and one character should go. */
    fun undo(): Boolean {
        val port = editor() ?: return false
        val word = swiped
        val fix = fixed
        forget()
        val done = when {
            word != null && endsWith(word.inserted) -> port.replaceBefore(word.inserted.length, "")
            fix != null && endsWith(fix.to + fix.end) -> port.replaceBefore(fix.to.length + fix.end.length, fix.from + fix.end)
            else -> false
        }
        refresh()
        return done
    }

    /** Deletes one visible character, so that an emoji goes in one step. False when the editor does not say what is there. */
    fun deleteOne(): Boolean {
        val port = editor() ?: return false
        if (port.hasSelection()) return false
        val before = nearby(EMOJI_REACH)
        if (before.isNullOrEmpty()) return false
        val done = port.replaceBefore(lastCharacterLength(before), "")
        edited()
        return done
    }

    /** Something else changed the text or moved the cursor: earlier words can no longer be undone. */
    fun edited() {
        forget()
        refresh()
    }

    /** The cursor moved. Our own changes also end here, so the last word is forgotten only when it is no longer there. */
    fun selectionChanged() {
        if (removed.isNotEmpty()) return
        val word = swiped
        val fix = fixed
        val added = chosen
        if (word != null && !endsWith(word.inserted) || fix != null && !endsWith(fix.to + fix.end) ||
            added != null && !endsWith(added)) edited() else refresh()
    }

    /** Sliding left from delete: [count] words in total are gone. Sliding back returns them. */
    fun deleteWords(count: Int) {
        val port = editor() ?: return
        if (!rules.readsNearby || port.hasSelection()) return
        while (removed.size < count) {
            val before = nearby(WORD_REACH) ?: break
            val part = LAST_WORD.find(before)?.value.orEmpty()
            if (part.isEmpty() || !port.replaceBefore(part.length, "")) break
            removed += part
        }
        while (removed.size > count) {
            // Keep a refused fragment only when the editor still reports the same
            // bounded surroundings. An ambiguous partial write must not be replayed.
            val before = port.before(WORD_REACH)
            val after = port.after(WORD_REACH)
            if (!port.commit(removed.last())) {
                if (before == null || after == null || port.hasSelection() ||
                    before != port.before(WORD_REACH) || after != port.after(WORD_REACH)) removed.clear()
                break
            }
            removed.removeAt(removed.lastIndex)
        }
        swiped = null
        fixed = null
        lastSpace = null
        refresh()
    }

    fun endDeleteWords() = removed.clear()

    /** Moves the cursor by whole visible characters. */
    fun moveCursor(steps: Int) {
        val port = editor() ?: return
        if (!rules.readsNearby || steps == 0) return
        val text = (if (steps < 0) port.before(NEARBY) else port.after(NEARBY)) ?: return
        val characters = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
        var position = if (steps < 0) characters.last() else characters.first()
        repeat(if (steps < 0) -steps else steps) {
            val next = if (steps < 0) characters.previous() else characters.next()
            if (next != BreakIterator.DONE) position = next
        }
        val distance = if (steps < 0) position - text.length else position
        if (distance != 0) port.moveBy(distance)
        edited()
    }

    /** Writes the most likely word for a finger path. False when nothing fits. */
    fun swipe(path: List<SwipePoint>, casing: Casing): Boolean {
        val port = editor() ?: return false
        if (!rules.swipe) return false
        val decoded = decoder?.decode(path, SWIPE_CHOICES).orEmpty()
        val context = if (rules.readsNearby && rules.suggest && rules.predict && rules.prose && !port.hasSelection() &&
            port.after(1) == "") nearby() else null
        val found = ContextualSwipe.rank(decoded, context, nextWords).map { casing.apply(it.word) }.distinct()
        if (found.isEmpty()) return false
        val previous = nearby(1)?.lastOrNull()
        val space = rules.prose && previous != null && !previous.isWhitespace() && previous !in NO_SPACE_AFTER
        val inserted = if (space) " " + found[0] else found[0]
        if (!port.commit(inserted)) return false
        forget()
        swiped = Swiped(inserted, found[0], found.drop(1))
        refresh(newWord = true)
        return true
    }

    /** Takes a word from the row above the keys. */
    fun choose(index: Int, expected: Strip = strip): Boolean {
        if (!rules.suggest || expected != strip) return false
        val port = editor() ?: return false
        val chip = expected.chips.getOrNull(index) ?: return false
        // A delayed tap must not act on a different word or on a selection.
        if (port.hasSelection() || chips() != expected.chips) { edited(); return false }
        if (chip.kind == ChipKind.NEXT) {
            if (chip.text !in nextWordPreview()) return false
            val done = port.commit(chip.text + " ")
            forget()
            if (done) chosen = chip.text + " "
            refresh()
            return done
        }
        if (chip.kind == ChipKind.GRAMMAR) {
            val correction = grammarPreview() ?: return false
            if (correction.original != chip.original || correction.replacement != chip.text) return false
            val done = port.replaceBefore(correction.original.length, correction.replacement)
            forget()
            if (done) fixed = Fixed(correction.original.dropLast(1), correction.replacement.dropLast(1))
            refresh(newWord = done)
            return done
        }
        val word = swiped
        if (word != null) {
            if (chip.kind == ChipKind.MAIN) return true
            if (!endsWith(word.inserted)) { edited(); return false }
            val lead = word.inserted.dropLast(word.word.length)
            if (!port.replaceBefore(word.inserted.length, lead + chip.text)) return false
            swiped = Swiped(lead + chip.text, chip.text, listOf(word.word) + word.others.filter { it != chip.text })
            refresh(newWord = true)
            return true
        }
        if (fixed != null) return if (chip.kind == ChipKind.KEEP_TYPED) undo() else true
        val typed = wordAtEnd(nearby() ?: return false)
        if (typed.isEmpty() || insideWord(port) || !port.replaceBefore(typed.length, chip.text + " ")) return false
        forget()
        chosen = chip.text + " "
        refresh()
        return true
    }

    /** Bounded next-word preview; no learning, persisted context or network. */
    fun nextWordPreview(): List<String> {
        if (!rules.readsNearby || !rules.suggest || !rules.prose || !rules.predict) return emptyList()
        val port = editor() ?: return emptyList()
        if (port.hasSelection() || swiped != null || fixed != null) return emptyList()
        val before = port.before(NextWordEngine.CONTEXT_LIMIT) ?: return emptyList()
        val after = port.after(1) ?: return emptyList()
        if (after.isNotEmpty()) return emptyList()
        return NextWordEngine.predict(nextWords, before)
    }

    private fun grammarPreview(): GrammarEdit? {
        if (!rules.grammar || !rules.suggest || !rules.prose || !rules.readsNearby ||
            swiped != null || fixed != null) return null
        val port = editor() ?: return null
        if (port.hasSelection() || port.after(1) != "") return null
        return GrammarRules.suggest(port.before(NEARBY) ?: return null)
    }

    /** Works out the row above the keys from the text at the cursor. */
    fun refresh(newWord: Boolean = false) {
        strip = Strip(chips(), strip.fresh + if (newWord) 1 else 0)
    }

    private fun chips(): List<Chip?> {
        if (!rules.suggest) return emptyList()
        swiped?.let { return listOf(it.others.getOrNull(0).chip(), Chip(it.word, ChipKind.MAIN), it.others.getOrNull(1).chip()) }
        fixed?.let { return listOf(Chip(it.from, ChipKind.KEEP_TYPED), Chip(it.to, ChipKind.MAIN), null) }
        val port = editor() ?: return emptyList()
        if (port.hasSelection()) return emptyList()
        val before = nearby() ?: return emptyList()
        val typed = wordAtEnd(before)
        if (typed.isEmpty()) {
            val grammar = grammarPreview()
            val predictions = nextWordPreview().map { Chip(it, ChipKind.NEXT) }
            return (listOfNotNull(grammar?.let { Chip(it.replacement, ChipKind.GRAMMAR, it.original) })
                + predictions).take(3)
        }
        if (insideWord(port)) return emptyList()
        val helper = words ?: return emptyList()
        val fits = fits(before, typed)
        val better = if (rules.fix) helper.fix(typed, sentenceStart(before.dropLast(typed.length)), fits) else null
        val others = helper.suggest(typed, 3, fits).filter { it != better }
        return if (better != null) listOf(typed.chip(), Chip(better, ChipKind.MAIN), others.getOrNull(0).chip())
            else listOf(others.getOrNull(1).chip(), Chip(typed, ChipKind.MAIN), others.getOrNull(0).chip())
    }

    /** How well words fit after the text before the unfinished word [typed]. Nothing when next words are off. */
    private fun fits(before: String, typed: String): Map<String, Double> =
        if (rules.predict && rules.prose) NextWordEngine.fits(nextWords, before.dropLast(typed.length)) else emptyMap()

    private fun String?.chip(): Chip? = this?.let { Chip(it, ChipKind.WORD) }
    private fun endsWith(text: String): Boolean = nearby(text.length) == text && editor()?.hasSelection() == false
    private fun insideWord(port: EditorPort): Boolean = port.after(1)?.firstOrNull()?.isLetterOrDigit() == true

    companion object {
        const val NEARBY = 48
        private const val WORD_REACH = 128
        private const val EMOJI_REACH = 40
        private const val SWIPE_CHOICES = 6
        private const val DOUBLE_SPACE_MS = 500L
        /** Marks that take the place of the space after a tapped word. Not ":", so that "hello :)" keeps its space. */
        private val CLOSING = setOf(".", ",", "?", "!")
        private val ENDING = CLOSING + setOf(";", ":")
        private const val NO_SPACE_AFTER = "([{<\"“‘'/@#-_"
        private const val BEFORE_WORD = "([{\"“‘'¿¡—–"
        private val LAST_WORD = Regex("\\S*\\s*$")
        private val WORD_END = Regex("[A-Za-z][A-Za-z']*$")

        /** The unfinished word before the cursor. Parts of codes, links and other alphabets are left alone. */
        internal fun wordAtEnd(before: String): String {
            val word = WORD_END.find(before)?.value ?: return ""
            if (word.length > WordHelper.MAX_WORD) return ""
            val lead = before.getOrNull(before.length - word.length - 1)
            return if (lead == null || lead.isWhitespace() || lead in BEFORE_WORD) word else ""
        }

        internal fun sentenceStart(before: String): Boolean {
            val text = before.trimEnd()
            return text.isEmpty() || text.last() in ".!?" || '\n' in before.substring(text.length)
        }

        internal fun lastCharacterLength(text: String): Int {
            if (text.isEmpty()) return 0
            val characters = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
            val end = characters.last()
            val start = characters.previous()
            return if (start == BreakIterator.DONE) end else end - start
        }
    }
}
