package com.goreecloud.keyboard.live

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Locale

/**
 * What the person often writes: words, pairs and triples with a count, never a sentence. It makes the keyboard expect what this person says.
 * Everything here is personal: encrypted on the phone, left out of backups, never logged and never sent. Used from the main thread.
 */
internal class Patterns {
    private inner class Counts(val most: Int) {
        val all = HashMap<String, Int>()
        var sum = 0
        fun add(key: String, by: Int = 1) { all[key] = ((all[key] ?: 0) + by).coerceAtMost(MAX_COUNT); sum += by; if (all.size > most) { shrink(); recount() } }
        /** When it is full, everything counts half, and what was written once is forgotten. New habits replace old ones. */
        fun shrink() {
            while (all.size > most * 3 / 4) {
                val next = all.mapValues { it.value / 2 }.filterValues { it > 0 }
                if (next.size == all.size && next == all) break
                all.clear(); all.putAll(next)
            }
            sum = all.values.sum()
        }
        fun put(key: String, count: Int) { all[key] = count; sum += count }
    }
    private val words = Counts(MAX_WORDS)
    private val pairs = Counts(MAX_PAIRS)
    private val triples = Counts(MAX_PAIRS)
    /** How often something followed a word or a pair. */
    private val after = HashMap<String, Int>()
    /** How the person writes a word that the lists do not know. */
    private val shown = HashMap<String, String>()
    var changed = false
        private set
    /** Rises when a new word becomes known. */
    var version = 0
        private set
    val isEmpty get() = words.all.isEmpty()
    val size get() = words.all.size

    /** One finished [word] after up to two others of the same sentence. [listed] says that the bundled lists know it. */
    fun learn(first: String?, second: String?, word: String, listed: Boolean) {
        if (!WORD.matches(word)) return
        val lower = word.lowercase(Locale.ROOT)
        val before = words.all[lower] ?: 0
        words.add(lower)
        if (!listed) {
            shown[lower] = if (word.any { it.isLowerCase() }) word else shown[lower] ?: word
            if (before < KNOWN && before + 1 >= KNOWN) version++
        }
        val two = second?.lowercase(Locale.ROOT)?.takeIf(WORD::matches) ?: if (second == START) START else null
        if (two != null) {
            bump(two); pairs.add("$two $lower")
            val one = first?.lowercase(Locale.ROOT)?.takeIf(WORD::matches)
            if (one != null && two != START) { bump("$one $two"); triples.add("$one $two $lower") }
        }
        changed = true
    }
    private fun bump(key: String) { after[key] = (after[key] ?: 0) + 1; if (after.size > MAX_PAIRS * 2) recount() }
    private fun recount() {
        after.clear()
        if (shown.size > MAX_WORDS) shown.keys.retainAll(words.all.keys)
        (pairs.all + triples.all).forEach { (key, count) -> val context = key.substringBeforeLast(' '); after[context] = (after[context] ?: 0) + count }
    }

    /** The person took a fix back, so this spelling is meant. */
    fun keep(word: String) {
        if (!WORD.matches(word)) return
        val lower = word.lowercase(Locale.ROOT)
        // Once can be a mistake. The second time, or when the word is used again, it counts as one.
        words.add(lower, KNOWN - 1); shown[lower] = word; version++; changed = true
    }

    /** Words of the person's own, written often enough to be no slip. */
    fun ownWords(): List<String> = shown.filter { (words.all[it.key] ?: 0) >= KNOWN }.values.toList()
    fun knows(lower: String) = lower in shown && (words.all[lower] ?: 0) >= KNOWN

    /** Mixes what the person usually writes here into the general chance [p]. Without a habit, [p] stays as it is. */
    fun mix(first: String?, second: String?, lower: String, p: Double): Double {
        if (words.sum == 0) return p
        val three = if (first != null && second != null) after["$first $second"] ?: 0 else 0
        val two = if (second != null) after[second] ?: 0 else 0
        val m3 = if (three > 0) .5 * three / (three + 2.0) else .0
        val m2 = if (two > 0) .3 * two / (two + 4.0) else .0
        val m1 = .15 * words.sum / (words.sum + 300.0)
        var own = m1 * (words.all[lower] ?: 0) / words.sum
        if (two > 0) own += m2 * (pairs.all["$second $lower"] ?: 0) / two
        if (three > 0) own += m3 * (triples.all["$first $second $lower"] ?: 0) / three
        return own + (1 - m1 - m2 - m3) * p
    }

    /** What the person wrote after these words before. */
    fun next(first: String?, second: String?): List<String> {
        val found = LinkedHashSet<String>()
        fun take(counts: Counts, context: String) = counts.all.entries.filter { it.key.startsWith("$context ") && it.key.indexOf(' ', context.length + 1) < 0 && it.value >= 2 }
            .sortedByDescending { it.value }.take(8).forEach { found += it.key.substring(context.length + 1) }
        if (first != null && second != null && "$first $second" in after) take(triples, "$first $second")
        if (second != null && second in after) take(pairs, second)
        return found.toList()
    }
    /** Words of the person's own that begin with [lower]. */
    fun starting(lower: String): List<String> = shown.keys.filter { it.length > lower.length && it.startsWith(lower) && (words.all[it] ?: 0) >= 2 }
    fun written(lower: String): String = shown[lower] ?: lower

    fun encode(): ByteArray {
        changed = false
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(2)
            listOf(words, pairs, triples).forEach { counts -> out.writeInt(counts.all.size); counts.all.forEach { (key, count) -> out.writeUTF(key); out.writeShort(count) } }
            val own = shown.filterKeys { it in words.all }
            out.writeInt(own.size); own.forEach { (key, value) -> out.writeUTF(key); out.writeUTF(value) }
        }
        return bytes.toByteArray()
    }

    companion object {
        const val START = "^"
        /** So often a word must be written before it counts as one. */
        const val KNOWN = 3
        private const val MAX_WORDS = 3_000
        private const val MAX_PAIRS = 7_000
        private const val MAX_COUNT = 30_000
        private val WORD = Regex("[A-Za-z](?:['-]?[A-Za-z]){0,23}")

        fun decode(bytes: ByteArray): Patterns = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val version = input.readInt()
            // The first test build gave a word that was taken back too much weight. Its few counts start anew.
            if (version == 1) return@use Patterns()
            require(version == 2)
            val all = Patterns()
            listOf(all.words, all.pairs, all.triples).forEachIndexed { index, counts ->
                val size = input.readInt()
                require(size in 0..counts.most)
                repeat(size) {
                    val key = input.readUTF(); val count = input.readUnsignedShort()
                    require(count in 1..MAX_COUNT && key.split(' ').let { parts -> parts.size == index + 1 && parts.all { it == START || WORD.matches(it) } })
                    counts.put(key, count)
                }
            }
            val own = input.readInt()
            require(own in 0..MAX_WORDS)
            repeat(own) { val key = input.readUTF(); val value = input.readUTF(); require(WORD.matches(value) && value.lowercase(Locale.ROOT) == key); all.shown[key] = value }
            require(input.read() == -1)
            all.recount()
            all
        }
    }
}
