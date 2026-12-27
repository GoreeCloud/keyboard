package com.goreecloud.keyboard.live

import com.goreecloud.keyboard.swipe.SwipeLayout
import com.goreecloud.keyboard.swipe.SwipeLexicon
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min

/** How a word is written: `hello`, `Hello` or `HELLO`. */
internal enum class Casing {
    AS_LISTED, CAPITAL, UPPER;

    fun apply(word: String): String = when (this) {
        AS_LISTED -> word
        CAPITAL -> word.replaceFirstChar { it.uppercaseChar() }
        UPPER -> word.uppercase(Locale.ROOT)
    }

    companion object {
        fun of(word: String): Casing = when {
            word.count { it.isLetter() } > 1 && word == word.uppercase(Locale.ROOT) -> UPPER
            word.firstOrNull()?.isUpperCase() == true -> CAPITAL
            else -> AS_LISTED
        }
    }
}

/**
 * Finishes and corrects single English words from the bundled list and the person's own saved words.
 * Offline and pure: it learns nothing and keeps nothing between calls.
 */
internal class WordHelper(lexicon: SwipeLexicon, personal: Set<String> = emptySet()) {
    private class Entry(val word: String, val lower: String, val frequency: Int)

    private val sorted: List<Entry>
    private val byLower: Map<String, Entry>
    private val contractions = HashMap<String, String>()
    private val byShape = HashMap<Int, MutableList<Entry>>()
    private val keys = SwipeLayout.qwerty().centers

    init {
        val all = LinkedHashMap<String, Entry>(lexicon.words.size * 2)
        lexicon.words.forEach { item ->
            val lower = item.word.lowercase(Locale.ROOT)
            all[lower] = Entry(item.word, lower, item.frequency)
        }
        personal.forEach { word ->
            val lower = word.lowercase(Locale.ROOT)
            if (WORD.matches(word)) all[lower] = Entry(all[lower]?.word ?: word, lower, PERSONAL_FREQUENCY)
        }
        byLower = all
        sorted = all.values.sortedBy { it.lower }
        // The list is ordered by frequency, so the most common contraction wins.
        all.values.forEach { entry ->
            if ('\'' in entry.lower && !entry.lower.endsWith("'s")) {
                val plain = entry.lower.replace("'", "")
                if (plain !in all) contractions.putIfAbsent(plain, entry.word)
            }
            byShape.getOrPut(shape(entry.lower[0], entry.lower.length)) { mutableListOf() }.add(entry)
        }
        contractions["i"] = "I"
    }

    fun known(word: String): Boolean = word.lowercase(Locale.ROOT) in byLower

    /** The word to write in place of [typed] when the person moves on, or null to leave it alone. */
    fun fix(typed: String, sentenceStart: Boolean = false): String? {
        if (!WORD.matches(typed)) return null
        val lower = typed.lowercase(Locale.ROOT)
        val casing = Casing.of(typed)
        if (casing == Casing.UPPER) return null
        contractions[lower]?.let { return casing.apply(it).takeIf { word -> word != typed } }
        val own = byLower[lower]
        // "english" becomes "English". A capital that the person typed is never taken away.
        if (own != null) return own.word.takeIf { casing == Casing.AS_LISTED && it != typed && it[0].isUpperCase() }
        // An unknown word with a capital inside a sentence is probably a name.
        if (casing == Casing.CAPITAL && !sentenceStart) return null
        if (lower.length < MIN_FIX) return null
        val best = corrections(lower).firstOrNull() ?: return null
        return if (best.frequency >= FIX_FREQUENCY) casing.apply(best.word) else null
    }

    /** Other words to offer for [typed], best first. The typed word itself is never repeated. */
    fun suggest(typed: String, limit: Int = 2): List<String> {
        if (!WORD.matches(typed)) return emptyList()
        val lower = typed.lowercase(Locale.ROOT)
        val casing = Casing.of(typed)
        val near = if (lower.length >= 2 && lower !in byLower) corrections(lower) else emptyList()
        val found = completions(lower).map { it to rank(it, lower) } + near.map { it to it.frequency + CORRECTION_BONUS }
        return found.sortedByDescending { it.second }.map { casing.apply(it.first.word) }
            .filter { it != typed }.distinct().take(limit)
    }

