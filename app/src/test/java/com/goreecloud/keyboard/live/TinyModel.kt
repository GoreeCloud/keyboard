package com.goreecloud.keyboard.live

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import kotlin.math.ln
import kotlin.math.roundToInt

/** A language model for tests. Lines are `one or two words<TAB>what follows, most likely first`. "^" begins a sentence. */
internal fun tinyModel(vararg lines: String): LanguageModel = LanguageModel.read(tinyBytes(*lines).inputStream())

internal fun tinyBytes(vararg lines: String): ByteArray {
    val follows = lines.associate { line -> line.split('\t').let { (before, after) -> before to after.split(' ') } }
    val words = listOf("^", ".", "@", "?") + follows.flatMap { (before, after) -> before.split(' ') + after }.filter { it != "^" }.distinct()
    val ids = words.withIndex().associate { it.value to it.index }
    // Every triple needs its pair.
    val pairs = HashMap<Pair<Int, Int>, Double>()
    val triples = HashMap<Triple<Int, Int, Int>, Double>()
    follows.forEach { (before, after) ->
        val context = before.split(' ').map(ids::getValue)
        after.forEachIndexed { index, word ->
            val p = .4 / (index + 1)
            if (context.size == 1) pairs[context[0] to ids.getValue(word)] = p
            else { pairs.putIfAbsent(context[0] to context[1], .1); triples[Triple(context[0], context[1], ids.getValue(word))] = p }
        }
    }
    fun byte(p: Double) = (-16 * ln(p)).roundToInt().coerceIn(0, 255)
    val text = words.joinToString("\n").toByteArray()
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use { out ->
        val sorted = pairs.entries.sortedWith(compareBy({ it.key.first }, { it.key.second }))
        val three = triples.entries.sortedWith(compareBy({ it.key.first }, { it.key.second }, { it.key.third }))
        out.writeBytes("GCLM0001")
        listOf(words.size, 5, pairs.size, triples.size, text.size, 0, 0, 0).forEach(out::writeInt)
        listOf(.0389f, -11.9f, .7f, 0f).forEach(out::writeFloat)
        out.write(text)
        fun row(value: (Int) -> Int) = words.indices.forEach { out.writeByte(value(it)) }
        row { 0 }; row { minOf(it, 4) }; row { byte(.01) }; row { byte(.01) }; row { byte(.5) }
        repeat(125) { out.writeByte(byte(.1)) }
        (0..words.size).forEach { id -> out.writeInt(sorted.count { it.key.first < id }) }
        sorted.forEach { out.writeShort(it.key.second) }; sorted.forEach { out.writeByte(byte(it.value)) }
        sorted.forEach { pair -> out.writeByte(three.count { it.key.first == pair.key.first && it.key.second == pair.key.second }) }
        sorted.forEach { pair -> out.writeByte(if (three.any { it.key.first == pair.key.first && it.key.second == pair.key.second }) byte(.3) else 0) }
        three.forEach { out.writeShort(it.key.third) }; three.forEach { out.writeByte(byte(it.value)) }
    }
    return bytes.toByteArray()
}
