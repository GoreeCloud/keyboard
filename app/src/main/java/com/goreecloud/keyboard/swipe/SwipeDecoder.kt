package com.goreecloud.keyboard.swipe

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** One finger position. Units are key widths; times are never needed or kept. */
internal data class SwipePoint(val x: Float, val y: Float)

/** Key centers in key-width units. The screen layer converts pixels before calling the decoder. */
internal class SwipeLayout(val centers: Map<Char, SwipePoint>) {
    init {
        require(centers.size in 2..64) { "Unexpected key count" }
        require(centers.values.all { it.x.isFinite() && it.y.isFinite() }) { "Key centers must be finite" }
    }

    companion object {
        /** Letter rows as the keyboard draws them. [rowHeight] is the row step divided by the key width. */
        fun qwerty(rowHeight: Float = 1.4f): SwipeLayout {
            require(rowHeight.isFinite() && rowHeight in 0.3f..4f)
            val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)
            return SwipeLayout(rows.flatMapIndexed { row, (letters, indent) ->
                letters.mapIndexed { column, letter ->
                    letter to SwipePoint(indent + column + 0.5f, (row + 0.5f) * rowHeight)
                }
            }.toMap())
        }
    }
}

/** [shape] says how well the path fits, [score] also weighs in how common the word is. */
internal data class SwipeCandidate(val word: String, val score: Double, val shape: Double = score, val frequency: Int = 0)

/**
 * GoreeCloud's own offline decoder for one swiped word.
 *
 * It compares the finger's path with the path each known word would make, both by place and by shape,
 * checks that the finger passed the word's letters in order, and weighs in how common the word is.
 * It is a pure calculation: it never reads an editor, stores or logs a path, learns, or uses a network.
 * [layout] follows the keyboard's size and must hold all 26 letters.
 * The caller must not collect a path at all in a private or number field.
 */
internal class SwipeDecoder(lexicon: SwipeLexicon, var layout: SwipeLayout) {
    private class Entry(val word: String, val keys: String, val prior: Double, val frequency: Int)

    private val byEnds = HashMap<Int, MutableList<Entry>>()

    init {
        val top = ln(max(1, lexicon.maxFrequency).toDouble())
        lexicon.words.forEach { item ->
            val keys = item.keys
            if (keys.length >= 2) {
                val prior = (ln(max(1, item.frequency).toDouble()) - top) * PRIOR_CURVE +
                    (item.frequency - lexicon.maxFrequency) * PRIOR_LINEAR
                byEnds.getOrPut(ends(keys.first(), keys.last())) { mutableListOf() }
                    .add(Entry(item.word, keys, prior, item.frequency))
            }
        }
    }

    /** Best words first, at most [limit]. An unusable path gives an empty list, never a guess. */
    fun decode(path: List<SwipePoint>, limit: Int = MAX_RESULTS): List<SwipeCandidate> {
        require(limit in 1..MAX_RESULTS)
        if (path.size !in 2..MAX_POINTS || path.any { !it.x.isFinite() || !it.y.isFinite() }) return emptyList()
        val length = pathLength(path)
        if (length < MIN_LENGTH) return emptyList()
        val finger = resample(path, length)
        val fingerShape = normalize(finger)
        val starts = near(path.first())
        val finishes = near(path.last())
        val best = ArrayList<SwipeCandidate>(limit + 1)
        val template = FloatArray(SAMPLES * 2)
        val keyX = FloatArray(SwipeLexicon.MAX_WORD)
        val keyY = FloatArray(SwipeLexicon.MAX_WORD)
        for (start in starts) for (finish in finishes) for (entry in byEnds[ends(start, finish)].orEmpty()) {
            val count = fillKeys(entry.keys, keyX, keyY)
            val ideal = keyLength(keyX, keyY, count)
            // A tolerance in keys as well as a ratio: short words vary more, long ones cut more corners.
            if (abs(ideal - length) > LENGTH_SLACK + ideal * LENGTH_RATIO) continue
            fillTemplate(keyX, keyY, count, ideal, template)
            val place = placeDistance(finger, template)
            if (place > MAX_PLACE) continue
            val shape = placeDistance(fingerShape, normalize(template))
            val passed = passDistance(finger, keyX, keyY, count)
            // A finger aims at the first and last letters: this separates "hello" from "help".
            val tips = square(path.first().x - keyX[0]) + square(path.first().y - keyY[0]) +
                square(path.last().x - keyX[count - 1]) + square(path.last().y - keyY[count - 1])
            val fits = -(tips / TIP_SCALE_SQUARED + square(place / PLACE_SCALE) + square(shape / SHAPE_SCALE) + square(passed / PASS_SCALE) +
                square((ideal - length) / (LENGTH_SCALE + ideal * LENGTH_SCALE_RATIO)))
            insert(best, SwipeCandidate(entry.word, fits + entry.prior, fits, entry.frequency), limit)
        }
        return best
    }

    private fun insert(best: ArrayList<SwipeCandidate>, candidate: SwipeCandidate, limit: Int) {
        if (best.size == limit && candidate.score <= best.last().score) return
        val at = best.indexOfFirst { candidate.score > it.score }.let { if (it < 0) best.size else it }
        best.add(at, candidate)
        if (best.size > limit) best.removeAt(best.lastIndex)
    }

