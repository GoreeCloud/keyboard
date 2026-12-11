package com.goreecloud.keyboard.typing

import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

internal enum class SuggestionKind { COMPLETION, CORRECTION }
internal data class Suggestion(val word: String, val kind: SuggestionKind, val distance: Int)

/**
 * Bounded, deterministic English seed engine. Explicit opt-in at every call.
 * Never reads an editor, applies a correction, learns, persists, or uses a network.
 * Not yet wired to the IME; session policy and application are a separate milestone.
 */
internal class SuggestionEngine(words: List<String> = EnglishLexicon.words,
    private val prefixOnly: Set<String> = emptySet()) {
    private data class Entry(val word: String, val priority: Int)
    private val entries: List<Entry>
    private val exact: Set<String>
    init {
        require(words.size <= MAX_WORDS) { "Lexicon size exceeds bound" }
        require(words.all { VALID_WORD.matches(it) }) { "Invalid seed vocabulary" }
        entries = words.distinct().mapIndexed { index, word -> Entry(word, index) }
        exact = entries.mapTo(HashSet()) { it.word }
    }

    fun suggest(token: String, allowed: Boolean = false): List<Suggestion> {
        if (!allowed || token.length !in 1..MAX_TOKEN || !ASCII_WORD.matches(token)) return emptyList()
        val lowercase = token.lowercase(Locale.ROOT)
        val casing = when {
            token == lowercase -> 0
            token == token.uppercase(Locale.ROOT) -> 2
            token == lowercase.replaceFirstChar { it.uppercaseChar() } -> 1
            else -> return emptyList()
        }
        fun display(word: String): String = when (casing) {
            2 -> word.uppercase(Locale.ROOT)
            1 -> word.replaceFirstChar { it.uppercaseChar() }
            else -> word
        }
        val completions = entries.asSequence()
            .filter { it.word != lowercase && it.word.startsWith(lowercase) }
            .take(MAX_RESULTS)
            .map { Suggestion(display(it.word), SuggestionKind.COMPLETION, 0) }
            .toList()
        if (completions.size == MAX_RESULTS || lowercase in exact || token.length < 3) return completions
        val maxDistance = if (token.length >= 6) 2 else 1
        val corrections = entries.asSequence()
            .filter { it.word !in prefixOnly && !it.word.startsWith(lowercase) && abs(it.word.length - lowercase.length) <= maxDistance }
            .map { it to editDistance(lowercase, it.word) }
            .filter { (_, distance) -> distance in 1..maxDistance }
            .sortedWith(compareBy<Pair<Entry, Int>> { it.second }.thenBy { it.first.priority })
            .take(MAX_RESULTS - completions.size)
            .map { (entry, distance) -> Suggestion(display(entry.word), SuggestionKind.CORRECTION, distance) }
            .toList()
        return completions + corrections
    }

    companion object {
        const val MAX_TOKEN = 24
        const val MAX_WORDS = 5000
        const val MAX_RESULTS = 3
        private val VALID_WORD = Regex("[a-z]{1,$MAX_TOKEN}")
        private val ASCII_WORD = Regex("[A-Za-z]{1,$MAX_TOKEN}")

        // Optimal string alignment distance: insertion, deletion, substitution, adjacent transposition.
        // Both strings are bounded by caller and vocabulary validation.
        internal fun editDistance(a: String, b: String): Int {
            require(a.length <= MAX_TOKEN && b.length <= MAX_TOKEN)
            var prevPrev = IntArray(b.length + 1)
            var prev = IntArray(b.length + 1) { it }
            var current = IntArray(b.length + 1)
            for (i in 1..a.length) {
                current[0] = i
                for (j in 1..b.length) {
                    val substitution = if (a[i - 1] == b[j - 1]) 0 else 1
                    var distance = min(min(prev[j] + 1, current[j - 1] + 1), prev[j - 1] + substitution)
                    if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                        distance = min(distance, prevPrev[j - 2] + 1)
                    }
                    current[j] = distance
                }
                val spare = prevPrev
                prevPrev = prev
                prev = current
                current = spare
            }
            return prev[b.length]
        }
    }
}
