package com.goreecloud.keyboard.live

import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * How likely a word is after the two before it. Ships with the app, is read-only and works offline.
 *
 * Four views are mixed: the two words before, the one before, the kinds of the words before (learned from the company that words keep,
 * so verbs, pronouns, adjectives, family members and so on), and the word alone. See scripts/build_language_model.py.
 * The file stays one block of bytes, so that it costs little more memory than its own size.
 */
internal class LanguageModel private constructor(private val bytes: ByteArray) {
    private val head = ByteBuffer.wrap(bytes)
    val size = head.getInt(8)
    private val kinds = head.getInt(12)
    private val pairs = head.getInt(16)
    private val triples = head.getInt(20)
    private val text = head.getInt(24)
    /** Turns the rank of a word in the big list into how often it comes. */
    val slope = head.getFloat(40).toDouble()
    val cut = head.getFloat(44).toDouble()
    private val kindShare = head.getFloat(48).toDouble()
    private val flags = HEADER + text
    private val kind = flags + size
    private val alone = kind + size
    private val within = alone + size
    private val rest = within + size
    private val kindTable = rest + size
    private val at = kindTable + kinds * kinds * kinds
    private val pairWord = at + 4 * (size + 1)
    private val pairShare = pairWord + 2 * pairs
    private val pairMany = pairShare + pairs
    private val pairRest = pairMany + pairs
    private val tripleWord = pairRest + pairs
    private val tripleShare = tripleWord + 2 * triples
    val words: List<String>
    private val ids: HashMap<String, Int>

    init {
        require(size in 5..60_000 && kinds in 5..200 && pairs in 0..3_000_000 && triples in 0..4_000_000 && text > 0)
        require(bytes.size == tripleShare + triples) { "Language model is damaged" }
        words = String(bytes, HEADER, text, Charsets.US_ASCII).split('\n')
        require(words.size == size && int(at) == 0 && int(at + 4 * size) == pairs)
        ids = HashMap(size * 2)
        words.forEachIndexed { index, word -> ids[word.lowercase()] = index }
    }

    fun id(lower: String): Int = ids[lower] ?: -1
    /** Violence, sex, drugs and insults can be typed, but are never offered out of the blue. */
    fun unwelcome(id: Int) = bytes[flags + id].toInt() and 1 != 0
    /** After a word for a group of people nothing is offered, because what follows is an opinion. */
    fun people(id: Int) = bytes[flags + id].toInt() and 2 != 0

    private fun int(from: Int) = head.getInt(from)
    private fun short(from: Int) = (bytes[from].toInt() and 255 shl 8) or (bytes[from + 1].toInt() and 255)
    private fun p(from: Int): Double = TABLE[bytes[from].toInt() and 255]

    /** Where the words after [a] [b] are written down. */
    inner class Place(val a: Int, val b: Int) {
        private val from = int(at + 4 * b)
        private val to = int(at + 4 * (b + 1))
        private val restTwo = p(rest + b)
        private var three = 0
        private var threeMany = 0
        private var restThree = 1.0
        private val row = kindTable + ((bytes[kind + a].toInt() and 255) * kinds + (bytes[kind + b].toInt() and 255)) * kinds

        init {
            val here = find(pairWord, int(at + 4 * a), int(at + 4 * (a + 1)), b)
            if (here >= 0) {
                threeMany = bytes[pairMany + here].toInt() and 255
                if (threeMany > 0) { three = starts(here); restThree = p(pairRest + here) }
            }
        }

        fun likely(id: Int, frequency: Int): Double {
            var p = (1 - kindShare) * if (id < 0) .25 * exp(slope * frequency + cut) else p(alone + id)
            if (id >= 0) {
                p += kindShare * p(row + (bytes[kind + id].toInt() and 255)) * p(within + id)
                p *= restTwo
                val two = find(pairWord, from, to, id)
                if (two >= 0) p += p(pairShare + two)
                p *= restThree
                if (threeMany > 0) { val found = find(tripleWord, three, three + threeMany, id); if (found >= 0) p += p(tripleShare + found) }
            } else p *= restTwo * restThree
            return p
        }

        /** The words that were really seen here, each once. */
        inline fun each(take: (Int) -> Unit) {
            for (i in three until three + threeMany) take(short(tripleWord + 2 * i))
            for (i in from until to) { val id = short(pairWord + 2 * i); if (threeMany == 0 || find(tripleWord, three, three + threeMany, id) < 0) take(id) }
        }
        val known get() = to - from + threeMany

        /** Like [each], but only the [many] or so that come most often. After "the" there are thousands. */
        inline fun often(many: Int, take: (Int) -> Unit) {
            val counts = IntArray(256)
            for (i in from until to) counts[bytes[pairShare + i].toInt() and 255]++
            var least = 0
            var sum = counts[0]
            while (least < 255 && sum < many) sum += counts[++least]
            for (i in three until three + threeMany) take(short(tripleWord + 2 * i))
            for (i in from until to) if (bytes[pairShare + i].toInt() and 255 <= least) take(short(pairWord + 2 * i))
        }
    }

    /** First triple of a pair. Kept as running sums for every 64th pair, because one number for each would cost megabytes. */
    private val sums = IntArray(pairs / 64 + 1).also { sums ->
        var sum = 0
        for (i in 0 until pairs) { if (i % 64 == 0) sums[i / 64] = sum; sum += bytes[pairMany + i].toInt() and 255 }
        require(sum == triples) { "Language model is damaged" }
    }
    private fun starts(pair: Int): Int {
        var sum = sums[pair / 64]
        for (i in pair / 64 * 64 until pair) sum += bytes[pairMany + i].toInt() and 255
        return sum
    }

    private fun find(table: Int, from: Int, to: Int, id: Int): Int {
        var low = from
        var high = to - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val there = short(table + 2 * middle)
            if (there == id) return middle
            if (there < id) low = middle + 1 else high = middle - 1
        }
        return -1
    }

    companion object {
        const val ASSET = "lexicon/en_US.lm"
        const val START = 0
        const val GAP = 1
        const val NAME = 2
        const val UNKNOWN = 3
        private const val HEADER = 56
        private const val MAX_BYTES = 16 * 1024 * 1024
        private val TABLE = DoubleArray(256) { exp(-it / 16.0) }

        fun read(input: InputStream): LanguageModel {
            val bytes = input.readBytes()
            require(bytes.size in HEADER..MAX_BYTES && String(bytes, 0, 8, Charsets.US_ASCII) == "GCLM0001") { "Not a language model" }
            return LanguageModel(bytes)
        }
    }
}