    private fun near(point: SwipePoint): List<Char> = layout.centers.entries
        .map { it.key to hypot(it.value.x - point.x, it.value.y - point.y) }
        .sortedBy { it.second }.take(MAX_END_KEYS).filterIndexed { index, item -> index == 0 || item.second <= END_REACH }
        .map { it.first }

    private fun fillKeys(keys: String, xs: FloatArray, ys: FloatArray): Int {
        var count = 0
        var previous = '\u0000'
        for (key in keys) {
            if (key == previous) continue
            val center = layout.centers.getValue(key)
            xs[count] = center.x
            ys[count++] = center.y
            previous = key
        }
        return count
    }

    companion object {
        const val MAX_RESULTS = 24
        const val MAX_POINTS = 4096
        internal const val SAMPLES = 40
        private const val MIN_LENGTH = 0.45f
        private const val MAX_END_KEYS = 6
        private const val END_REACH = 1.55f
        private const val LENGTH_SLACK = 1.6f
        private const val LENGTH_RATIO = 0.35f
        private const val LENGTH_SCALE = 0.825f
        private const val LENGTH_SCALE_RATIO = 0.12f
        private const val MAX_PLACE = 1.5f
        private const val PLACE_SCALE = 0.364f
        private const val SHAPE_SCALE = 0.221f
        private const val PASS_SCALE = 0.30f
        private const val TIP_SCALE_SQUARED = 0.49
        private const val PRIOR_CURVE = 0.78
        private const val PRIOR_LINEAR = 0.0442

        private fun ends(first: Char, last: Char) = first.code * 65536 + last.code
        private fun square(value: Float): Double = value.toDouble() * value

        internal fun pathLength(path: List<SwipePoint>): Float {
            var total = 0f
            for (i in 1 until path.size) total += hypot(path[i].x - path[i - 1].x, path[i].y - path[i - 1].y)
            return total
        }

        private fun keyLength(xs: FloatArray, ys: FloatArray, count: Int): Float {
            var total = 0f
            for (i in 1 until count) total += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            return total
        }

        /** [SAMPLES] points at equal steps along the path, so that speed does not matter. */
        private fun resample(path: List<SwipePoint>, length: Float): FloatArray {
            val xs = FloatArray(path.size) { path[it].x }
            val ys = FloatArray(path.size) { path[it].y }
            return FloatArray(SAMPLES * 2).also { fillTemplate(xs, ys, path.size, length, it) }
        }

        private fun fillTemplate(xs: FloatArray, ys: FloatArray, count: Int, length: Float, out: FloatArray) {
            var segment = 1
            var walked = 0f
            var size = if (count > 1) hypot(xs[1] - xs[0], ys[1] - ys[0]) else 0f
            for (i in 0 until SAMPLES) {
                val target = length * i / (SAMPLES - 1)
                while (segment < count - 1 && walked + size < target) {
                    walked += size
                    segment++
                    size = hypot(xs[segment] - xs[segment - 1], ys[segment] - ys[segment - 1])
                }
                val part = if (count < 2 || size <= 0f) 0f else ((target - walked) / size).coerceIn(0f, 1f)
                val from = max(0, min(segment - 1, count - 1))
                val to = min(segment, count - 1)
                out[i * 2] = xs[from] + (xs[to] - xs[from]) * part
                out[i * 2 + 1] = ys[from] + (ys[to] - ys[from]) * part
            }
        }

        /** Same center and size, so that a drifted or slightly small swipe still matches by shape. */
        private fun normalize(points: FloatArray): FloatArray {
            var cx = 0f; var cy = 0f
            var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
            var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            for (i in 0 until SAMPLES) {
                val x = points[i * 2]; val y = points[i * 2 + 1]
                cx += x; cy += y
                minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
            }
            cx /= SAMPLES; cy /= SAMPLES
            val size = max(1f, max(maxX - minX, maxY - minY))
            return FloatArray(SAMPLES * 2) { (points[it] - if (it % 2 == 0) cx else cy) / size * SHAPE_SIZE }
        }
        private const val SHAPE_SIZE = 3f

        /** Mean distance; the first and last points count more because a finger aims at them. */
        private fun placeDistance(a: FloatArray, b: FloatArray): Float {
            var total = 0f
            for (i in 0 until SAMPLES) total += WEIGHTS[i] * hypot(a[i * 2] - b[i * 2], a[i * 2 + 1] - b[i * 2 + 1])
            return total
        }
        private val WEIGHTS = FloatArray(SAMPLES) {
            val edge = min(it, SAMPLES - 1 - it).toDouble() / SAMPLES
            (1.0 + 2.08 * exp(-edge * 14)).toFloat()
        }.also { weights -> val sum = weights.sum(); for (i in weights.indices) weights[i] /= sum }

        /** How far the finger stayed from each letter, visiting them strictly in order. */
        private fun passDistance(finger: FloatArray, xs: FloatArray, ys: FloatArray, count: Int): Float {
            // Dynamic programming: best[j] is the lowest total for the letters so far, ending at or before sample j.
            var best = FloatArray(SAMPLES)
            for (k in 0 until count) {
                val next = FloatArray(SAMPLES)
                var lowest = Float.MAX_VALUE
                for (j in 0 until SAMPLES) {
                    val here = (if (k == 0) 0f else best[j]) + hypot(finger[j * 2] - xs[k], finger[j * 2 + 1] - ys[k])
                    lowest = min(lowest, here)
                    next[j] = lowest
                }
                best = next
            }
            return best[SAMPLES - 1] / count
        }
    }
}
