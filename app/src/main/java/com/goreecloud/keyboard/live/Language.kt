package com.goreecloud.keyboard.live

import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/** Everything that helps to expect a word: the model that ships with the app, known names, and what the person often writes. */
internal class Language(val model: LanguageModel?, val phrases: PhraseBook = PhraseBook(emptyList()), val patterns: Patterns? = null, private val rank: (String) -> Int = { 0 }) {

    /** The text before the word in question. Only plain words of the same sentence count. Nothing of it is kept. */
    inner class Reading(before: String) {
        /** The two words before, small, or null. "^" is the start of a sentence. */
        val second: String?
        val first: String?
        internal val place: LanguageModel.Place?
        private val quiet: Boolean
        private val rests: List<PhraseBook.Rest>

        init {
            val words = tokens(before)
            second = words.lastOrNull()
            first = words.getOrNull(words.lastIndex - 1)?.takeIf { second != Patterns.START }
            fun id(word: String?): Int = when {
                word == null || word == Patterns.START -> LanguageModel.START
                word == "." -> LanguageModel.GAP
                word == "@" -> LanguageModel.NAME
                else -> model!!.id(word.lowercase(Locale.ROOT)).let { if (it >= 0) it else if (word[0].isUpperCase()) LanguageModel.NAME else LanguageModel.UNKNOWN }
            }
            val b = if (model == null) 0 else id(second)
            place = model?.Place(if (second == Patterns.START) LanguageModel.START else id(first), b)
            quiet = model != null && (b > LanguageModel.UNKNOWN && model.people(b) || place!!.a > LanguageModel.UNKNOWN && model.people(place.a))
            // Titles hold words that are never offered from nothing, and they do not change that.
            fun unwelcome(word: String) = model != null && model.id(word.lowercase(Locale.ROOT)).let { it >= 0 && model.unwelcome(it) }
            rests = if (before.endsWith(' ')) phrases.after(before) { word, first -> !unwelcome(word) && rank(word) < if (word[0].isUpperCase() && !first) NAME else EVERYDAY }.filter { !unwelcome(lead(it)) } else emptyList()
        }
        private val one = first?.takeIf { it != "." && it != "@" }?.lowercase(Locale.ROOT)
        private val two = second?.takeIf { it != "." && it != "@" }?.lowercase(Locale.ROOT)
        private val begun = HashMap<String, Double>().apply {
            val best = HashMap<String, PhraseBook.Rest>()
            rests.forEach { rest -> best.merge(lead(rest).lowercase(Locale.ROOT), rest) { one, two -> if (one.weight >= two.weight) one else two } }
            // Several names that go on in different ways share what is likely.
            val sum = best.values.sumOf { it.weight * it.weight }.coerceAtLeast(1)
            best.forEach { (next, rest) -> put(next, (when (rest.begun) { 0 -> .04; 1 -> .3; else -> .6 }) * rest.weight / 255.0 * rest.weight * rest.weight / sum) }
        }

        /** How likely a word is here. [id] is its number in the model or -1, [frequency] its rank in the list. */
        fun likely(lower: String, id: Int, frequency: Int): Double {
            val p = place?.likely(id, frequency) ?: exp(SLOPE * frequency + CUT)
            val named = begun[lower]?.let { max(p, it) } ?: p
            return patterns?.mix(one, two, lower, named) ?: named
        }
        fun ln(lower: String, id: Int, frequency: Int): Double = ln(likely(lower, id, frequency).coerceAtLeast(1e-12))

        /** What was seen here, by the model, in a known name or from this person. Small letters. */
        val expected: Collection<String> by lazy {
            val found = HashSet<String>()
            if (place != null) place.each { id -> if (id > LanguageModel.UNKNOWN) found += model!!.words[id].lowercase(Locale.ROOT) }
            found += begun.keys
            patterns?.next(one, two)?.let(found::addAll)
            found
        }

        /** The words that are most likely here, before anything of them is typed. */
        fun best(many: Int): List<Pair<String, Double>> {
            if (quiet) return emptyList()
            val found = HashMap<String, Double>()
            val model = model
            if (place != null && model != null) {
                if (place.known > 0) place.often(many * 4 + 12) { id -> if (id > LanguageModel.UNKNOWN && !model.unwelcome(id)) found[model.words[id]] = likely(model.words[id].lowercase(Locale.ROOT), id, 0) }
                else for (id in LanguageModel.UNKNOWN + 1 until minOf(model.size, 3_000)) if (!model.unwelcome(id)) found[model.words[id]] = likely(model.words[id].lowercase(Locale.ROOT), id, 0)
            }
            patterns?.next(one, two)?.forEach { lower ->
                val id = model?.id(lower) ?: -1
                if (id < 0 || !model!!.unwelcome(id)) found[if (id >= 0) model!!.words[id] else patterns.written(lower)] = likely(lower, id, 60)
            }
            rests.forEach { rest -> lead(rest).let { word -> val lower = word.lowercase(Locale.ROOT); found.keys.removeAll { it.lowercase(Locale.ROOT) == lower }; found[word] = likely(lower, model?.id(lower) ?: -1, 60) } }
            return found.entries.sortedByDescending { it.value }.take(many).map { it.key to it.value }
        }

        /** What all known names with [word] next have in common after it: "Lakers" after "Los Angeles", but nothing after "Grand Theft Auto". */
        fun rest(word: String): String? {
            val all = rests.filter { lead(it).equals(word, true) }.map { it.text.split(' ') }
            if (all.isEmpty()) return null
            val same = all.minOf { it.size }.let { least -> (0 until least).takeWhile { i -> all.all { it[i] == all[0][i] } }.size }
            return all[0].subList(0, same).drop(1).joinToString(" ").ifEmpty { null }
        }
        private fun lead(rest: PhraseBook.Rest) = rest.text.substringBefore(' ').trimEnd(':', ',')
    }

