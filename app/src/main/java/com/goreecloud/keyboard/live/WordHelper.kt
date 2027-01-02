package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.swipe.SwipeLayout
import com.goreecloud.keyboard.swipe.SwipeLexicon
import com.goreecloud.keyboard.swipe.SwipePoint
import com.goreecloud.keyboard.swipe.plainLetters
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min

/** How a word is written: `hello`, `Hello` or `HELLO`. */
internal enum class Casing {
    AS_LISTED, CAPITAL, UPPER;

    fun apply(word: String): String = when (this) {
        AS_LISTED -> word
        // "iPhone" and "GoreeCloud" are already written the way they should be.
        CAPITAL -> if (mixed(word)) word else word.replaceFirstChar { it.uppercaseChar() }
        UPPER -> word.uppercase(Locale.ROOT)
    }

    companion object {
        /** A capital after the first letter, in a word that is not all capitals. */
        fun mixed(word: String): Boolean = word.drop(1).any { it.isUpperCase() } && word.any { it.isLowerCase() }

        fun of(word: String): Casing = when {
            word.count { it.isLetter() } > 1 && word == word.uppercase(Locale.ROOT) -> UPPER
            word.firstOrNull()?.isUpperCase() == true -> CAPITAL
            else -> AS_LISTED
        }
    }
}

/** The numbers behind help with words. Chosen by measuring; see docs/SWIPE_TYPING.md. */
internal data class HelpWeights(
    /** What one unit of distance between two spellings costs, as a natural logarithm. */
    val slip: Double = 5.2,
    /** What it costs to suppose a slip at all, when it is weighed against what is typed. */
    val doubt: Double = 3.0,
    /** A fix must be at least this likely. */
    val sure: Double = -17.5,
    /** The same for joined words. Two known words are much less likely to be there by chance. */
    val sureApart: Double = -19.0,
    /** What a forgotten space costs, and one that hit a letter beside it. */
    val gap: Double = 1.5,
    val miss: Double = 3.0,
    /** How much worse a fix may be than the next best one, before both are left to the person. */
    val lead: Double = .5,
)

/**
 * Finishes and corrects English words from the bundled list and the person's own saved words, and takes joined words apart.
 * Every guess is weighed in the same way: how likely is this word here, and how far is it from what the fingers did.
 * Offline. It only remembers the answer for the last word. Used from one thread.
 */