    private fun rank(entry: Entry, typed: String) = entry.frequency - LENGTH_COST * (entry.lower.length - typed.length)

    private fun completions(lower: String): List<Entry> {
        var low = 0
        var high = sorted.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (sorted[middle].lower < lower) low = middle + 1 else high = middle
        }
        val best = ArrayList<Entry>(MAX_FOUND + 1)
        var index = low
        while (index < sorted.size && sorted[index].lower.startsWith(lower)) {
            val entry = sorted[index++]
            if (entry.lower == lower) continue
            val at = best.indexOfFirst { rank(entry, lower) > rank(it, lower) }
            if (at >= 0) best.add(at, entry) else if (best.size < MAX_FOUND) best.add(entry)
            if (best.size > MAX_FOUND) best.removeAt(best.lastIndex)
        }
        return best
    }

    private fun corrections(lower: String): List<Entry> {
        val limit = if (lower.length > 5) LONG_COST else SHORT_COST
        // The first letter is right, a neighbouring key, or swapped with the second.
        val home = keys[lower[0]] ?: return emptyList()
        val starts = keys.filterValues { hypot(it.x - home.x, it.y - home.y) <= NEAR }.keys + listOfNotNull(lower.getOrNull(1))
        val found = ArrayList<Pair<Entry, Double>>()
        for (start in starts) for (length in lower.length - 1..lower.length + 1) {
            for (entry in byShape[shape(start, length)].orEmpty()) {
                val cost = distance(lower, entry.lower, limit)
                if (cost <= limit) found += entry to entry.frequency - cost * COST_WEIGHT
            }
        }
        return found.sortedByDescending { it.second }.take(MAX_FOUND).map { it.first }
    }

    /** Edit distance in which hitting a neighbouring key and swapping two letters cost less. */
    private fun distance(a: String, b: String, limit: Double): Double {
        var beforePrevious = DoubleArray(b.length + 1)
        var previous = DoubleArray(b.length + 1) { it * INSERT }
        var current = DoubleArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i * DELETE
            var lowest = current[0]
            for (j in 1..b.length) {
                val x = a[i - 1]
                val y = b[j - 1]
                var cost = min(min(previous[j] + DELETE, current[j - 1] + INSERT), previous[j - 1] + replace(x, y))
                if (i > 1 && j > 1 && x == b[j - 2] && a[i - 2] == y) cost = min(cost, beforePrevious[j - 2] + if (x.code + y.code == IE && (x == 'i' || x == 'e')) SPELLING_SWAP else SWAP)
                current[j] = cost
                lowest = min(lowest, cost)
            }
            if (lowest > limit + SWAP) return Double.MAX_VALUE
            val spare = beforePrevious
            beforePrevious = previous
            previous = current
            current = spare
        }
        return previous[b.length]
    }

    private fun replace(x: Char, y: Char): Double {
        if (x == y) return 0.0
        val from = keys[x] ?: return OTHER_REPLACE
        val to = keys[y] ?: return OTHER_REPLACE
        return min(1.0, 0.45 + 0.3 * hypot((from.x - to.x).toDouble(), (from.y - to.y).toDouble()))
    }

    private fun shape(first: Char, length: Int) = first.code * 64 + min(length, 63)

    companion object {
        const val MAX_WORD = SwipeLexicon.MAX_WORD
        val WORD = Regex("[A-Za-z][A-Za-z']{0,${MAX_WORD - 1}}")
        private const val PERSONAL_FREQUENCY = 170
        private const val MIN_FIX = 3
        private const val FIX_FREQUENCY = 90
        private const val MAX_FOUND = 6
        private const val LENGTH_COST = 6
        private const val CORRECTION_BONUS = 8
        private const val SHORT_COST = 1.05
        private const val LONG_COST = 1.7
        private const val COST_WEIGHT = 60.0
        private const val NEAR = 1.6f
        private const val INSERT = 0.8
        private const val DELETE = 0.9
        private const val SWAP = 0.55
        /** "ie" for "ei" is a common spelling mistake, not a slip of the finger. */
        private const val SPELLING_SWAP = 0.2
        private const val IE = 'i'.code + 'e'.code
        private const val OTHER_REPLACE = 0.6
    }
}