    fun read(before: String) = Reading(before)

    /** What may come next after [before], most likely first. A sure continuation comes along as a phrase: "as soon" offers "as possible". */
    fun next(before: String, many: Int = 3): List<String> {
        if (before.isBlank() || before.last() != ' ' || CUT_OFF.containsMatchIn(before)) return emptyList()
        val reading = read(before)
        val second = reading.second ?: return emptyList()
        if (second == "." ) return emptyList()
        val start = second == Patterns.START
        return reading.best(many + 2).filter { it.second > LEAST }.take(many).map { (word, p) ->
            val whole = reading.rest(word)?.let { "$word $it" } ?: finish(before, word, p)
            if (start) whole.replaceFirstChar { it.uppercaseChar() } else whole
        }.distinct()
    }

    /** Goes on while one word is clearly the next. A phrase never stops in the middle, as "as soon as the" would. */
    private fun finish(before: String, word: String, sure: Double): String {
        val words = arrayListOf(word)
        var chance = sure
        while (words.size < 5) {
            val (next, p) = read(before + words.joinToString(" ") + " ").best(1).firstOrNull() ?: break
            chance *= p
            if (p < STEP || chance < WHOLE) break
            words += next
        }
        while (words.size > 1 && words.last().lowercase(Locale.ROOT) in MIDDLE) words.removeAt(words.lastIndex)
        return words.joinToString(" ")
    }

    companion object {
        /** So much text before the cursor is looked at, for the current key press only. */
        const val REACH = 96
        /** Without the model, a word's rank stands for how often it comes. */
        const val SLOPE = .0389
        const val CUT = -11.9
        /** Only a word that is rarer than this leads to a name by itself. A capital makes a name more likely: "Taylor", "Los". */
        private const val EVERYDAY = 118
        private const val NAME = 150
        private const val LEAST = .004
        private const val STEP = .3
        private const val WHOLE = .05
        private val PIECE = Regex("[A-Za-z]+(?:['-][A-Za-z]+)*|\\s+|[^\\sA-Za-z]+")
        /** An address, a code or another alphabet right before the cursor gives no context. */
        private val CUT_OFF = Regex("(?:[^\\sA-Za-z'’.,!?;:()\"“”-]|[A-Za-z][./:@_][A-Za-z])\\S*\\s+$")
        private val MIDDLE = setOf("a", "an", "the", "of", "to", "and", "in", "that", "my", "your", "his", "her", "i", "is", "be", "for", "with", "at", "on", "as", "are", "was", "it", "if", "or", "but", "so", "we", "he", "she", "they", "this")

        /** The last words as the model knows them: "^" begins a sentence, "." is a gap, other marks inside a sentence too. */
        internal fun tokens(before: String): List<String> {
            val line = before.substring(before.lastIndexOf('\n') + 1).replace('’', '\'')
            val cut = before.length >= REACH && line.length == before.length
            val out = ArrayList<String>()
            if (!cut) out += Patterns.START
            var first = true
            for (piece in PIECE.findAll(line)) {
                val text = piece.value
                when {
                    // The window can begin in the middle of a word. Such a piece is never used.
                    cut && first -> out += "."
                    text[0].isWhitespace() -> Unit
                    text[0] in 'A'..'Z' || text[0] in 'a'..'z' -> out += text
                    text[0] in "'\"(“" -> Unit
                    text[0] in ".!?" -> if (out.lastOrNull() != Patterns.START) out += Patterns.START
                    out.lastOrNull() != "." -> out += "."
                }
                first = false
            }
            return out.takeLast(3)
        }
    }
}
