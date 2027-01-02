package com.goreecloud.keyboard.live

import java.io.InputStream
import java.util.Locale

/**
 * Which words often follow one or two others. Read-only counts that ship with the app: no learning, no history and no network.
 * The file stays one block of bytes, sorted by context, so that it costs little more memory than its own size.
 */
internal class NextWordList private constructor(private val bytes: ByteArray, private val starts: IntArray) {
    val size: Int get() = starts.size

    /** The words for exactly this context, most common first. */
    fun after(context: String): List<String> {
        var low = 0
        var high = starts.size - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val order = compare(starts[middle], context)
            if (order == 0) return wordsAt(starts[middle] + context.length + 1)
            if (order < 0) low = middle + 1 else high = middle - 1
        }
        return emptyList()
    }

    /** Compares the context that begins at [start] with [context]. The tab that ends it sorts before every letter. */
    private fun compare(start: Int, context: String): Int {
        for (index in context.indices) {
            val there = bytes[start + index].toInt()
            if (there == TAB) return -1
            val order = there - context[index].code
            if (order != 0) return order
        }
        return bytes[start + context.length] - TAB
    }

    private fun wordsAt(from: Int): List<String> {
        var end = from
        while (end < bytes.size && bytes[end].toInt() != NEW_LINE) end++
        return String(bytes, from, end - from, Charsets.US_ASCII).split(' ')
    }

    companion object {
        const val ASSET = "lexicon/en_US_next.tsv"
        const val MAX_BYTES = 2 * 1024 * 1024
        private const val TAB = '\t'.code
        private const val NEW_LINE = '\n'.code
        private const val WORD = "[A-Za-z]+(?:'[A-Za-z]+)*"
        private val LINE = Regex("(?:\\^|[a-z]+(?:'[a-z]+)*(?: [a-z]+(?:'[a-z]+)*)?)\t$WORD(?:_$WORD){0,2}(?: $WORD(?:_$WORD){0,2}){0,31}")

        /** Lines are `context<TAB>words`, sorted; lines starting with `#` describe the source. A malformed list is refused as a whole. */
        fun read(input: InputStream): NextWordList {
            val bytes = input.readBytes()
            require(bytes.size in 1..MAX_BYTES && bytes.last().toInt() == NEW_LINE) { "Next-word list out of bounds" }
            val starts = ArrayList<Int>(40_000)
            var start = 0
            var before = ""
            for (index in bytes.indices) {
                if (bytes[index].toInt() != NEW_LINE) continue
                if (bytes[start].toInt() != '#'.code) {
                    val line = String(bytes, start, index - start, Charsets.US_ASCII)
                    require(LINE.matches(line)) { "Invalid next-word line" }
                    val context = line.substring(0, line.indexOf('\t'))
                    require(context > before) { "Next-word list is not sorted" }
                    before = context
                    starts += start
                }
                start = index + 1
            }
            require(starts.isNotEmpty()) { "Next-word list is empty" }
            return NextWordList(bytes, starts.toIntArray())
        }
    }
}

/** Looks only at the one or two plain words right before the cursor. Anything else gives no words. */
internal object NextWordEngine {
    const val CONTEXT_LIMIT = 48
    const val SHOWN = 3
    private const val START = "^"
    private const val LONG = 24
    private val token = Regex("[A-Za-z]+(?:'[A-Za-z]+)*")
    private val spaces = Regex(" +")
    private val SENTENCE_END = Regex("[A-Za-z'][.!?]+ +$")

    fun predict(list: NextWordList?, before: String): List<String> {
        if (list == null || before.length !in 2..CONTEXT_LIMIT || before.last() != ' ') return emptyList()
        if (SENTENCE_END.containsMatchIn(before)) return list.after(START).take(SHOWN).map { it.replaceFirstChar(Char::uppercaseChar) }
        val (prior, last) = context(before) ?: return emptyList()
        return prior?.let { list.after("$it $last") }.orEmpty().ifEmpty { list.after(last) }.take(SHOWN).map { it.replace('_', ' ') }
    }

    /**
     * How well each word fits after [before], from 0 to about 1.5. Words that are not in the map are simply unknown here, not wrong.
     * It ranks what a finger or a few letters could mean. It never adds a word by itself.
     */
    fun fits(list: NextWordList?, before: String): Map<String, Double> {
        if (list == null || before.length !in 2..CONTEXT_LIMIT || before.last() != ' ') return emptyMap()
        val found = HashMap<String, Double>()
        fun add(words: List<String>, weight: (Int) -> Double) = words.filter { '_' !in it }.forEachIndexed { index, word ->
            val key = word.lowercase(Locale.ROOT)
            found[key] = maxOf(found[key] ?: 0.0, weight(index))
        }
        if (SENTENCE_END.containsMatchIn(before)) add(list.after(START)) { 1.0 - it / LONG.toDouble() }
        else {
            val (prior, last) = context(before) ?: return emptyMap()
            add(list.after(last)) { 1.0 - it * .8 / LONG }
            if (prior != null) add(list.after("$prior $last")) { 1.5 - it * .15 }
        }
        return found
    }

    /** The word before the cursor and the one before it, when both are plain words of the same sentence. */
    private fun context(before: String): Pair<String?, String>? {
        val line = before.substring(before.lastIndexOf('\n') + 1).replace('’', '\'')
        // The window can begin in the middle of a word. Such a piece is never used.
        val whole = if (before.length == CONTEXT_LIMIT && line.length == before.length) line.substringAfter(' ') else line
        val words = whole.trim(' ').split(spaces)
        val last = words.last().takeIf(token::matches)?.lowercase(Locale.ROOT) ?: return null
        // A word that ends with a mark belongs to the sentence or the part before.
        val prior = words.getOrNull(words.lastIndex - 1)?.takeIf(token::matches)?.lowercase(Locale.ROOT)
        return prior to last
    }
}
