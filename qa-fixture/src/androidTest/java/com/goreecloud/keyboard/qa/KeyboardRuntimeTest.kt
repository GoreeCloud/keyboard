package com.goreecloud.keyboard.qa

import android.app.UiAutomation
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.inputmethod.BaseInputConnection
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real touch input against an external IME and an instrumented, synthetic-only editor. */
@RunWith(AndroidJUnit4::class)
class KeyboardRuntimeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation: UiAutomation get() = instrumentation.uiAutomation
    private val product = "com.goreecloud.keyboard"
    private val ime = "$product/.KeyboardService"
    private var activeFixture: QaEditorActivity? = null
    private var lastTouch = "none"
    private val PRIVATE_BOX = "Private box. Nothing is suggested or kept."

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().use { it.readText().trim() }

    private fun match(node: AccessibilityNodeInfo?, pkg: String, label: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.packageName?.toString() == pkg && node.isVisibleToUser &&
            (node.text?.toString() == label || node.contentDescription?.toString() == label)) return node
        for (i in 0 until node.childCount) {
            val found = match(node.getChild(i), pkg, label)
            if (found != null) return found
        }
        return null
    }
    // UiAutomation maintains a process-local accessibility cache. An IME can
    // complete a recomposition before the cached virtual nodes are invalidated.
    // Fetch fresh snapshots for every poll and touch target; never retry input.
    private fun freshWindows(): List<AccessibilityWindowInfo> {
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        return automation.windows
    }

    private fun find(pkg: String, label: String): AccessibilityNodeInfo? {
        for (window in freshWindows()) {
            if (pkg == product && window.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
            match(window.root, pkg, label)?.let { return it }
        }
        // Never resolve a keyboard target from a launcher or another application.
        if (pkg == product) return null
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        return match(automation.rootInActiveWindow, pkg, label)
    }

    // Only system-owned window text is included, and only on a disposable synthetic emulator.
    private fun systemLabels(node: AccessibilityNodeInfo?, labels: MutableList<String>, depth: Int = 0) {
        if (node == null || depth > 24 || labels.size >= 24) return
        if (node.packageName?.toString() in setOf("android", "com.android.systemui") + chooserPackages + pickerPackages) {
            node.text?.toString()?.take(160)?.takeIf { it.isNotBlank() }?.let { labels.add(it) }
        }
        for (i in 0 until node.childCount) {
            if (labels.size >= 24) break
            systemLabels(node.getChild(i), labels, depth + 1)
        }
    }
    // Only static, allowlisted key labels from the product IME are recorded.
    // Never enumerate editor text, suggestions, or arbitrary descriptions.
    private val staticLabels = ("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789" +
        "@#$%&*-+()!\"':;/?.,⇧⌫").map { it.toString() }.toSet() +
        setOf("Settings", "Switch", "Hide", "Shift", "Shift on", "Letters", "Numbers and symbols",
            "ABC", "?123", "English", "Space", "Delete", "Next", "Done", "Enter", "Caps lock on", "Caps lock control", "Caps", "CAPS",
            "Emoji", "Saved items", "One-handed", "Number row", "Switch keyboard", "Private box. Nothing is suggested or kept.", "Synthetic Rhythm QA only",
            "Start Rhythm QA", "Rhythm QA not started", "Rhythm QA move cursor",
            "Rhythm QA cursor observed", "Rhythm QA denied", "Rhythm QA awaiting acknowledgement",
            "Rhythm QA preview ready", "Rhythm QA replacement acknowledged",
            "Rhythm QA replacement denied", "Rhythm QA replacement uncertain",
            "Rhythm QA input not accepted", "Rhythm QA input not attempted",
            "QA finish word", "QA burst", "Rhythm QA word ended", "Rhythm QA queued",
            "QA space", "Rhythm QA space inserted", "QA Add word", "QA Confirm word",
            "QA Cancel word", "QA personal word saved", "QA word denied", "QA word save not verified")

    private fun imeKeyDiagnostics(root: AccessibilityNodeInfo?): List<String> {
        val result = mutableListOf<String>()
        var remaining = 160
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 12 || remaining-- <= 0 || result.size >= 64) return
            if (node.packageName?.toString() == product) {
                val labels = listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
                    .filter { it in staticLabels }.distinct()
                if (labels.isNotEmpty()) {
                    val bounds = Rect().also { node.getBoundsInScreen(it) }
                    result.add("$labels visible=${node.isVisibleToUser} enabled=${node.isEnabled} clickable=${node.isClickable} longClickable=${node.isLongClickable} bounds=$bounds")
                }
            }
            for (i in 0 until node.childCount) {
                if (remaining <= 0 || result.size >= 64) break
                walk(node.getChild(i), depth + 1)
            }
        }
        walk(root, 0)
        return result
    }

    private fun diagnostics(): String = runCatching {
        freshWindows().joinToString("; ") { window ->
            val root = window.root
            val labels = mutableListOf<String>()
            systemLabels(root, labels)
            val keys = if (window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) imeKeyDiagnostics(root) else emptyList()
            "type=${window.type} package=${root?.packageName} class=${root?.className} active=${window.isActive} systemLabels=$labels staticImeKeys=$keys"
        } + "; focus=" + shell("dumpsys window").lineSequence()
            .filter { it.contains("mCurrentFocus=") || it.contains("mFocusedApp=") }.take(6).joinToString("; ")
    }.getOrDefault("window diagnostics unavailable")

    private fun await(label: String, check: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (check()) return
            SystemClock.sleep(150)
        }
        fail("Synthetic QA timeout: $label; last touch: $lastTouch; windows: ${diagnostics()}")
    }
    private fun tap(bounds: Rect, label: String, holdMillis: Long = 35, longClickable: Boolean? = null, pauseMillis: Long = 180) {
        assertFalse("Empty target bounds: $label", bounds.isEmpty)
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN,
            bounds.exactCenterX(), bounds.exactCenterY(), 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        lastTouch = "$label bounds=$bounds requestedHoldMs=$holdMillis"
        try {
            assertTrue("Touch down rejected: $label", automation.injectInputEvent(down, true))
            SystemClock.sleep(holdMillis)
            val released = SystemClock.uptimeMillis()
            lastTouch = "$label bounds=$bounds requestedHoldMs=$holdMillis actualHoldMs=${released - now}" +
                (longClickable?.let { " longClickable=$it" } ?: "")
            val up = MotionEvent.obtain(now, released, MotionEvent.ACTION_UP,
                bounds.exactCenterX(), bounds.exactCenterY(), 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            try {
                assertTrue("Touch up rejected: $label", automation.injectInputEvent(up, true))
            } finally { up.recycle() }
        } finally { down.recycle() }
        SystemClock.sleep(pauseMillis)
    }
    private fun key(label: String, holdMillis: Long = 35, twice: Boolean = false) {
        val editor = requireNotNull(activeFixture)
        await("fixture focused before key: $label") { onMain { editor.hasWindowFocus() } }
        // Resolve the target and its actual IME window from the same snapshot.
        // Require stable bounds before touching, not a second independent lookup.
        var previous: Rect? = null
        var target: Rect? = null
        var targetLongClickable: Boolean? = null
        await("stable IME key with visible bounds: $label") {
            val candidate = freshWindows().asSequence()
                .filter { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
                .mapNotNull { window ->
                    val node = match(window.root, product, label) ?: return@mapNotNull null
                    if (!node.isEnabled) return@mapNotNull null
                    val bounds = Rect().also { node.getBoundsInScreen(it) }
                    val area = Rect().also { window.getBoundsInScreen(it) }
                    bounds.takeIf { !it.isEmpty && area.contains(it.centerX(), it.centerY()) }
                        ?.let { it to node.isLongClickable }
                }.firstOrNull()
            val stable = candidate != null && candidate.first == previous
            previous = candidate?.first
            if (stable) {
                target = candidate?.first
                targetLongClickable = candidate?.second
            }
            stable
        }
        assertTrue("Fixture lost focus before touch $label; ${diagnostics()}", onMain { editor.hasWindowFocus() })
        if (twice) {
            // Synchronous per-event injection can block for hundreds of milliseconds on hosted
            // emulators. Enqueue ordered real touchscreen events with measured monotonic times.
            val bounds = requireNotNull(target)
            var firstRelease = 0L
            repeat(2) { index ->
                val downAt = SystemClock.uptimeMillis()
                fun send(action: Int, at: Long) {
                    val event = MotionEvent.obtain(downAt, at, action, bounds.exactCenterX(), bounds.exactCenterY(), 0)
                        .apply { source = InputDevice.SOURCE_TOUCHSCREEN }
                    try { assertTrue("Double Shift touch rejected", automation.injectInputEvent(event, false)) }
                    finally { event.recycle() }
                }
                send(MotionEvent.ACTION_DOWN, downAt)
                SystemClock.sleep(holdMillis)
                val release = SystemClock.uptimeMillis()
                send(MotionEvent.ACTION_UP, release)
                if (index == 0) { firstRelease = release; SystemClock.sleep(45) }
                else {
                    lastTouch = "Double Shift actual release interval=${release - firstRelease}ms"
                    assertTrue(lastTouch, release - firstRelease in 1..300)
                }
            }
            SystemClock.sleep(180)
        } else tap(requireNotNull(target), label, holdMillis,
            targetLongClickable.takeIf { label == "Shift" && holdMillis >= ViewConfiguration.getLongPressTimeout().toLong() })
        // Do not re-open the editor or retry a touch: that would hide a navigation regression.
        await("fixture focused after key: $label") { onMain { editor.hasWindowFocus() } }
    }
    private fun openPage(name: String) {
        // Reuse the activity on top, as the launcher does; only the page changes.
        shell("am start -W -f 0x24000000 -n $product/.MainActivity --es page $name")
        await("settings page in front: $name") { appFocused() && appWindow() != null }
    }
    private fun hideKeyboard() {
        shell("input keyevent KEYCODE_BACK")
        await("IME dismissed") { find(product, "Space") == null && find(product, PRIVATE_BOX) == null }
    }

    /** One finger over the middle of each letter, at an ordinary speed. */
    private fun swipe(word: String) {
        val points = word.map { letter ->
            var bounds: Rect? = null
            await("letter in place: $letter") {
                bounds = find(product, letter.toString())?.let { node -> Rect().also { node.getBoundsInScreen(it) } }?.takeIf { !it.isEmpty }
                bounds != null
            }
            requireNotNull(bounds)
        }
        val began = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, y: Float) {
            val event = MotionEvent.obtain(began, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            try { assertTrue("Swipe rejected: $word", automation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        lastTouch = "swipe of ${word.length} letters"
        send(MotionEvent.ACTION_DOWN, points[0].exactCenterX(), points[0].exactCenterY())
        points.zipWithNext().forEach { (from, to) ->
            for (step in 1..8) {
                SystemClock.sleep(12)
                send(MotionEvent.ACTION_MOVE, from.exactCenterX() + (to.exactCenterX() - from.exactCenterX()) * step / 8,
                    from.exactCenterY() + (to.exactCenterY() - from.exactCenterY()) * step / 8)
            }
        }
        send(MotionEvent.ACTION_UP, points.last().exactCenterX(), points.last().exactCenterY())
        SystemClock.sleep(250)
    }

    private fun swipeScenario(editor: QaEditorActivity) {
        val name = "QA plain editor"
        onMain { editor.fields.getValue(name).setText("") }
        textEquals(editor, name, "")
        SystemClock.sleep(300)
        swipe("hello")
        textEquals(editor, name, "hello")
        swipe("keyboard")
        textEquals(editor, name, "hello keyboard")
        // One delete takes back the whole swiped word.
        key("Delete")
        textEquals(editor, name, "hello")
        key("Space")
        key("t"); key("e"); key("h"); key("Space")
        textEquals(editor, name, "hello the ")
        // Delete brings back exactly what was typed.
        key("Delete")
        textEquals(editor, name, "hello teh ")
        onMain { editor.fields.getValue(name).setText("") }
        key("Emoji")
        visible("Search emoji")
        key("Letters")
        visible("q")
        // Setting text in the external editor can restart the IME, clearing its
        // transient strip. Predictions and grammar are driven by the real key
        // press, not by a synthetic replacement of the editor's contents.
        fun typePhrase(phrase: String, written: String = phrase) {
            onMain { editor.fields.getValue(name).setText("") }
            textEquals(editor, name, "")
            visible("q")
            phrase.forEach { letter ->
                when {
                    letter == ' ' -> key("Space")
                    letter.isUpperCase() -> { key("Shift"); key(letter.toString()) }
                    else -> key(letter.toString())
                }
            }
            textEquals(editor, name, written)
        }
        // These need the bundled lists, as they are packed into the app.
        typePhrase("we need todetect ", "we need to detect ")
        typePhrase("it is uptodate ", "it is up-to-date ")
        typePhrase("see you ")
        visible("Next word: soon")
        // The approved switch leads to the tools and back. Neither hides the other for good.
        assertNull("The words take the place of the tools", find(product, "Saved items"))
        key("Show the tools")
        visible("Saved items")
        assertNull("The tools take the place of the words", find(product, "Next word: soon"))
        key("Letters")
        visible("Next word: soon")
        key("Next word: soon")
        textEquals(editor, name, "see you soon ")
        // Our own space makes room for punctuation.
        key(".")
        textEquals(editor, name, "see you soon.")
        // A slip before punctuation is fixed, and Delete brings it back.
        // Another slip than above: one that was taken back is not fixed again.
        typePhrase("hte")
        key("Numbers and symbols")
        key(",")
        textEquals(editor, name, "the,")
        key("Delete")
        textEquals(editor, name, "hte,")
        key("Letters")
        typePhrase("I is ")
        visible("Grammar suggestion: I am")
        key("Grammar suggestion: I am")
        textEquals(editor, name, "I am ")
        typePhrase("see you ")
        onMain { editor.fields.getValue(name).setText("") }
        println("QA checkpoint: swiped words, undo, fix, emoji panel, next word, punctuation and grammar")
        editingScenario(editor, name, ::typePhrase)
    }

    /** Every control of the approved editing panel, in a text box of Android itself. */
    private fun editingScenario(editor: QaEditorActivity, name: String, typePhrase: (String) -> Unit) {
        fun selected(from: Int, to: Int) = await("selection $from to $to") { onMain {
            editor.fields.getValue(name).let { minOf(it.selectionStart, it.selectionEnd) == from && maxOf(it.selectionStart, it.selectionEnd) == to }
        } }
        typePhrase("see you ")
        key("Show the tools")
        key("Edit")
        visible("Select with the arrows")
        assertNull("The panel takes the place of the letters", find(product, "q"))
        selected(8, 8)
        key("Right"); selected(8, 8)
        key("Left"); selected(7, 7)
        key("One word left"); selected(4, 4)
        key("Start of the line"); selected(0, 0)
        // At the edge the cursor stays, and the text box keeps the focus.
        key("Left"); key("Up"); selected(0, 0)
        assertTrue("Arrows must not leave the text box", onMain { editor.fields.getValue(name).hasFocus() })
        key("One word right"); selected(3, 3)
        key("End of the line"); selected(8, 8)
        key("Left")
        // Without a selection there is nothing to cut.
        await("Cut and Copy are off without a selection") { find(product, "Cut")?.isEnabled == false && find(product, "Copy")?.isEnabled == false }
        key("Select with the arrows")
        key("One word left"); selected(4, 7)
        key("Cut")
        textEquals(editor, name, "see  ")
        key("Paste")
        textEquals(editor, name, "see you ")
        key("Undo")
        textEquals(editor, name, "see  ")
        key("Paste")
        textEquals(editor, name, "see you ")
        key("Select with the arrows")
        key("Left"); key("Left"); selected(5, 7)
        key("Copy"); selected(5, 7)
        key("Delete")
        textEquals(editor, name, "see y ")
        key("Paste")
        textEquals(editor, name, "see you ")
        // Some apps start the same text box again after a change. The panel stays, and still works.
        onMain { editor.getSystemService(android.view.inputmethod.InputMethodManager::class.java).restartInput(editor.fields.getValue(name)) }
        SystemClock.sleep(600)
        visible("Select with the arrows")
        key("Select all"); selected(0, 8)
        key("Delete")
        textEquals(editor, name, "")
        key("Letters")
        visible("q")
        // Another text box never begins with the panel open.
        key("Edit")
        visible("Select with the arrows")
        field(editor, "QA password editor")
        visible(PRIVATE_BOX)
        assertNull("No editing panel in a private box", find(product, "Select with the arrows"))
        visible("q")
        println("QA checkpoint: tools switch and every control of the editing panel")
    }
    private fun visible(label: String) = await("keyboard label: $label") { find(product, label) != null }
    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return requireNotNull(result).getOrThrow()
    }
    private fun field(activity: QaEditorActivity, label: String) {
        val bounds = onMain {
            val view = activity.fields.getValue(label)
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
        }
        tap(bounds, label)
        await("fixture field focused: $label") { onMain { activity.fields.getValue(label).hasFocus() } }
    }
    private fun textEquals(activity: QaEditorActivity, label: String, expected: String) {
        await("expected synthetic editor content: $label (length ${expected.length})") {
            onMain { activity.fields.getValue(label).text.toString() == expected }
        }
        println("QA checkpoint: $label expected length ${expected.length} matched")
    }
    private fun statusEquals(activity: QaEditorActivity, expected: String) =
        await("fixture status: $expected") { onMain { activity.status.text.toString() == expected } }

    // WindowManager focus and accessibility publication are asynchronous.
    // Only act on a visible application root that belongs to the focused product.
    private data class ProductWindow(val root: AccessibilityNodeInfo, val bounds: Rect)
    private fun appWindow(): ProductWindow? {
        for (window in freshWindows()) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION || !window.isFocused) continue
            val root = window.root ?: continue
            if (root.packageName?.toString() != product || !root.isVisibleToUser) continue
            val area = Rect().also { window.getBoundsInScreen(it) }
            if (!area.isEmpty) return ProductWindow(root, area)
        }
        // The active root may become available before the interactive window
        // list. Require the same package, window type, focus and valid bounds.
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        val root = automation.rootInActiveWindow ?: return null
        if (root.packageName?.toString() != product || !root.isVisibleToUser) return null
        val window = root.window ?: return null
        if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION || !window.isFocused) return null
        val area = Rect().also { window.getBoundsInScreen(it) }
        return if (area.isEmpty) null else ProductWindow(root, area)
    }

    private fun appNode(label: String): AccessibilityNodeInfo? =
        appWindow()?.let { match(it.root, product, label) }

    private fun appFocused(): Boolean = shell("dumpsys window").lineSequence().any {
        it.contains("mCurrentFocus=") &&
            (it.contains("$product/.MainActivity") || it.contains("$product/$product.MainActivity"))
    }

    private fun appScroll(down: Boolean) {
        var previous: Rect? = null
        var area: Rect? = null
        await("stable focused product accessibility window before scroll") {
            val next = if (appFocused()) appWindow()?.bounds else null
            val stable = next != null && next == previous
            previous = next
            if (stable) area = next
            stable
        }
        val r = requireNotNull(area)
        assertTrue("Product window lost focus before scroll", appFocused())
        val x = r.centerX()
        val high = r.top + (r.height() * 0.75).toInt()
        val low = r.top + (r.height() * 0.30).toInt()
        shell("input swipe $x ${if (down) high else low} $x ${if (down) low else high} 350")
        SystemClock.sleep(300)
    }

    private fun appLocate(label: String): AccessibilityNodeInfo {
        await("focused product accessibility tree before locating: $label") {
            appFocused() && appWindow() != null
        }
        appNode(label)?.let { return it }
        // Scan the app's own scroll area in both directions, without repeating touches.
        repeat(6) {
            appScroll(false)
            appNode(label)?.let { return it }
        }
        repeat(12) {
            appScroll(true)
            appNode(label)?.let { return it }
        }
        fail("Missing product control: $label; ${diagnostics()}")
        error("Unreachable")
    }

    private fun appButton(label: String) {
        appLocate(label)
        // A control at the very bottom lies under the system's own gesture strip. A person scrolls it into reach first.
        repeat(2) {
            val window = appWindow()
            val bounds = window?.let { match(it.root, product, label) }?.let { node -> Rect().also { node.getBoundsInScreen(it) } }
            val strip = (48 * instrumentation.targetContext.resources.displayMetrics.density).toInt()
            if (window != null && bounds != null && bounds.bottom > window.bounds.bottom - strip) appScroll(true)
        }
        var previous: Rect? = null
        var target: Rect? = null
        await("stable focused product control: $label") {
            val window = if (appFocused()) appWindow() else null
            val node = window?.let { match(it.root, product, label) }
            val candidate = if (node != null && node.isEnabled) {
                Rect().also { node.getBoundsInScreen(it) }.takeIf {
                    !it.isEmpty && window.bounds.contains(it.centerX(), it.centerY())
                }
            } else null
            val stable = candidate != null && candidate == previous
            previous = candidate
            if (stable) target = candidate
            stable
        }
        assertTrue("Product window focus changed before touch", appFocused())
        tap(requireNotNull(target), label)
    }

    // Compose publishes the contentDescription of a merging control that has
    // children on a synthetic child node (SemanticsNode.emitFakeNodes, ui 1.9.4).
    // That child always reports enabled and never clickable, so control state must
    // be read from the owning control, never from the node that carries the label.
    private fun owner(label: AccessibilityNodeInfo?, accept: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        val inside = Rect().also { (label ?: return null).getBoundsInScreen(it) }
        var current = label
        repeat(3) {
            val candidate = current ?: return null
            if (candidate.packageName?.toString() != product) return null
            val area = Rect().also { r -> candidate.getBoundsInScreen(r) }
            if (accept(candidate) && area.contains(inside.centerX(), inside.centerY())) return candidate
            current = candidate.parent
        }
        return null
    }

    // appLocate can observe a control during an in-flight scroll. Settle the
    // viewport before checking its state; only navigation may be repeated.
    // Never reissue a review, toggle or text edit after a failed assertion.
    // A disabled Compose button keeps its click handler (isClickable) but reports
    // disabled and withholds ACTION_CLICK; an enabled one reports both.
    private fun assertLookupReview(label: String, checkpoint: String, enabled: Boolean) {
        var lastState = "not observed"
        var previous: Rect? = null
        var stable: AccessibilityNodeInfo? = null
        repeat(3) {
            if (stable == null) {
                appLocate(label)
                val deadline = SystemClock.uptimeMillis() + 2_000
                while (stable == null && SystemClock.uptimeMillis() < deadline) {
                    val window = if (appFocused()) appWindow() else null
                    val node = window?.let { owner(match(it.root, product, label)) { n -> n.isClickable } }
                    val bounds = node?.let { Rect().also { r -> it.getBoundsInScreen(r) } }
                    // Only fixed control labels and boolean state are included.
                    lastState = if (node == null) "no owning control in focused product" else
                        "enabled=${node.isEnabled}, clickable=${node.isClickable}, " +
                            "clickAction=${node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }}, bounds=$bounds"
                    val visible = bounds?.takeIf { !it.isEmpty && window != null &&
                        window.bounds.contains(it.centerX(), it.centerY()) }
                    if (node != null && visible != null && visible == previous) stable = node
                    previous = visible
                    if (stable == null) SystemClock.sleep(150)
                }
                previous = null
            }
        }
        assertNotNull("$checkpoint: review control did not settle; $lastState", stable)
        val control = requireNotNull(stable)
        assertEquals("$checkpoint: review control enabled state; $lastState", enabled, control.isEnabled)
        assertEquals("$checkpoint: review control click action; $lastState", enabled,
            control.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK })
        println("QA checkpoint: $checkpoint review control enabled=$enabled verified")
    }

    private fun editableNode(label: String): AccessibilityNodeInfo? = owner(appNode(label)) { it.isEditable }

    private fun editLookupTerm(value: String) {
        val label = "Dictionary lookup term"
        appLocate(label)
        var editable: AccessibilityNodeInfo? = null
        await("focused editable dictionary input") {
            editable = if (appFocused()) editableNode(label)?.takeIf { it.isEnabled } else null
            editable != null
        }
        val arguments = android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        assertTrue("Product lost focus before synthetic edit", appFocused())
        assertTrue("Synthetic lookup edit rejected by accessibility action",
            requireNotNull(editable).performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments))
    }

    private fun onlineDictionaryScenario() {
        val toggle = "Enable online lookup for this visit"
        val review = "Review online dictionary term"
        val confirmation = "Open confirmed lookup"
        val label = "Dictionary lookup term"
        appLocate(toggle)
        assertNull("Default-off lookup must not expose review", appNode(review))
        appButton(toggle)
        assertLookupReview(review, "empty term", enabled = false)
        editLookupTerm("container")
        await("valid term accepted") { editableNode(label)?.text?.toString() == "container" }
        // Positive control: proves the disabled checks can observe an enabled button.
        assertLookupReview(review, "valid term", enabled = true)
        appButton(review)
        appLocate("Look up: container")
        appLocate(confirmation)
        // Accessibility set-text exercises a single oversized edit, rather than
        // repeatedly typing characters or placing data on the system clipboard.
        editLookupTerm("a".repeat(65))
        appLocate("Term too long. Nothing retained. Enter a shorter term (maximum 64 UTF-16 units).")
        assertLookupReview(review, "oversized edit", enabled = false)
        assertNull("Previous confirmation must not remain visible", appNode(confirmation))
        appLocate(label)
        await("oversized prefix not retained in editable text") {
            val node = editableNode(label)
            node != null && !node.text?.toString().orEmpty().contains("a".repeat(64))
        }
        editLookupTerm("network")
        appButton(review)
        appLocate("Look up: network")
        appButton("Cancel online lookup")
        await("cancel removes visible confirmation") { appNode(confirmation) == null }
        appButton(toggle)
        await("disabled lookup hides editable input") { appNode(label) == null }
        println("QA checkpoint: oversized dictionary edit rejected, stale review revoked, corrected review cancelled")
    }

    private val fixturePackage = "com.goreecloud.keyboard.qa"
    private val chooserPackages = setOf("com.android.intentresolver")
    private val pickerPackages = setOf("com.android.documentsui", "com.google.android.documentsui")
    private val secondPackage: String get() = instrumentation.context.packageName
    private fun enableSecondBrowser(enabled: Boolean) {
        automation.adoptShellPermissionIdentity("android.permission.CHANGE_COMPONENT_ENABLED_STATE")
        try {
            instrumentation.targetContext.packageManager.setComponentEnabledSetting(
                android.content.ComponentName(secondPackage, "com.goreecloud.keyboard.qa.QaSecondBrowserActivity"),
                if (enabled) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                android.content.pm.PackageManager.DONT_KILL_APP)
        } finally { automation.dropShellPermissionIdentity() }
    }
    private fun webHandlers(): Set<String> = Regex("([A-Za-z0-9_.]+)/[A-Za-z0-9_.$]+").findAll(
        shell("cmd package query-activities --brief -a android.intent.action.VIEW " +
            "-c android.intent.category.BROWSABLE -d https://en.wiktionary.org/"))
        .map { it.groupValues[1] }.toSet()

    // Android opens a default or sole browser without showing a chooser. Cut the
    // disposable emulator off the network and leave only the synthetic receiver
    // able to open links, and prove both, before any confirmed lookup is tapped.
    private fun withoutRealBrowsers(second: Boolean, block: () -> Unit) {
        val airplane = shell("cmd connectivity airplane-mode")
        val expected = if (second) setOf(fixturePackage, secondPackage) else setOf(fixturePackage)
        val disabled = mutableListOf<String>()
        try {
            shell("cmd connectivity airplane-mode enable")
            await("emulator network disabled") { shell("cmd connectivity airplane-mode") == "enabled" }
            enableSecondBrowser(second)
            for (round in 1..5) {
                val others = webHandlers() - expected
                if (others.isEmpty()) break
                for (pkg in others) {
                    disabled.add(pkg)
                    shell("pm disable-user --user 0 $pkg")
                }
            }
            // Default-browser changes settle asynchronously; the assertion below still decides.
            val deadline = SystemClock.uptimeMillis() + 10_000
            while (webHandlers() != expected && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(250)
            assertEquals("Only synthetic receivers may handle web links; default browser: " +
                shell("cmd role get-role-holders android.app.role.BROWSER"), expected, webHandlers())
            block()
        } finally {
            enableSecondBrowser(false)
            disabled.forEach { shell("pm enable --user 0 $it") }
            if (airplane == "disabled") shell("cmd connectivity airplane-mode disable")
        }
    }

    private fun reviewLookup(term: String) {
        val label = "Dictionary lookup term"
        appButton("Enable online lookup for this visit")
        editLookupTerm(term)
        await("synthetic lookup term accepted") { editableNode(label)?.text?.toString() == term }
        assertLookupReview("Review online dictionary term", "hand-off term", enabled = true)
        appButton("Review online dictionary term")
        appLocate("Look up: $term")
        appLocate("Destination: en.wiktionary.org")
        assertTrue("Review alone must not hand anything off", QaReferenceActivity.snapshot().isEmpty())
    }

    private fun assertLookupClosed(checkpoint: String) {
        await("$checkpoint: product focused again") { appFocused() && appWindow() != null }
        appLocate("Enable online lookup for this visit")
        await("$checkpoint: lookup closed and nothing retained") {
            appNode("Dictionary lookup term") == null && appNode("Open confirmed lookup") == null
        }
    }

    private fun systemEntry(packages: Set<String>, labels: List<String>): AccessibilityNodeInfo? = freshWindows()
        .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.mapNotNull { it.root }
        .filter { it.packageName?.toString() in packages }
        .firstNotNullOfOrNull { root -> labels.firstNotNullOfOrNull { match(root, root.packageName.toString(), it) } }

    private fun tapSystemEntry(packages: Set<String>, labels: List<String>) {
        var previous: Rect? = null
        var target: Rect? = null
        await("stable system entry: ${labels.first()}") {
            val bounds = systemEntry(packages, labels)?.let { Rect().also { r -> it.getBoundsInScreen(r) } }?.takeIf { !it.isEmpty }
            if (bounds != null && bounds == previous) target = bounds
            previous = bounds
            target != null
        }
        tap(requireNotNull(target), labels.first())
    }

    // System pickers can ignore a touch while a list is still settling. Only for these
    // system windows: wait, touch once, then use one accessibility click if nothing
    // happened. Product controls are never retried, and every outcome is asserted.
    private fun chooseSystemEntry(packages: Set<String>, labels: List<String>, chosen: () -> Boolean) {
        await("system entry shown: ${labels.first()}") { systemEntry(packages, labels) != null }
        SystemClock.sleep(1_000)
        tapSystemEntry(packages, labels)
        val deadline = SystemClock.uptimeMillis() + 4_000
        while (!chosen() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(150)
        if (chosen()) return
        var node = systemEntry(packages, labels)
        repeat(6) { if (node?.isClickable == false) node = node?.parent }
        val clicked = node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        println("QA note: system entry ${labels.first()} needed an accessibility click, accepted=$clicked")
        await("system entry chosen: ${labels.first()}", chosen)
    }

    private fun assertOneDelivery(address: String) {
        await("confirmed lookup delivered") { QaReferenceActivity.snapshot().isNotEmpty() }
        SystemClock.sleep(500)
        val delivered = QaReferenceActivity.snapshot()
        assertEquals("Exactly one hand-off", 1, delivered.size)
        val intent = delivered.single()
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(address, intent.dataString)
        assertEquals(setOf(Intent.CATEGORY_BROWSABLE), intent.categories.orEmpty())
        assertEquals("No extras may accompany the term", emptySet<String>(), intent.extras?.keySet().orEmpty())
        assertNull("No clip data may accompany the term", intent.clipData)
        assertNull("No selector may accompany the term", intent.selector)
        assertEquals("No URI grant may accompany the term", 0, intent.flags and
            (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
    }

    // Two independent browser packages and no default: Android must show its chooser.
    private fun chooserScenario() = withoutRealBrowsers(second = true) {
        val first = listOf("QA reference receiver", "Keyboard QA fixture")
        val second = listOf("QA second browser", "Tests for com.goreecloud.keyboard.qa")
        fun chooserReady() = await("chooser offers both synthetic browsers") {
            systemEntry(chooserPackages, first) != null && systemEntry(chooserPackages, second) != null
        }
        QaReferenceActivity.reset()
        reviewLookup("container")
        appButton("Open confirmed lookup")
        chooserReady()
        shell("input keyevent KEYCODE_BACK")
        assertLookupClosed("dismissed chooser")
        assertTrue("Dismissed chooser must not hand off a term", QaReferenceActivity.snapshot().isEmpty())
        reviewLookup("network")
        appButton("Open confirmed lookup")
        chooserReady()
        chooseSystemEntry(chooserPackages, first) { QaReferenceActivity.snapshot().isNotEmpty() }
        assertOneDelivery("https://en.wiktionary.org/wiki/Special:Search?search=network")
        shell("input keyevent KEYCODE_BACK")
        assertLookupClosed("chosen browser")
        QaReferenceActivity.reset()
        println("QA checkpoint: chooser dismissal sent nothing; chosen browser received one address")
    }

    private fun pickDocument(name: String) {
        appButton("Choose dictionary pack file")
        await("system document picker shown") {
            systemEntry(pickerPackages, listOf(name, "Show roots")) != null
        }
        // The picker can reopen in the last folder; allow it to load before navigating.
        val deadline = SystemClock.uptimeMillis() + 3_000
        while (systemEntry(pickerPackages, listOf(name)) == null && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(150)
        if (systemEntry(pickerPackages, listOf(name)) == null) {
            // The start page usually offers the source directly. Opening the side
            // menu as well would put a second, covered entry behind it.
            if (systemEntry(pickerPackages, listOf(QaDocumentsProvider.TITLE)) == null)
                tapSystemEntry(pickerPackages, listOf("Show roots"))
            tapSystemEntry(pickerPackages, listOf(QaDocumentsProvider.TITLE))
        }
        chooseSystemEntry(pickerPackages, listOf(name)) { appFocused() }
        appLocate("File selected; review before installation")
    }

    private fun documentPickerScenario() {
        val install = "Install verified dictionary pack"
        val verify = "Verify selected pack"
        val installed = "Remove Networking pack"
        QaDocumentsProvider.reset()
        // Leaving the picker without a file must select and read nothing.
        appButton("Choose dictionary pack file")
        await("system document picker shown") { systemEntry(pickerPackages, listOf("Show roots")) != null }
        repeat(3) {
            if (!appFocused()) { shell("input keyevent KEYCODE_BACK"); SystemClock.sleep(700) }
        }
        appLocate("No supported file selected")
        assertNull("Cancelled picker must not offer verification", appNode(verify))
        assertTrue("Cancelled picker must not read a file", QaDocumentsProvider.opens().isEmpty())

        // An altered but well formed pack is read only on request, then refused.
        pickDocument(QaDocumentsProvider.ALTERED)
        assertTrue("Selection alone must not read the file", QaDocumentsProvider.opens().isEmpty())
        appButton(verify)
        appLocate("File unavailable or not an approved edition. Nothing installed.")
        assertEquals(listOf(QaDocumentsProvider.ALTERED), QaDocumentsProvider.opens())
        assertNull("Refused pack must not be installable", appNode(install))
        appLocate("No installed packs")

        // The approved pack installs only after a separate confirmation, and persists.
        QaDocumentsProvider.reset()
        pickDocument(QaDocumentsProvider.APPROVED)
        assertTrue("Selection alone must not read the file", QaDocumentsProvider.opens().isEmpty())
        appButton(verify)
        appLocate("Reviewed bytes match the approved catalog")
        assertEquals(listOf(QaDocumentsProvider.APPROVED), QaDocumentsProvider.opens())
        assertNull("Verification alone must not install", appNode(installed))
        appButton(install)
        appLocate("Verified dictionary collection saved locally")
        appLocate(installed)
        appButton("Close dictionary packs")
        appButton("Open installed dictionary packs")
        appLocate(installed)
        appButton("Reset installed dictionary packs")
        appButton("Confirm pack reset")
        appLocate("Installed packs cleared")
        assertEquals("One read for one verification", 1, QaDocumentsProvider.opens().size)
        println("QA checkpoint: picker cancel, altered pack refusal, approved pack install, reopen and reset")
    }

    private fun focusedActivity(): String = shell("dumpsys window").lineSequence()
        .firstOrNull { it.contains("mFocusedApp=") }?.trim().orEmpty()

    // A new activity would hold no pending review and pass without proving anything,
    // so require that the very same activity record comes back.
    private fun interrupt(checkpoint: String, leave: () -> Unit, back: () -> Unit) {
        val before = focusedActivity()
        assertTrue("$checkpoint: product activity identified", before.contains("$product/.MainActivity"))
        leave()
        await("$checkpoint: product lost focus") { !appFocused() }
        SystemClock.sleep(500)
        back()
        await("$checkpoint: product focused again") { appFocused() && appWindow() != null }
        assertEquals("$checkpoint: same activity must return", before, focusedActivity())
    }
    private fun leaveHome(checkpoint: String, whileAway: () -> Unit = {}) = interrupt(checkpoint,
        { shell("input keyevent KEYCODE_HOME") },
        { whileAway(); shell("am start -W -f 0x20000000 -n $product/.MainActivity") })

    private fun assertPackReviewGone(checkpoint: String) {
        appLocate("Choose dictionary pack file")
        for (label in listOf("Install verified dictionary pack", "Verify selected pack",
            "Checking approved edition", "Reviewed bytes match the approved catalog", "Remove Networking pack"))
            assertNull("$checkpoint: must not remain after leaving: $label", appNode(label))
        appButton("Open installed dictionary packs")
        appLocate("No installed packs")
        appButton("Close dictionary packs")
    }

    private fun interruptedPackScenario() {
        // Leave with a verified pack waiting for the install confirmation.
        QaDocumentsProvider.reset()
        pickDocument(QaDocumentsProvider.APPROVED)
        appButton("Verify selected pack")
        appLocate("Install verified dictionary pack")
        leaveHome("pending install")
        assertPackReviewGone("pending install")

        // Leave while the provider is still reading; its late result must be dropped.
        QaDocumentsProvider.reset()
        QaDocumentsProvider.hold()
        try {
            pickDocument(QaDocumentsProvider.DELAYED)
            appButton("Verify selected pack")
            await("held read started") { QaDocumentsProvider.opens() == listOf(QaDocumentsProvider.DELAYED) }
            assertTrue("Read must still be pending when leaving", QaDocumentsProvider.served().isEmpty())
            leaveHome("read in progress") {
                QaDocumentsProvider.release()
                await("late approved bytes delivered") { QaDocumentsProvider.served() == listOf(QaDocumentsProvider.DELAYED) }
                SystemClock.sleep(500)
            }
            assertPackReviewGone("read in progress")
        } finally { QaDocumentsProvider.release() }
        println("QA checkpoint: leaving dropped a pending install and a late read; nothing installed")
    }

    private fun interruptedLookupScenario() = withoutRealBrowsers(second = false) {
        QaReferenceActivity.reset()
        reviewLookup("container")
        appLocate("Open confirmed lookup")
        leaveHome("pending lookup")
        assertLookupClosed("pending lookup")
        // The notification shade takes focus without pausing the activity.
        reviewLookup("network")
        appLocate("Open confirmed lookup")
        interrupt("shade over pending lookup", { shell("cmd statusbar expand-notifications") }, { shell("cmd statusbar collapse") })
        assertLookupClosed("shade over pending lookup")
        assertTrue("Interrupted reviews must not hand off a term", QaReferenceActivity.snapshot().isEmpty())
        println("QA checkpoint: leaving and focus loss closed pending lookups; nothing handed off")
    }

    // With one web handler Android opens the confirmed address directly, without a chooser.
    private fun browserHandoffScenario() = withoutRealBrowsers(second = false) {
        QaReferenceActivity.reset()
        // Cancelling a reviewed term must send nothing and must require a new review.
        reviewLookup("container")
        appButton("Cancel online lookup")
        await("cancelled review removed") { appNode("Open confirmed lookup") == null }
        appButton("Enable online lookup for this visit")
        assertLookupClosed("cancelled review")
        assertTrue("Cancelled review must not hand off a term", QaReferenceActivity.snapshot().isEmpty())

        // A term with a space and punctuation also proves the query is encoded.
        reviewLookup("c++ build")
        appButton("Open confirmed lookup")
        assertOneDelivery("https://en.wiktionary.org/wiki/Special:Search?search=c%2B%2B+build")
        shell("input keyevent KEYCODE_BACK")
        assertLookupClosed("completed hand-off")
        QaReferenceActivity.reset()
        println("QA checkpoint: cancelled review sent nothing; one confirmed lookup carried only its address")
    }

    // Found on a physical phone: a text box low on the product screen stayed hidden
    // behind the keyboard. Start with the box where the keyboard will cover it.
    private fun practiceFieldScenario() {
        val label = "Type a sample"
        fun box(): Rect? = owner(appNode(label)) { it.isEditable }?.let { Rect().also { r -> it.getBoundsInScreen(r) } }
        fun imeTop(): Int? = freshWindows().firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            ?.let { w -> Rect().also { w.getBoundsInScreen(it) } }?.takeIf { !it.isEmpty }?.top
        appLocate(label)
        val screen = requireNotNull(appWindow()).bounds
        val lowest = screen.top + (screen.height() * 0.92).toInt()
        val covered = screen.top + (screen.height() * 0.70).toInt()
        repeat(20) {
            val now = box()
            if (now == null || now.top < covered || now.bottom > lowest) {
                val down = now != null && now.top < covered
                val from = screen.centerY(); val step = screen.height() / 12
                shell("input swipe ${screen.centerX()} $from ${screen.centerX()} ${if (down) from + step else from - step} 400")
                SystemClock.sleep(400)
            }
        }
        val before = requireNotNull(box()) { "practice box not visible before opening the keyboard" }
        assertTrue("Practice box must start low on the screen: $before", before.top >= covered && before.bottom <= lowest)
        tap(before, "practice box")
        await("keyboard opened over the product") { imeTop() != null }
        assertTrue("Keyboard must cover the starting position", requireNotNull(imeTop()) < before.bottom)
        await("practice box visible above the keyboard") {
            val now = box(); val top = imeTop()
            now != null && top != null && now.height() >= before.height() * 3 / 4 && now.bottom <= top
        }
        shell("input keyevent KEYCODE_BACK")
        await("keyboard closed") { imeTop() == null }
        println("QA checkpoint: a low practice box moved above the keyboard")
    }

    private fun assertItem(label: String, syntheticText: String) {
        // A semantic card summary binds ordinal, color, title and payload in
        // one accessible node, including when a tall card crosses the viewport.
        // Match the exact known synthetic value, not just a color or position.
        val expected = "$label\nTitle: $syntheticText\n$syntheticText"
        appLocate(expected)
        var consecutive = 0
        await("stable synthetic card identity and metadata: $label") {
            val node = appNode(expected)
            consecutive = if (node?.contentDescription?.toString() == expected) consecutive + 1 else 0
            consecutive >= 2
        }
    }

    /** The actions of an item wait behind its three dots. An open menu stays open when the item moves. */
    private fun itemButton(number: Int, label: String) {
        repeat(2) {
            if (appNode(label) == null) { appButton("Menu of item $number"); SystemClock.sleep(600) }
        }
        appButton(label)
    }

    private fun clipboardScenario(editor: QaEditorActivity) {
        val manager = editor.getSystemService(android.content.ClipboardManager::class.java)
        fun launch(text: String, sensitive: Boolean = false) {
            await("synthetic fixture focused for clipboard") { onMain { editor.hasWindowFocus() } }
            onMain {
                val clip = android.content.ClipData.newPlainText("Synthetic QA", text)
                if (sensitive) clip.description.extras = android.os.PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
                manager.setPrimaryClip(clip)
            }
            openPage("saved")
        }
        fun leave() {
            // From the first settings page, one Back leaves the app. Never press it again on a guess:
            // a late press would close the synthetic editor behind it.
            openPage("home")
            await("first settings page shown") { appNode("Search settings") != null }
            shell("input keyevent KEYCODE_BACK")
            await("fixture resumed") { onMain { editor.hasWindowFocus() } }
        }
        fun save() {
            appButton("Save current clipboard")
            appButton("Save text")
        }
        fun copy(text: String, sensitive: Boolean = false) {
            await("synthetic fixture focused for copying") { onMain { editor.hasWindowFocus() } }
            onMain {
                val clip = android.content.ClipData.newPlainText("Synthetic QA", text)
                if (sensitive) clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                manager.setPrimaryClip(clip)
            }
            SystemClock.sleep(700)
        }
        // The editing panel was tested before this, and what it cut and copied is here too. Begin with an empty list.
        openPage("saved")
        appButton("Clear all saved items")
        appButton("Delete all")
        leave()
        // What is copied goes to the keyboard by itself. Secret text never does.
        copy("GC synthetic copied first")
        copy("GC synthetic copied secret", sensitive = true)
        copy("GC synthetic copied second")
        openPage("saved")
        appLocate("2 of 50 items")
        assertItem("Item 1 · Purple", "GC synthetic copied second")
        assertItem("Item 2 · Purple", "GC synthetic copied first")
        assertNull("Secret text must not be kept", appNode("GC synthetic copied secret"))
        leave()
        field(editor, "QA plain editor")
        onMain { editor.fields.getValue("QA plain editor").setText("") }
        key("Saved items")
        await("copied text in the keyboard") { find(product, "GC synthetic copied first") != null }
        // The three dots of an item, in the keyboard itself.
        key("Menu for: GC synthetic copied first")
        visible("Share")
        key("Pin")
        visible("Unpin")
        key("Blue")
        key("Back to what you copied")
        visible("GC synthetic copied first")
        key("GC synthetic copied first")
        textEquals(editor, "QA plain editor", "GC synthetic copied first")
        key("Menu for: GC synthetic copied first")
        key("Unpin")
        visible("Pin")
        key("Purple")
        key("Back to what you copied")
        println("QA checkpoint: the menu of a copied item pins, colors and pastes in the keyboard")
        key("Letters")
        hideKeyboard()
        // Nothing is online at first: the writing help only says so.
        field(editor, "QA plain editor")
        key("Show the tools")
        key("Ask AI")
        visible("Internet is off")
        key("Letters")
        // The floating keyboard leaves the page alone and can be put back.
        key("Show the tools")
        key("Floating keyboard")
        visible("Move the keyboard")
        visible("q")
        key("Put the keyboard back")
        await("keyboard is docked again") { find(product, "Move the keyboard") == null }
        onMain { editor.fields.getValue("QA plain editor").setText("") }
        hideKeyboard()
        println("QA checkpoint: internet is off at first, and the floating keyboard comes and goes")
        // From here on, only what is saved by hand.
        openPage("saved")
        appButton("Keep what I copy")
        leave()
        copy("GC synthetic not kept")
        openPage("saved")
        appLocate("2 of 50 items")
        leave()
        println("QA checkpoint: copied text arrives in the keyboard, secret text does not, and the switch stops it")
        // Clean only the disposable test app's explicitly saved collection.
        launch("GC synthetic clipboard alpha")
        appButton("Clear all saved items")
        appButton("Delete all")
        leave()
        launch("GC synthetic clipboard alpha")
        save()
        appLocate("1 of 50 items")
        leave()
        launch("GC synthetic clipboard beta")
        save()
        appLocate("2 of 50 items")
        itemButton(2, "Move item 2 up")
        itemButton(1, "Item 1 color: Purple")
        appButton("Blue")
        assertItem("Item 1 · Blue", "GC synthetic clipboard alpha")
        leave()
        launch("GC synthetic marked sensitive", sensitive = true)
        save()
        appLocate("Clipboard unavailable or marked sensitive. Nothing saved.")
        appLocate("2 of 50 items")
        assertItem("Item 1 · Blue", "GC synthetic clipboard alpha")
        assertItem("Item 2 · Purple", "GC synthetic clipboard beta")
        // Three distinct synthetic items: two matching colors separated by one
        // hidden item. Reorder through actual filtered controls, then verify
        // the full collection, including the unchanged hidden middle slot.
        leave()
        launch("GC synthetic clipboard gamma")
        save()
        appLocate("3 of 50 items")
        assertItem("Item 1 · Purple", "GC synthetic clipboard gamma")
        itemButton(1, "Item 1 color: Purple")
        appButton("Blue")
        itemButton(2, "Move item 2 down")
        assertItem("Item 1 · Blue", "GC synthetic clipboard gamma")
        assertItem("Item 2 · Purple", "GC synthetic clipboard beta")
        assertItem("Item 3 · Blue", "GC synthetic clipboard alpha")
        appButton("Filter: All colors")
        appButton("Blue")
        appLocate("Move matching items without changing hidden item positions.")
        assertItem("Item 1 · Blue", "GC synthetic clipboard gamma")
        assertItem("Item 2 · Blue", "GC synthetic clipboard alpha")
        itemButton(2, "Move item 2 up")
        assertItem("Item 1 · Blue", "GC synthetic clipboard alpha")
        assertItem("Item 2 · Blue", "GC synthetic clipboard gamma")
        appButton("Filter: blue")
        appButton("All colors")
        assertItem("Item 1 · Blue", "GC synthetic clipboard alpha")
        assertItem("Item 2 · Purple", "GC synthetic clipboard beta")
        assertItem("Item 3 · Blue", "GC synthetic clipboard gamma")
        println("QA checkpoint: filtered clipboard reorder preserves hidden middle slot")
        leave()
        launch("GC synthetic clipboard reopen")
        appLocate("3 of 50 items")
        assertItem("Item 1 · Blue", "GC synthetic clipboard alpha")
        assertItem("Item 2 · Purple", "GC synthetic clipboard beta")
        assertItem("Item 3 · Blue", "GC synthetic clipboard gamma")
        appButton("Clear all saved items")
        appButton("Delete all")
        openPage("my_words")
        val saved = appLocate("teh")
        var parent: AccessibilityNodeInfo? = saved
        var remove: AccessibilityNodeInfo? = null
        repeat(3) {
            if (remove == null) {
                remove = match(parent, product, "Remove word")
                parent = parent?.parent
            }
        }
        val removeWord = requireNotNull(remove) { "Synthetic personal word remove control unavailable" }
        tap(Rect().also { removeWord.getBoundsInScreen(it) }, "Remove synthetic personal word")
        await("dictionary removal reflected") { appNode("teh") == null }
        println("QA checkpoint: acknowledged personal word persisted and explicitly removed")
        openPage("lookup")
        onlineDictionaryScenario()
        openPage("packs")
        documentPickerScenario()
        openPage("lookup")
        // Chooser first: a sole browser can become the default, which hides the chooser.
        chooserScenario()
        browserHandoffScenario()
        leave()
        onMain { manager.clearPrimaryClip() }
        println("QA checkpoint: clipboard encrypted collection, reorder, color and sensitive rejection")
        // Last, because pressing Home changes what lies behind the product: from here
        // on, Back no longer returns to the synthetic editor.
        openPage("packs")
        interruptedPackScenario()
        openPage("lookup")
        interruptedLookupScenario()
        openPage("typing")
        practiceFieldScenario()
    }

    @Test fun realImeTypingAndPrivacyTransitions() {
        assertTrue("Only a disposable Android emulator is authorized",
            shell("getprop ro.kernel.qemu") == "1" || shell("getprop ro.boot.qemu") == "1")
        val previousIme = shell("settings get secure default_input_method")
        val previouslyEnabled = shell("ime list -s").lineSequence().any { it.trim() == ime }
        val previousHardwareSetting = shell("settings get secure show_ime_with_hard_keyboard")
        val safeComponent = Regex("[A-Za-z0-9_./]+")
        assertTrue("Expected existing IME for restoration", safeComponent.matches(previousIme) && previousIme.contains("/"))
        val info = automation.serviceInfo
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        automation.serviceInfo = info
        var activity: QaEditorActivity? = null
        try {
            shell("input keyevent KEYCODE_WAKEUP")
            shell("wm dismiss-keyguard")
            val launch = Intent(instrumentation.targetContext, QaEditorActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val editor = instrumentation.startActivitySync(launch) as QaEditorActivity
            activity = editor
            activeFixture = editor
            await("fixture window focused before IME switch") { onMain { editor.hasWindowFocus() } }
            assertEquals("com.goreecloud.keyboard.qa", editor.packageName)
            statusEquals(editor, "QA status: ready")
            shell("settings put secure show_ime_with_hard_keyboard 1")
            shell("ime enable $ime")
            shell("ime set $ime")
            await("keyboard selected") { shell("settings get secure default_input_method") == ime }
            await("fixture window focused after IME switch") { onMain { editor.hasWindowFocus() } }

            field(editor, "QA plain editor")
            visible("Emoji")
            key("h")
            textEquals(editor, "QA plain editor", "h")
            key("i")
            textEquals(editor, "QA plain editor", "hi")
            key("Space")
            textEquals(editor, "QA plain editor", "hi ")
            key("Shift")
            visible("Shift on")
            key("A")
            textEquals(editor, "QA plain editor", "hi A")
            visible("Shift")
            key("Delete")
            textEquals(editor, "QA plain editor", "hi ")
            // The original gesture acceptance gate. No retry or substitution.
            key("Shift", maxOf(1000L, ViewConfiguration.getLongPressTimeout().toLong() + 300L))
            visible("Caps lock on")
            key("A")
            textEquals(editor, "QA plain editor", "hi A")
            key("B")
            textEquals(editor, "QA plain editor", "hi AB")
            visible("Caps lock on")
            key("Caps lock on")
            visible("Shift")
            key("Delete")
            textEquals(editor, "QA plain editor", "hi A")
            key("Delete")
            textEquals(editor, "QA plain editor", "hi ")
            // The benchmark interaction is an actual rapid pair of physical touches, not an accessibility click.
            key("Shift", twice = true)
            visible("Caps lock on")
            key("A")
            key("B")
            textEquals(editor, "QA plain editor", "hi AB")
            key("Caps lock on")
            visible("Shift")
            key("Delete")
            key("Delete")
            textEquals(editor, "QA plain editor", "hi ")
            key("Numbers and symbols")
            visible("Letters")
            assertNull("Symbol layout must not expose alphabet keys", find(product, "q"))
            key("1")
            textEquals(editor, "QA plain editor", "hi 1")
            key("Letters")
            visible("Numbers and symbols")
            visible("q")
            assertNull("Alphabet layout must not expose number-row keys", find(product, "1"))

            onMain { editor.fields.getValue("QA plain editor").setSelection(0, 2) }
            await("selection applied") { onMain {
                editor.fields.getValue("QA plain editor").let { it.selectionStart == 0 && it.selectionEnd == 2 }
            } }
            SystemClock.sleep(300)
            key("Delete")
            textEquals(editor, "QA plain editor", " 1")
            key("Next")
            statusEquals(editor, "QA status: Next delivered")
            swipeScenario(editor)

            field(editor, "QA password editor")
            visible(PRIVATE_BOX)
            key("x")
            statusEquals(editor, "QA password length: 1")
            key("Delete")
            statusEquals(editor, "QA password length: 0")
            // The same movement that writes a word above may only press its first key here.
            swipe("hello")
            statusEquals(editor, "QA password length: 1")
            assertNull("Private box must not offer emoji or saved items", find(product, "Saved items"))
            key("Delete")
            statusEquals(editor, "QA password length: 0")

            field(editor, "QA numeric editor")
            visible("Settings")
            key("7"); key("3")
            textEquals(editor, "QA numeric editor", "73")
            assertNull("Numeric editor must not expose alphabet keys", find(product, "q"))

            field(editor, "QA no-learning editor")
            visible(PRIVATE_BOX)
            key("z")
            textEquals(editor, "QA no-learning editor", "z")
            hideKeyboard()

            // Explicit debug-only experiment in the marked synthetic editor.
            field(editor, "QA rhythm editor")
            visible("Synthetic Rhythm QA only")
            key("Start Rhythm QA")
            await("explicit experiment start") {
                find(product, "Rhythm QA move cursor") != null ||
                    find(product, "Rhythm QA cursor observed") != null
            }
            assertNull("Start control must disappear after admission", find(product, "Start Rhythm QA"))
            onMain { editor.fields.getValue("QA rhythm editor").setSelection(0) }
            SystemClock.sleep(350)
            onMain { editor.fields.getValue("QA rhythm editor").setSelection(1) }
            visible("Rhythm QA cursor observed")
            for ((index, letter) in "teh".withIndex()) {
                key("QA $letter")
                textEquals(editor, "QA rhythm editor", " " + "teh".take(index + 1))
                await("owned composing range acknowledged") {
                    onMain {
                        val value = editor.fields.getValue("QA rhythm editor").text
                        BaseInputConnection.getComposingSpanStart(value) == 1 &&
                            BaseInputConnection.getComposingSpanEnd(value) == index + 2
                    }
                }
                visible("Rhythm QA preview ready")
            }
            visible("Use the")
            textEquals(editor, "QA rhythm editor", " teh")
            // Explicit dictionary action on the first acknowledged synthetic word.
            // No correction, text change, or automatic learning is permitted.
            key("QA Add word")
            visible("Save synthetic word: teh")
            key("QA Confirm word")
            visible("QA personal word saved")
            textEquals(editor, "QA rhythm editor", " teh")
            assertNull("Confirmed word offer must be consumed", find(product, "QA Confirm word"))
            key("QA finish word")
            visible("Rhythm QA word ended")
            textEquals(editor, "QA rhythm editor", " teh")
            await("termination cleared composing span without changing text") {
                onMain {
                    val value = editor.fields.getValue("QA rhythm editor").text
                    BaseInputConnection.getComposingSpanStart(value) == -1 &&
                        BaseInputConnection.getComposingSpanEnd(value) == -1
                }
            }
            assertNull("Terminated preview must disappear", find(product, "Use the"))
            key("QA space")
            visible("Rhythm QA space inserted")
            textEquals(editor, "QA rhythm editor", " teh ")
            await("space inserted with no composing span") {
                onMain {
                    val value = editor.fields.getValue("QA rhythm editor").text
                    BaseInputConnection.getComposingSpanStart(value) == -1 &&
                        BaseInputConnection.getComposingSpanEnd(value) == -1
                }
            }
            key("QA burst")
            textEquals(editor, "QA rhythm editor", " teh teh")
            await("rapid input acknowledged exact second composing span") {
                onMain {
                    val value = editor.fields.getValue("QA rhythm editor").text
                    BaseInputConnection.getComposingSpanStart(value) == 5 &&
                        BaseInputConnection.getComposingSpanEnd(value) == 8
                }
            }
            visible("Rhythm QA preview ready")
            visible("Use the")
            key("Use the")
            textEquals(editor, "QA rhythm editor", " teh the")
            visible("Rhythm QA replacement acknowledged")
            await("composing span cleared") {
                onMain { BaseInputConnection.getComposingSpanStart(editor.fields.getValue("QA rhythm editor").text) == -1 }
            }
            assertNull("Consumed preview must disappear", find(product, "Use the"))
            field(editor, "QA password editor")
            visible(PRIVATE_BOX)
            assertNull("Synthetic panel must not appear in a private field", find(product, "Synthetic Rhythm QA only"))
            assertNull("Private field must not expose Add word", find(product, "QA Add word"))
            hideKeyboard()
            clipboardScenario(editor)

        } finally {
            activeFixture = null
            activity?.let { editor -> onMain { editor.finish() } }
            shell("ime set $previousIme")
            if (!previouslyEnabled) shell("ime disable $ime")
            if (previousHardwareSetting == "0" || previousHardwareSetting == "1") {
                shell("settings put secure show_ime_with_hard_keyboard $previousHardwareSetting")
            } else if (previousHardwareSetting == "null") {
                shell("settings delete secure show_ime_with_hard_keyboard")
            }
        }
    }
}