internal class WordHelper(lexicon: SwipeLexicon, personal: Set<String> = emptySet(), val language: Language = Language(null), misspelled: Map<String, String> = emptyMap(),
    private val weights: HelpWeights = HelpWeights()) {
    private class Entry(val word: String, val lower: String, val frequency: Int, val id: Int) {
        /** One bit for each letter in the word. Most words are ruled out by it, without comparing them. */
        val letters = letters(lower)
    }
    private class Guess(val text: String, val lower: String, val score: Double, val parts: Boolean = false, val entry: Entry? = null, val named: Boolean = false)

    private val sorted: List<Entry>
    private val byLower: Map<String, Entry>
    /** Words that are written in more than one way, such as "hope" and "Hope". */
    private val forms = HashMap<String, MutableList<String>>()
    private val contractions = HashMap<String, String>()
    /** "uptodate" for "up-to-date", and "up to date" too. */
    private val joined = HashMap<String, String>()
    private val byShape = HashMap<Int, MutableList<Entry>>()
    /** The most common words that begin with one or two letters. */
    private val common = HashMap<String, MutableList<Entry>>()
    private val keys = SwipeLayout.qwerty().centers

    init {
        val all = LinkedHashMap<String, Entry>(lexicon.words.size * 2)
        fun entry(word: String, lower: String, frequency: Int) = Entry(word, lower, frequency, language.model?.id(lower) ?: -1)
        lexicon.words.forEach { item ->
            // "mañana" is found by "manana", which is how it is typed on these keys.
            val lower = plainLetters(item.word)
            if (lower.isEmpty() || lower.length > MAX_WORD) return@forEach
            val first = all[lower]
            if (first == null) all[lower] = entry(item.word, lower, item.frequency)
            else {
                forms.getOrPut(lower) { mutableListOf(first.word) }.add(item.word)
                if (item.word == lower) all[lower] = entry(lower, lower, maxOf(first.frequency, item.frequency))
            }
        }
        personal.forEach { word ->
            val lower = word.lowercase(Locale.ROOT)
            if (WORD.matches(word)) all[lower] = entry(all[lower]?.word ?: word, lower, PERSONAL_FREQUENCY)
        }
        byLower = all
        sorted = all.values.sortedBy { it.lower }
        // The list is ordered by frequency, so the most common contraction wins.
        val shared = HashMap<String, String>()
        all.values.sortedByDescending { it.frequency }.forEach { entry ->
            if ('\'' in entry.lower && !entry.lower.endsWith("'s")) {
                val plain = entry.lower.replace("'", "")
                if (plain !in all) contractions.putIfAbsent(plain, entry.word)
            }
            if ('-' in entry.lower) {
                val plain = entry.lower.replace("-", "")
                if (plain !in all) joined.putIfAbsent(plain, entry.word)
                joined.putIfAbsent(entry.lower.replace('-', ' '), entry.word)
            }
            byShape.getOrPut(shape(entry.lower[0], entry.lower.length)) { mutableListOf() }.add(entry)
            for (many in 1..2) if (entry.lower.length > many) entry.lower.take(many).let { start ->
                common.getOrPut(shared.getOrPut(start) { start }) { ArrayList() }.let { if (it.size < COMMON) it.add(entry) }
            }
        }
        contractions.putAll(misspelled)
        contractions["i"] = "I"
    }

    /** The lists know this word, whatever the person wrote before. */
    fun listed(word: String): Boolean = plainLetters(word) in byLower
    fun known(word: String): Boolean = plainLetters(word).let { it in byLower || language.patterns?.knows(it) == true }
    fun rank(word: String): Int = byLower[plainLetters(word)]?.frequency ?: 0

    /** "open-source" for "open source", when that is how it is often written. Only ever offered. */
    fun hyphenated(words: String): String? = joined[words.lowercase(Locale.ROOT).trim()]?.takeIf { ' ' in words }
        ?.let { if (words[0].isUpperCase() && !Casing.mixed(it)) it.replaceFirstChar(Char::uppercaseChar) else it }

    private var readingOf: String? = null
    private var reading: Language.Reading? = null
    /** [before] is the text before the word, or null when it may not be used. */
    private fun here(before: String?): Language.Reading? {
        if (before == null) return null
        if (before != readingOf || reading == null) { reading = language.read(before); readingOf = before }
        return reading
    }
    private fun Language.Reading?.ln(entry: Entry): Double = this?.ln(entry.lower, entry.id, entry.frequency) ?: (Language.SLOPE * entry.frequency + Language.CUT)

    /**
     * The text to write in place of [typed] when the person moves on, or null to leave it alone.
     * [touches] are the places that the finger hit, one for each letter, in key widths.
     */
    fun fix(typed: String, sentenceStart: Boolean = false, before: String? = null, touches: List<SwipePoint>? = null): String? {
        if (!WORD.matches(typed) || typed.last() == '-') return null
        val lower = typed.lowercase(Locale.ROOT)
        val casing = Casing.of(typed)
        if (casing == Casing.UPPER && lower != "i") return null
        contractions[lower]?.takeIf { language.patterns?.knows(lower) != true }?.let { return casing.apply(it).takeIf { word -> word != typed } }
        val own = byLower[lower]
        if (own != null) {
            // Only the person knows which of two ways is meant. The other one is offered, not written.
            if (lower in forms || own.word == typed) return null
            // "english" becomes "English" and "Iphone" becomes "iPhone". A capital that the person typed is never just taken away.
            // "manana" becomes "mañana" when no word is written without the accent.
            if (own.word.any { it.code > 127 }) return casing.apply(own.word)
            val name = own.word.takeIf { if (casing == Casing.AS_LISTED) it.any(Char::isUpperCase) else Casing.mixed(it) } ?: return null
            // "ber" may be the name "Ber", but is far more often a slip for "her".
            if (casing == Casing.AS_LISTED && own.frequency < WELL_KNOWN && lower.length >= MIN_FIX) here(before).let { here ->
                val better = corrections(lower, touches, here).firstOrNull { canBe(it, casing) }
                if (better != null && better.score - weights.doubt > here.ln(own)) return better.text
            }
            // A little-known abbreviation is offered, not written.
            return name.takeIf { own.frequency >= ABBREVIATION || own.id >= 0 || name.length == 1 || name.any(Char::isLowerCase) }
        }
        if (language.patterns?.knows(lower) == true) return null
        // An unknown word with a capital inside a sentence is probably a name.
        if (Casing.mixed(typed) || lower.length < MIN_FIX) return null
        val here = here(before)
        val apart = splits(lower, here, casing == Casing.CAPITAL)
        // "Icould" and "Tomhas" begin with a word that always has its capital.
        if (casing == Casing.CAPITAL && !sentenceStart) return apart.firstOrNull { it.named && it.score >= weights.sureApart - NAMED }?.text
        // "uptodate" is "up-to-date", but "thankyou" is "thank you".
        joined[lower]?.let { word -> if (word.count { it == '-' } > 1 || apart.none { it.score > PLAIN }) return casing.apply(word) }
        val found = (corrections(lower, touches, here) + apart).filter { canBe(it, casing) && ('-' !in lower || '-' in it.text) }.sortedByDescending { it.score }
        val best = found.firstOrNull() ?: return null
        if (best.score < if (best.parts) weights.sureApart else weights.sure) return null
        // Two words that are equally likely are a question for the person, not for the keyboard.
        if (found.size > 1 && best.score - found[1].score < weights.lead && lower.length < 5) return null
        return casing.apply(best.text)
    }

    /** A slip never becomes a rare word, an abbreviation or a little-known name by itself. */
    private fun canBe(guess: Guess, casing: Casing): Boolean {
        val entry = guess.entry ?: return true
        if (entry.frequency < FIX_FREQUENCY || unwelcome(entry)) return false
        if (entry.word.length > 1 && entry.word.none { it.isLowerCase() }) return false
        return casing != Casing.AS_LISTED || entry.word[0].isLowerCase() || entry.word.startsWith("I'") || entry.id >= 0 && entry.frequency >= WELL_KNOWN
    }

    private fun unwelcome(entry: Entry) = entry.id >= 0 && language.model?.unwelcome(entry.id) == true

    /** Other texts to offer for [typed], best first. The typed word itself is never repeated. */
    fun suggest(typed: String, limit: Int = 2, before: String? = null, touches: List<SwipePoint>? = null): List<String> {
        if (!WORD.matches(typed)) return emptyList()
        val lower = typed.lowercase(Locale.ROOT)
        val casing = Casing.of(typed)
        val here = here(before)
        val known = byLower[lower]
        val longer = completions(lower, here)
        // What else the fingers could have meant. For a word that exists, only something far more likely is worth a place.
        val own = known?.let { here.ln(it) } ?: Double.NEGATIVE_INFINITY
        val near = if (lower.length < 2 || lower.last() == '-') emptyList() else corrections(lower, touches, here).map { Guess(it.text, it.lower, it.score - weights.doubt, entry = it.entry) }
            .filter { it.lower != lower && it.score > own && !(known != null && it.entry?.let(::unwelcome) == true) }
        val apart = if (known == null || known.frequency < RARE) splits(lower, here, casing == Casing.CAPITAL) else emptyList()
        val begun = if (known == null && longer.size < 2 && lower.length >= 4 && '-' !in lower) slippedStarts(lower, touches, here) else emptyList()
        val found = (longer + near + apart + begun).sortedByDescending { it.score }
        // Another way to write this very word comes first.
        val same = forms[lower].orEmpty().filter { it != typed && plainLetters(it) == lower && (casing == Casing.AS_LISTED || it != lower) }
        val hyphen = joined[lower]?.takeIf { word -> word.count { it == '-' } > 1 || found.none { it.parts && it.score > PLAIN } }
        return (same + listOfNotNull(contractions[lower]?.let(casing::apply), hyphen?.let(casing::apply)) + found.map { casing.apply(it.text) })
            .filter { it != typed }.distinct().take(limit)
    }

    private fun completions(lower: String, here: Language.Reading?): List<Guess> {
        val best = ArrayList<Guess>(MAX_FOUND + 1)
        val seen = HashSet<String>()
        fun take(entry: Entry) {
            if (entry.lower.length <= lower.length || lower.length < 3 && unwelcome(entry) || !seen.add(entry.lower)) return
            val score = here.ln(entry)
            if (best.size == MAX_FOUND && score <= best.last().score) return
            val at = best.indexOfFirst { score > it.score }
            val guess = Guess(entry.word, entry.lower, score, entry = entry)
            if (at >= 0) best.add(at, guess) else best.add(guess)
            if (best.size > MAX_FOUND) best.removeAt(best.lastIndex)
        }
        if (lower.length <= 2) common[lower]?.forEach(::take)
        else {
            var index = first(lower)
            while (index < sorted.size && sorted[index].lower.startsWith(lower)) take(sorted[index++])
        }
        // What fits here, and what this person writes, may be far down in a list of common words.
        here?.expected?.forEach { word -> if (word.startsWith(lower)) byLower[word]?.let(::take) }
        language.patterns?.starting(lower)?.forEach { word -> if (word !in byLower) take(Entry(language.patterns.written(word), word, 60, -1)) }
        return best
    }

    private fun first(lower: String): Int {
        var low = 0
        var high = sorted.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (sorted[middle].lower < lower) low = middle + 1 else high = middle
        }
        return low
    }

    /** "definat" can still become "definitely": the beginning may hold one slip. */
    private fun slippedStarts(lower: String, touches: List<SwipePoint>?, here: Language.Reading?): List<Guess> {
        prepare(lower, touches)
        val found = ArrayList<Guess>()
        for (start in starts(lower, touches)) common[start.toString()]?.forEach { entry ->
            if (entry.lower.length < lower.length + 2) return@forEach
            val cost = distance(lower, entry.lower, START_COST, open = true)
            if (cost <= START_COST) found += Guess(entry.word, entry.lower, here.ln(entry) - weights.doubt - weights.slip * cost, entry = entry)
        }
        return found.sortedByDescending { it.score }.take(2)
    }

    /** Joined words: "todetect" is "to detect", and "tobdetect" too, because the space bar is right below b. */
    private fun splits(lower: String, here: Language.Reading?, capital: Boolean): List<Guess> {
        if (lower.length < 4 || lower.length > MAX_WORD || lower.any { it !in 'a'..'z' && it != '\'' }) return emptyList()
        val model = language.model
        fun word(from: Int, to: Int): Entry? = byLower[lower.substring(from, to)]?.let { entry ->
            // "Tom" is listed after "tom", but at the start of "Tomwas" it is the name.
            if (from == 0 && capital) forms[entry.lower]?.firstOrNull { it[0].isUpperCase() }?.let { Entry(it, entry.lower, entry.frequency, entry.id) } ?: entry else entry
        }?.takeIf {
            // "Tomhas": what begins with a capital may begin with a name.
            from == 0 && capital && it.word[0].isUpperCase() && it.lower.length > 2 && it.frequency >= NAME || it.frequency >= when (to - from) { 1 -> if (lower[from] == 'a' || lower[from] == 'i') 0 else 999; 2 -> 160; 3 -> 112; else -> 100 }
        }
        fun after(a: Int, b: Entry, c: Entry): Double = if (model == null) Language.SLOPE * c.frequency + Language.CUT
            else ln(model.Place(a, if (b.id >= 0) b.id else if (b.word[0].isUpperCase()) LanguageModel.NAME else LanguageModel.UNKNOWN).likely(c.id, c.frequency).coerceAtLeast(1e-12))
        val context = here?.place?.b ?: LanguageModel.GAP
        fun text(entry: Entry) = if (entry.lower == "i") "I" else entry.word
        val found = ArrayList<Guess>()
        for (cut in 1 until lower.length) {
            val one = word(0, cut) ?: continue
            val first = here.ln(one)
            for (miss in 0..1) {
                val from = cut + miss
                if (from >= lower.length || miss == 1 && (lower[cut] !in BY_SPACE || cut < 2 || lower.length - from < 2)) continue
                val cost = if (miss == 1) weights.miss else weights.gap
                word(from, lower.length)?.let { two -> found += Guess("${text(one)} ${text(two)}", "${one.lower} ${two.lower}", first + after(context, one, two) - cost, true, named = one.word[0].isUpperCase()) }
                if (miss == 0 && lower.length >= 7) for (next in from + 1 until lower.length) {
                    val two = word(from, next) ?: continue
                    val three = word(next, lower.length) ?: continue
                    found += Guess("${text(one)} ${text(two)} ${text(three)}", "", first + after(context, one, two) + after(if (one.id >= 0) one.id else LanguageModel.UNKNOWN, two, three) - 2 * cost, true, named = one.word[0].isUpperCase())
                }
            }
        }
        return found.sortedByDescending { it.score }.take(2)
    }

    /** Called when the text box changes. */
    fun forget() { lastWord = ""; lastFound = emptyList(); lastTouches = null; readingOf = null; reading = null }

    private var lastWord = ""
    private var lastTouches: List<SwipePoint>? = null
    private var lastFound: List<Pair<Entry, Double>> = emptyList()

    /** The row above the keys and the fix ask about the same word, so the last answer is kept until the next word. */
    private fun corrections(lower: String, touches: List<SwipePoint>?, here: Language.Reading?): List<Guess> {
        val used = touches?.takeIf { it.size == lower.length }
        if (lower != lastWord || used != lastTouches) { lastFound = findCorrections(lower, used); lastWord = lower; lastTouches = used?.toList() }
        return lastFound.map { (entry, cost) -> Guess(entry.word, entry.lower, here.ln(entry) - weights.slip * cost, entry = entry) }.sortedByDescending { it.score }
    }

    /** The first letter is right, a neighbouring key, or swapped with the second. */
    private fun starts(lower: String, touches: List<SwipePoint>?): Set<Char> {
        val home = touches?.firstOrNull() ?: keys[lower[0]] ?: return emptySet()
        return keys.filterValues { hypot(it.x - home.x, it.y - home.y) <= NEAR }.keys + lower[0] + listOfNotNull(lower.getOrNull(1)?.takeIf { it in keys })
    }

    private fun findCorrections(lower: String, touches: List<SwipePoint>?): List<Pair<Entry, Double>> {
        if (lower.length > MAX_WORD) return emptyList()
        prepare(lower, touches)
        val limit = if (lower.length > 5) LONG_COST else if (lower.length > 2) SHORT_COST else TINY_COST
        val weight = weights.slip / Language.SLOPE
        val found = ArrayList<Triple<Entry, Double, Double>>()
        var worst = Double.NEGATIVE_INFINITY
        val missing = letters(lower).inv()
        for (letter in 0 until LETTERS) { var low = INSERT; for (i in lower.indices) if (rows[i][letter] < low) low = rows[i][letter]; least[letter] = low }
        fun apart(entry: Entry): Boolean {
            var rest = entry.letters and missing
            var sum = 0.0
            while (rest != 0) { sum += least[rest.countTrailingZeroBits()]; if (sum > limit) return true; rest = rest and (rest - 1) }
            return false
        }
        for (start in starts(lower, touches)) for (length in lower.length - 1..lower.length + 2) {
            for (entry in byShape[shape(start, length)].orEmpty()) {
                // A rarer word than those already found cannot win, however close it is.
                if (entry.frequency <= worst) break
                if (apart(entry) || entry.lower == lower) continue
                val cost = distance(lower, entry.lower, limit)
                if (cost > limit) continue
                found += Triple(entry, cost, entry.frequency - cost * weight)
                if (found.size >= MAX_NEAR * 2) {
                    found.sortByDescending { it.third }
                    while (found.size > MAX_NEAR) found.removeAt(found.lastIndex)
                    worst = found.last().third
                }
            }
        }
        return found.sortedByDescending { it.third }.take(MAX_NEAR).map { it.first to it.second }
    }

    /** What it costs to read letter number i of the typed word as another one. The place of the finger says more than the key. */
    private fun prepare(lower: String, touches: List<SwipePoint>?) {
        for (i in lower.indices) {
            val place = touches?.getOrNull(i)
            val row = rows[i]
            val key = keys[lower[i]]
            if (place == null || key == null) { replaceCost[index(lower[i])].copyInto(row); continue }
            val own = square(place.x - key.x) + square(place.y - key.y)
            for (letter in 0 until LETTERS) {
                val there = keys.getValue('a' + letter)
                row[letter] = (.35 + .4 * (square(place.x - there.x) + square(place.y - there.y) - own)).coerceIn(.12, replaceCost[index(lower[i])][letter].coerceAtLeast(.45) + .25).coerceAtMost(1.0)
            }
            row[LETTERS] = OTHER_REPLACE
        }
    }
    private fun square(value: Float) = value.toDouble() * value

    /**
     * Edit distance in which hitting a neighbouring key, swapping two letters, and doubling or not doubling one cost less.
     * With [open], the rest of [b] is free: only its beginning must match.
     */
    private fun distance(a: String, b: String, limit: Double, open: Boolean = false): Double {
        // Runs for thousands of words at each key press: no allocation and no map lookups here.
        val columns = min(b.length, if (open) a.length + 1 else b.length)
        rowB[0] = 0.0
        for (j in 1..columns) rowB[j] = rowB[j - 1] + insert(b, j - 1)
        for (i in 1..a.length) {
            val x = a[i - 1]
            val costs = rows[i - 1]
            val delete = if (i > 1 && a[i - 2] == x) DOUBLE else DELETE
            rowC[0] = rowB[0] + delete
            var lowest = rowC[0]
            for (j in 1..columns) {
                val y = b[j - 1]
                var cost = rowB[j - 1] + if (x == y) 0.0 else costs[index(y)]
                if (rowB[j] + delete < cost) cost = rowB[j] + delete
                val inserted = rowC[j - 1] + insert(b, j - 1)
                if (inserted < cost) cost = inserted
                if (i > 1 && j > 1 && x == b[j - 2] && a[i - 2] == y) {
                    val spelling = x.code + y.code == IE && (x == 'i' || x == 'e')
                    cost = min(cost, rowA[j - 2] + if (spelling) SPELLING_SWAP else SWAP)
                }
                rowC[j] = cost
                if (cost < lowest) lowest = cost
            }
            if (lowest > limit + SWAP) return Double.MAX_VALUE
            val spare = rowA
            rowA = rowB
            rowB = rowC
            rowC = spare
        }
        if (!open) return rowB[columns]
        var least = rowB[columns]
        for (j in 0 until columns) if (rowB[j] < least) least = rowB[j]
        return least
    }
    private fun insert(b: String, j: Int): Double = when { b[j] == '\'' || b[j] == '-' -> MARK; j > 0 && b[j - 1] == b[j] -> DOUBLE; else -> INSERT }

    private var rowA = DoubleArray(MAX_WORD + 3)
    private var rowB = DoubleArray(MAX_WORD + 3)
    private var rowC = DoubleArray(MAX_WORD + 3)
    private val least = DoubleArray(LETTERS)
    private val rows = Array(MAX_WORD) { DoubleArray(LETTERS + 1) }
    private val replaceCost = Array(LETTERS + 1) { x -> DoubleArray(LETTERS + 1) { y ->
        val from = keys['a' + x]
        val to = keys['a' + y]
        if (from == null || to == null) OTHER_REPLACE
        else min(if ('a' + x in VOWELS && 'a' + y in VOWELS) .7 else 1.0, 0.45 + 0.3 * hypot((from.x - to.x).toDouble(), (from.y - to.y).toDouble()))
    } }
    /** The apostrophe and anything else share the last place. */
    private fun index(c: Char): Int = (c - 'a').let { if (it in 0 until LETTERS) it else LETTERS }

    private fun shape(first: Char, length: Int) = first.code * 64 + min(length, 63)

    companion object {
        const val MAX_WORD = SwipeLexicon.MAX_WORD
        val WORD = Regex("[A-Za-z][A-Za-z'-]{0,${MAX_WORD - 1}}")
        private const val PERSONAL_FREQUENCY = 170
        private const val MIN_FIX = 3
        /** So likely two words in a row are words on their own. */
        private const val PLAIN = -11.0
        private const val FIX_FREQUENCY = 75
        private const val WELL_KNOWN = 112
        private const val NAME = 85
        /** The model knows no single names, so it finds each of them less likely than it is. */
        private const val NAMED = 5.0
        private const val ABBREVIATION = 90
        private const val MAX_FOUND = 6
        private const val MAX_NEAR = 14
        private const val COMMON = 700
        /** Below this, a word is not among the 50,000 most common. */
        private const val RARE = 65
        private const val TINY_COST = .8
        private const val SHORT_COST = 1.05
        private const val LONG_COST = 1.7
        private const val START_COST = .8
        private const val NEAR = 1.6f
        private const val INSERT = 0.8
        private const val DELETE = 0.9
        /** One letter too few or too many of a pair: "begining", "comming". */
        private const val DOUBLE = .5
        private const val MARK = .3
        private const val SWAP = 0.55
        /** "ie" for "ei" is a common spelling mistake, not a slip of the finger. */
        private const val SPELLING_SWAP = 0.2
        private const val IE = 'i'.code + 'e'.code
        private const val OTHER_REPLACE = 0.6
        private const val LETTERS = 26
        private fun letters(word: String): Int { var bits = 0; for (c in word) if (c in 'a'..'z') bits = bits or (1 shl (c - 'a')); return bits }
        private const val VOWELS = "aeiou"
        /** The keys right above the space bar. */
        private const val BY_SPACE = "cvbnm"
    }
}
