package com.goreecloud.keyboard.swipe

import java.io.File
import java.util.Random
import kotlin.math.ceil
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Simulated swipes, not recordings of a person: aim errors at every letter, rounded corners, drift and jitter.
 * They protect against regressions. They do not prove how well the keyboard works for a real hand.
 */
class SwipeDecoderTest {
    private val layout = SwipeLayout.qwerty()

    private fun swipe(word: String, random: Random, aim: Double, rounding: Int, rate: Double = 0.18): List<SwipePoint> {
        val keys = word.lowercase().filter { it in 'a'..'z' }
        val driftX = random.nextGaussian() * aim * 0.4
        val driftY = random.nextGaussian() * aim * 0.4
        val aims = keys.mapIndexed { i, c ->
            val edge = if (i == 0) 0.75 else 1.0
            val center = layout.centers.getValue(c)
            doubleArrayOf(center.x + driftX + random.nextGaussian() * aim * edge, center.y + driftY + random.nextGaussian() * aim * edge)
        }
        var points = ArrayList<DoubleArray>().apply { add(aims[0]) }
        for (i in 1 until aims.size) {
            val steps = maxOf(1, ceil(hypot(aims[i][0] - aims[i - 1][0], aims[i][1] - aims[i - 1][1]) / rate).toInt())
            for (s in 1..steps) points.add(DoubleArray(2) { aims[i - 1][it] + (aims[i][it] - aims[i - 1][it]) * s / steps })
        }
        repeat(rounding) {
            val next = ArrayList<DoubleArray>()
            for (i in points.indices) {
                if (i == 0 || i == points.lastIndex) next.add(points[i])
                else next.add(DoubleArray(2) { a -> (points[i - 1][a] + 2 * points[i][a] + points[i + 1][a]) / 4 })
            }
            points = next
        }
        return points.map { SwipePoint((it[0] + random.nextGaussian() * 0.02).toFloat(), (it[1] + random.nextGaussian() * 0.02).toFloat()) }
    }

    private fun measure(aim: Double, rounding: Int, seed: Long): Triple<Double, Double, Double> {
        val random = Random(seed)
        // Words are drawn from the 3,000 most common, with common ones more often, as in ordinary writing.
        val pool = lexicon.words.filter { it.keys.length >= 2 }.take(3000)
        var first = 0; var three = 0; val total = 1500
        var nanos = 0L
        repeat(total) {
            val target = pool[(pool.size * Math.pow(random.nextDouble(), 2.0)).toInt()]
            val path = swipe(target.word, random, aim, rounding)
            val before = System.nanoTime()
            val found = decoder.decode(path).map { it.word.lowercase() }
            nanos += System.nanoTime() - before
            val rank = found.indexOf(target.word.lowercase())
            if (rank == 0) first++
            if (rank in 0..2) three++
        }
        return Triple(first * 100.0 / total, three * 100.0 / total, nanos / 1e6 / total)
    }

    @Test fun exactPathsFindTheirWords() {
        listOf("hello", "help", "keyboard", "family", "tomorrow", "swimming", "thanks", "because", "don't").forEach {
            assertEquals(it, decoder.decode(swipe(it, Random(1), 0.0, 0)).first().word)
        }
    }

    @Test fun wordsWithTheSamePathAreBothOffered() {
        listOf("to" to "too", "of" to "off", "desert" to "dessert", "swiping" to "sweeping", "typing" to "topping").forEach { (a, b) ->
            val found = decoder.decode(swipe(a, Random(1), 0.0, 0)).take(3).map { it.word }
            assertTrue("$a and $b in $found", a in found && b in found)
        }
    }

    @Test fun simulatedSwipesStayAccurate() {
        val careful = measure(0.18, 3, 11)
        val normal = measure(0.27, 6, 12)
        val sloppy = measure(0.38, 9, 13)
        println("SWIPE careful=$careful normal=$normal sloppy=$sloppy (first %, first three %, ms)")
        assertTrue("careful $careful", careful.first >= CAREFUL_FIRST && careful.second >= CAREFUL_THREE)
        assertTrue("normal $normal", normal.first >= NORMAL_FIRST && normal.second >= NORMAL_THREE)
        assertTrue("sloppy $sloppy", sloppy.second >= SLOPPY_THREE)
    }

    @Test fun speedDoesNotChangeTheResult() {
        listOf("because", "keyboard", "weather").forEach { word ->
            val slow = decoder.decode(swipe(word, Random(5), 0.1, 2, 0.04)).first().word
            val fast = decoder.decode(swipe(word, Random(5), 0.1, 2, 0.5)).first().word
            assertEquals(word, slow); assertEquals(word, fast)
        }
    }

    @Test fun unusablePathsGiveNothing() {
        assertTrue(decoder.decode(emptyList()).isEmpty())
        assertTrue(decoder.decode(listOf(SwipePoint(1f, 1f))).isEmpty())
        assertTrue(decoder.decode(listOf(SwipePoint(1f, 1f), SwipePoint(1.1f, 1f))).isEmpty())
        assertTrue(decoder.decode(listOf(SwipePoint(Float.NaN, 1f), SwipePoint(4f, 1f))).isEmpty())
        assertTrue(decoder.decode(List(SwipeDecoder.MAX_POINTS + 1) { SwipePoint(it % 9f, 1f) }).isEmpty())
    }

    @Test fun resultsAreBoundedOrderedAndRepeatable() {
        val path = swipe("there", Random(3), 0.2, 4)
        val found = decoder.decode(path, 4)
        assertTrue(found.size <= 4)
        assertEquals(found, found.sortedByDescending { it.score })
        assertEquals(found.size, found.map { it.word }.distinct().size)
        assertEquals(found, decoder.decode(path, 4))
    }

    @Test fun bundledListIsBoundedAndClean() {
        assertTrue(lexicon.words.size in 30_000..SwipeLexicon.MAX_WORDS)
        assertEquals(lexicon.words.size, lexicon.words.map { it.word.lowercase() }.distinct().size)
        assertTrue(lexicon.words.zipWithNext().all { (a, b) -> a.frequency >= b.frequency })
    }

    @Test fun newerEverydayWordsAreKnownAndSlursAreNot() {
        val known = lexicon.words.map { it.word.lowercase() }.toSet()
        listOf("app", "emoji", "grandma", "selfie", "goreecloud").forEach { assertTrue(it, it in known) }
        assertTrue(listOf("retard", "retarded", "dyke", "bitch").none { it in known })
    }

    @Test fun malformedListsAreRefused() {
        listOf("word", "word\t0", "word\t256", "wo rd\t5", "\t5", "a${"b".repeat(40)}\t5", "a--b\t5", "-a\t5", "a-\t5", "").forEach { text ->
            assertThrows(IllegalArgumentException::class.java) { SwipeLexicon.read(text.byteInputStream()) }
        }
    }

    companion object {
        // Set just below measured results, so that a worse decoder fails.
        private const val CAREFUL_FIRST = 93.0
        private const val CAREFUL_THREE = 98.0
        private const val NORMAL_FIRST = 92.0
        private const val NORMAL_THREE = 95.0
        private const val SLOPPY_THREE = 88.0
        private val lexicon by lazy {
            val name = "src/main/assets/${SwipeLexicon.ASSET}"
            val file = listOf(File(name), File("app/$name")).first { it.isFile }
            file.inputStream().use(SwipeLexicon::read)
        }
        private val decoder by lazy { SwipeDecoder(lexicon, SwipeLayout.qwerty()) }
    }
}
