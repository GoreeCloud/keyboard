package com.goreecloud.keyboard.surface

import com.goreecloud.keyboard.settings.Accent
import com.goreecloud.keyboard.settings.Hand
import com.goreecloud.keyboard.settings.KeyboardChoices
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.settings.HoldTime
import com.goreecloud.keyboard.settings.KeyShape
import com.goreecloud.keyboard.settings.Style
import com.goreecloud.keyboard.settings.Tool
import com.goreecloud.keyboard.swipe.SwipePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfaceTest {
    private val grid = KeyGrid.letters(1000f, 120f, 12f, 18f, numberRow = false)
    private val log = ArrayList<String>()
    private val tracker = TouchTracker(object : TouchActions {
        override fun tap(key: KeyBox) { log += "tap ${key.id}" }
        override fun capsLock() { log += "caps" }
        override fun alternate(text: String) { log += "held $text" }
        override fun swipe(path: List<SwipePoint>) { log += "swipe ${path.size}" }
        override fun moveCursor(steps: Int) { log += "cursor $steps" }
        override fun deleteWords(count: Int) { log += "words $count" }
        override fun endDeleteWords() { log += "words end" }
    }).apply { grid = this@SurfaceTest.grid; swipeAllowed = true; gesturesAllowed = true; slop = 30f; wordStep = 80f; cursorStep = 25f; choiceWidth = 90f }
    private fun key(id: String) = grid.keys.first { it.id == id }
    private fun down(id: String) = key(id).let { tracker.down(it.centerX, it.centerY) }
    private fun move(id: String) = key(id).let { tracker.move(it.centerX, it.centerY) }

    @Test fun keysFillTheWidthWithoutOverlap() {
        for (candidate in listOf(grid, KeyGrid.letters(720f, 90f, 10f, 14f, true), KeyGrid.symbols(1000f, 120f, 12f, 18f),
            KeyGrid.pad(1000f, 120f, 12f, 18f, listOf("+", "*", "#")))) {
            assertEquals(candidate.keys.size, candidate.keys.map { it.id }.distinct().size)
            candidate.keys.forEach { a ->
                assertTrue(a.x >= 0 && a.x + a.width <= candidate.width + .5f && a.y + a.height <= candidate.height + .5f)
                assertEquals(a, candidate.at(a.centerX, a.centerY))
                candidate.keys.filter { it != a }.forEach { b ->
                    assertFalse("${a.id} ${b.id}", a.x < b.x + b.width - .5f && b.x < a.x + a.width - .5f && a.y < b.y + b.height - .5f && b.y < a.y + a.height - .5f)
                }
            }
        }
        assertNotNull(grid.swipeLayout)
        assertNull(KeyGrid.symbols(1000f, 120f, 12f, 18f).swipeLayout)
        assertEquals(43, KeyGrid.letters(1000f, 120f, 12f, 18f, true).keys.size)
    }

    @Test fun tapsAndFastTwoThumbTyping() {
        down("h"); tracker.up()
        down("a"); down("b"); tracker.up()
        assertEquals(listOf("tap h", "tap a", "tap b"), log)
    }

    @Test fun crossingLettersIsASwipeOnlyWhereAllowed() {
        down("h"); move("e"); move("l"); assertTrue(tracker.swiping); tracker.up()
        assertTrue(log.single().startsWith("swipe"))
        log.clear(); tracker.swipeAllowed = false
        down("h"); move("e"); assertFalse(tracker.swiping); assertEquals(1, tracker.trail.size); tracker.up()
        assertEquals(listOf("tap h"), log)
    }

    @Test fun aSmallSlipIsStillATap() {
        val h = key("h")
        tracker.down(h.centerX, h.centerY); tracker.move(h.centerX + 30, h.centerY + 10); tracker.up()
        assertEquals(listOf("tap h"), log)
    }

    @Test fun holdingOffersChoicesAndSlidingPicksOne() {
        down("e"); assertEquals(TouchTracker.HOLD_MS, tracker.holdDelay); tracker.longPress()
        assertNull(tracker.holdDelay)
        assertEquals(listOf("é", "è", "ê", "ë", "ē", "3"), tracker.held?.choices)
        val left = tracker.held!!.left
        tracker.move(left + 90 * 1.5f, 0f); tracker.up()
        assertEquals(listOf("held è"), log)
        assertNull(tracker.held)
        down("p"); tracker.longPress()
        assertTrue(tracker.held!!.let { it.left + it.cell * it.choices.size <= grid.width + 1 })
        tracker.up()
        assertEquals("held 0", log.last())
    }

    @Test fun holdingDeleteRepeatsAndSlidingDeletesWords() {
        down(KeyGrid.DELETE); tracker.longPress(); assertEquals(TouchTracker.REPEAT_MS, tracker.holdDelay); tracker.longPress(); tracker.up()
        assertEquals(listOf("tap delete", "tap delete"), log)
        log.clear()
        val d = key(KeyGrid.DELETE)
        tracker.down(d.centerX, d.centerY); tracker.move(d.centerX - 60, d.centerY); tracker.move(d.centerX - 150, d.centerY)
        tracker.move(d.centerX, d.centerY); tracker.up()
        assertEquals(listOf("words 1", "words 2", "words 0", "words end"), log)
    }

    @Test fun slidingOnSpaceMovesTheCursor() {
        val s = key(KeyGrid.SPACE)
        tracker.down(s.centerX, s.centerY); tracker.move(s.centerX + 40, s.centerY); tracker.move(s.centerX + 90, s.centerY); tracker.up()
        assertEquals(listOf("cursor 2"), log)
        log.clear(); tracker.gesturesAllowed = false
        tracker.down(s.centerX, s.centerY); tracker.move(s.centerX + 90, s.centerY); tracker.up()
        assertEquals(listOf("tap space"), log)
    }

    @Test fun holdingShiftLocksCapitalsAndCancelWritesNothing() {
        down(KeyGrid.SHIFT); tracker.longPress(); tracker.up()
        assertEquals(listOf("caps"), log)
        log.clear()
        down("h"); move("e"); tracker.cancel(); tracker.up()
        assertTrue(log.isEmpty())
        assertTrue(tracker.trail.isEmpty())
    }

    @Test fun twoQuickShiftTapsLockAndAThirdTapIsOrdinary() {
        down(KeyGrid.SHIFT); tracker.up(1000L)
        down(KeyGrid.SHIFT); tracker.up(1250L)
        down(KeyGrid.SHIFT); tracker.up(1300L)
        assertEquals(listOf("tap shift", "caps", "tap shift"), log)
    }

    @Test fun slowInterveningCancelledAndDisabledShiftTapsDoNotLock() {
        down(KeyGrid.SHIFT); tracker.up(1000L)
        down(KeyGrid.SHIFT); tracker.up(1301L)
        down("a"); tracker.up(1350L)
        down(KeyGrid.SHIFT); tracker.up(1400L)
        tracker.cancel()
        down(KeyGrid.SHIFT); tracker.up(1450L)
        tracker.doubleTapShiftAllowed = false
        down(KeyGrid.SHIFT); tracker.up(1500L)
        tracker.doubleTapShiftAllowed = true
        down(KeyGrid.SHIFT); tracker.up(1550L)
        assertEquals(listOf("tap shift", "tap shift", "tap a", "tap shift", "tap shift", "tap shift", "tap shift"), log)
    }

    @Test fun holdShiftDoesNotArmADoubleTap() {
        down(KeyGrid.SHIFT); tracker.up(1000L)
        down(KeyGrid.SHIFT); tracker.longPress(); tracker.up(1500L)
        down(KeyGrid.SHIFT); tracker.up(1550L)
        assertEquals(listOf("tap shift", "caps", "tap shift"), log)
    }

    @Test fun theCommaHasItsOwnKeyOrWaitsUnderTheFullStop() {
        val emoji = KeyGrid.letters(1000f, 120f, 12f, 18f, false)
        assertNotNull(emoji.keys.find { it.id == KeyGrid.EMOJI }); assertNull(emoji.keys.find { it.id == "," })
        assertEquals("a held full stop begins with the comma", ",", emoji.keys.first { it.id == "." }.alternates.first())
        val comma = KeyGrid.letters(1000f, 120f, 12f, 18f, false, comma = true)
        assertNull(comma.keys.find { it.id == KeyGrid.EMOJI }); assertNotNull(comma.keys.find { it.id == "," })
        assertNotNull("always among the symbols", KeyGrid.symbols(1000f, 120f, 12f, 18f).keys.find { it.id == "," })
    }

    @Test fun toolsKeepTheirOrderAndNewOnesAreNotLost() {
        val moved = com.goreecloud.keyboard.arrange(Tool.entries, Tool.SETTINGS, Tool.COPIED)
        assertEquals(listOf(Tool.SETTINGS, Tool.COPIED, Tool.EDIT), moved.take(3))
        assertEquals(Tool.entries.toSet(), moved.toSet())
        assertEquals(moved, com.goreecloud.keyboard.arrange(moved, Tool.EDIT, Tool.EDIT))
        val old = KeyboardSettings.read(mapOf("tools" to "EMOJI,EDIT,EMOJI,NOPE", "hiddenTools" to "SETTINGS,SPEAK"))
        assertEquals(listOf(Tool.EMOJI, Tool.EDIT, Tool.COPIED), old.tools.take(3))
        assertEquals(Tool.entries.size, old.tools.size)
        assertEquals(KeyboardChoices.FIRST_PINS, old.pinnedTools)
        val none = KeyboardSettings.read(mapOf("pinnedTools" to ""))
        assertTrue("an empty row is a choice too", none.pinnedTools.isEmpty() && none.rowTools.isEmpty())
        val full = KeyboardChoices().pin(Tool.THEMES)
        assertEquals(6, full.rowTools.size); assertEquals("a full row stays", full, full.pin(Tool.SIZE))
        assertEquals(listOf(Tool.EDIT, Tool.EMOJI, Tool.UNDO, Tool.REDO), KeyboardChoices().pin(Tool.COPIED).rowTools)
        assertTrue("pinning shows a hidden tool", KeyboardChoices(hiddenTools = setOf(Tool.SPEAK)).pin(Tool.SPEAK).let { Tool.SPEAK in it.rowTools })
        assertEquals("settings can never be hidden", setOf(Tool.SPEAK), old.hiddenTools)
    }

    @Test fun choicesSurviveSavingAndDamageFallsBack() {
        val chosen = KeyboardChoices(swipe = false, numberRow = true, accent = Accent.IRIS, style = Style.BLACK, shape = KeyShape.OUTLINE, nightWithPhone = true, hold = HoldTime.LONG, sound = true, doubleSpace = false, commaKey = true,
            floating = true, floatX = 10, floatY = 990, privately = true, internet = true, ai = false, translate = false, lookUp = true,
            tools = Tool.entries.reversed(), hiddenTools = setOf(Tool.SPEAK, Tool.REDO), pinnedTools = setOf(Tool.ASK_AI), hand = Hand.LEFT, height = 115, setupDone = true, topics = setOf(com.goreecloud.keyboard.typing.DomainDictionary.HOMELAB))
        assertEquals(chosen, KeyboardSettings.read(KeyboardSettings.write(chosen)))
        assertEquals(KeyboardChoices(), KeyboardSettings.read(mapOf("height" to 900, "accent" to "PINK", "swipe" to "yes", "look" to 3)))
        assertEquals(KeyboardChoices(), KeyboardSettings.read(emptyMap<String, Any>()))
        assertTrue("an unchosen value of an older test build does not count", KeyboardSettings.read(mapOf("predict" to false)).predict)
        assertFalse(KeyboardSettings.read(mapOf("nextWords" to false)).predict)
    }
}
