package com.goreecloud.keyboard.surface

import com.goreecloud.keyboard.swipe.SwipePoint
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal interface TouchActions {
    fun tap(key: KeyBox)
    /** A letter, and where the finger came down. */
    fun letter(key: KeyBox, x: Float, y: Float) = tap(key)
    fun capsLock()
    fun alternate(text: String)
    fun swipe(path: List<SwipePoint>)
    fun moveCursor(steps: Int)
    fun deleteWords(count: Int)
    fun endDeleteWords()
}

/** The held-key choices. Positions are pixels in the key area. */
internal data class HeldChoices(val key: KeyBox, val choices: List<String>, val index: Int, val left: Float, val cell: Float)

/**
 * Turns finger movement into key actions. Pure logic; the screen supplies positions and time.
 *
 * One finger is followed at a time. When a second finger lands, the first key is finished at once, so that fast
 * typing with two thumbs loses nothing. A path is collected only while [swipeAllowed] is true and is dropped on release.
 */
internal class TouchTracker(private val actions: TouchActions) {
    private enum class Mode { KEY, SWIPE, HELD, CURSOR, WORDS, REPEAT }

    var grid: KeyGrid? = null
    var swipeAllowed = false
    var gesturesAllowed = false
    /** The size of one step, in pixels, for the space bar and for delete. */
    var cursorStep = 24f
    var wordStep = 80f
    var slop = 32f
    var choiceWidth = 110f

    var pressed: KeyBox? = null
        private set
    var held: HeldChoices? = null
        private set
    val swiping get() = mode == Mode.SWIPE
    private val points = ArrayList<SwipePoint>()
    /** The visible part of the path, in pixels. */
    val trail: List<SwipePoint> get() = points

    private var mode = Mode.KEY
    private var start: KeyBox? = null
    private var startX = 0f
    private var startY = 0f
    private var cursorMoved = 0
    private var wordsGone = 0
    private var lastShiftTap: Long? = null
    var doubleTapShiftAllowed = true
        set(value) { field = value; if (!value) lastShiftTap = null }

    /** How long a key is held before its other characters appear. */
    var holdMs = HOLD_MS
    /** How long to wait before [longPress], or null when holding this key does nothing. */
    val holdDelay: Long? get() = when {
        start == null -> null
        mode == Mode.REPEAT -> REPEAT_MS
        mode != Mode.KEY -> null
        start?.kind == KeyKind.DELETE || start?.kind == KeyKind.SHIFT -> holdMs + 60
        start?.alternates?.isNotEmpty() == true -> holdMs
        else -> null
    }

    fun down(x: Float, y: Float) {
        if (start != null) up()
        val key = grid?.at(x, y) ?: run { lastShiftTap = null; return }
        if (key.kind != KeyKind.SHIFT) lastShiftTap = null
        start = key
        pressed = key
        mode = Mode.KEY
        startX = x
        startY = y
        points.clear()
        points += SwipePoint(x, y)
    }

    fun move(x: Float, y: Float) {
        val key = start ?: return
        when (mode) {
            Mode.HELD -> held = held?.let { it.copy(index = floor((x - it.left) / it.cell).toInt().coerceIn(it.choices.indices)) }
            Mode.SWIPE -> addPoint(x, y)
            Mode.CURSOR -> cursor(x)
            Mode.WORDS -> words(x)
            Mode.REPEAT -> Unit
            Mode.KEY -> when {
                key.kind == KeyKind.LETTER && swipeAllowed -> {
                    points += SwipePoint(x, y)
                    if (hypot(x - startX, y - startY) > (grid?.unit ?: return) * SWIPE_START) {
                        mode = Mode.SWIPE
                        pressed = grid?.at(x, y)?.takeIf { it.kind == KeyKind.LETTER }
                    }
                }
                key.kind == KeyKind.SPACE && gesturesAllowed && abs(x - startX) > slop -> {
                    mode = Mode.CURSOR
                    startX = x
                    cursorMoved = 0
                }
                key.kind == KeyKind.DELETE && gesturesAllowed && startX - x > slop -> {
                    mode = Mode.WORDS
                    wordsGone = 0
                    words(x)
                }
            }
        }
    }

    private fun addPoint(x: Float, y: Float) {
        val last = points.last()
        if (hypot(x - last.x, y - last.y) < 1f) return
        if (points.size < MAX_POINTS) points += SwipePoint(x, y)
        pressed = grid?.at(x, y)?.takeIf { it.kind == KeyKind.LETTER }
    }

    private fun cursor(x: Float) {
        val wanted = ((x - startX) / cursorStep).roundToInt()
        if (wanted == cursorMoved) return
        actions.moveCursor(wanted - cursorMoved)
        cursorMoved = wanted
    }

    private fun words(x: Float) {
        val wanted = max(0, ceil((startX - x - slop * .6f) / wordStep).toInt())
        if (wanted == wordsGone) return
        wordsGone = wanted
        actions.deleteWords(wanted)
    }

    fun longPress() {
        val key = start ?: return
        when {
            mode == Mode.REPEAT -> actions.tap(key)
            mode != Mode.KEY -> Unit
            key.kind == KeyKind.DELETE -> { mode = Mode.REPEAT; actions.tap(key) }
            key.kind == KeyKind.SHIFT -> { lastShiftTap = null; finish(); actions.capsLock() }
            key.alternates.isNotEmpty() -> {
                mode = Mode.HELD
                val width = grid?.width ?: return
                val cell = min(choiceWidth, width / key.alternates.size)
                val left = (key.centerX - cell / 2).coerceIn(0f, max(0f, width - cell * key.alternates.size))
                held = HeldChoices(key, key.alternates, 0, left, cell)
                move(points.last().x, points.last().y)
            }
        }
    }

    fun up(now: Long? = null) {
        val key = start ?: return
        val finished = mode
        val choice = held
        val x = startX; val y = startY
        val path = if (finished == Mode.SWIPE) points.toList() else emptyList()
        finish()
        when (finished) {
            Mode.KEY -> {
                val previous = lastShiftTap
                if (key.kind == KeyKind.SHIFT && doubleTapShiftAllowed && now != null) {
                    if (previous != null && now >= previous && now - previous <= DOUBLE_SHIFT_MS) {
                        lastShiftTap = null
                        actions.capsLock()
                    } else {
                        lastShiftTap = now
                        actions.tap(key)
                    }
                } else {
                    lastShiftTap = null
                    if (key.kind == KeyKind.LETTER) actions.letter(key, x, y) else actions.tap(key)
                }
            }
            Mode.HELD -> choice?.let { actions.alternate(it.choices[it.index]) }
            Mode.SWIPE -> actions.swipe(path)
            Mode.WORDS -> actions.endDeleteWords()
            Mode.CURSOR, Mode.REPEAT -> Unit
        }
    }

    fun cancel() {
        lastShiftTap = null
        val words = mode == Mode.WORDS && start != null
        finish()
        if (words) actions.endDeleteWords()
    }

    private fun finish() {
        start = null
        pressed = null
        held = null
        points.clear()
        mode = Mode.KEY
    }

    companion object {
        const val HOLD_MS = 360L
        const val DOUBLE_SHIFT_MS = 300L
        const val REPEAT_MS = 70L
        private const val SWIPE_START = .62f
        private const val MAX_POINTS = 2000
    }
}
