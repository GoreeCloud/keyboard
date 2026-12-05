package com.goreecloud.keyboard.qa

import android.app.UiAutomation
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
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
    private fun find(pkg: String, label: String): AccessibilityNodeInfo? {
        for (window in automation.windows) {
            match(window.root, pkg, label)?.let { return it }
        }
        return match(automation.rootInActiveWindow, pkg, label)
    }

    // Only system-owned window text is included, and only on a disposable synthetic emulator.
    private fun systemLabels(node: AccessibilityNodeInfo?, labels: MutableList<String>, depth: Int = 0) {
        if (node == null || depth > 8 || labels.size >= 12) return
        if (node.packageName?.toString() in setOf("android", "com.android.systemui")) {
            node.text?.toString()?.take(160)?.takeIf { it.isNotBlank() }?.let { labels.add(it) }
        }
        for (i in 0 until node.childCount) {
            if (labels.size >= 12) break
            systemLabels(node.getChild(i), labels, depth + 1)
        }
    }
    private fun diagnostics(): String = runCatching {
        automation.windows.joinToString("; ") { window ->
            val root = window.root
            val labels = mutableListOf<String>()
            systemLabels(root, labels)
            "type=${window.type} package=${root?.packageName} class=${root?.className} active=${window.isActive} systemLabels=$labels"
        } + "; focus=" + shell("dumpsys window").lineSequence()
            .filter { it.contains("mCurrentFocus=") || it.contains("mFocusedApp=") }.take(6).joinToString("; ")
    }.getOrDefault("window diagnostics unavailable")

    private fun await(label: String, check: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (check()) return
            SystemClock.sleep(150)
        }
        fail("Synthetic QA timeout: $label; windows: ${diagnostics()}")
    }
    private fun tap(bounds: Rect, label: String) {
        assertFalse("Empty target bounds: $label", bounds.isEmpty)
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN,
            bounds.exactCenterX(), bounds.exactCenterY(), 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        val up = MotionEvent.obtain(now, now + 35, MotionEvent.ACTION_UP,
            bounds.exactCenterX(), bounds.exactCenterY(), 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        try {
            assertTrue("Touch down rejected: $label", automation.injectInputEvent(down, true))
            assertTrue("Touch up rejected: $label", automation.injectInputEvent(up, true))
        } finally { down.recycle(); up.recycle() }
        SystemClock.sleep(180)
    }
    private fun key(label: String) {
        // Resolve and capture the bounds in one polling operation. Compose may
        // replace its accessibility node between independent tree queries.
        var target: Rect? = null
        await("keyboard key with visible bounds: $label") {
            val node = find(product, label)
            val bounds = Rect()
            if (node != null) node.getBoundsInScreen(bounds)
            if (node == null || bounds.isEmpty) false
            else { target = bounds; true }
        }
        tap(requireNotNull(target), label)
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
            await("fixture window focused before IME switch") { onMain { editor.hasWindowFocus() } }
            assertEquals("com.goreecloud.keyboard.qa", editor.packageName)
            statusEquals(editor, "QA status: ready")
            shell("settings put secure show_ime_with_hard_keyboard 1")
            shell("ime enable $ime")
            shell("ime set $ime")
            await("keyboard selected") { shell("settings get secure default_input_method") == ime }
            await("fixture window focused after IME switch") { onMain { editor.hasWindowFocus() } }

            field(editor, "QA plain editor")
            visible("Offline · English")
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
            key("Numbers and symbols"); key("1")
            textEquals(editor, "QA plain editor", "hi 1")
            key("Letters")

            onMain { editor.fields.getValue("QA plain editor").setSelection(0, 2) }
            await("selection applied") { onMain {
                editor.fields.getValue("QA plain editor").let { it.selectionStart == 0 && it.selectionEnd == 2 }
            } }
            SystemClock.sleep(300)
            key("Delete")
            textEquals(editor, "QA plain editor", " 1")
            key("Next")
            statusEquals(editor, "QA status: Next delivered")

            field(editor, "QA password editor")
            visible("Private field")
            key("x")
            statusEquals(editor, "QA password length: 1")
            key("Delete")
            statusEquals(editor, "QA password length: 0")

            field(editor, "QA numeric editor")
            visible("Offline · English")
            key("7"); key("3")
            textEquals(editor, "QA numeric editor", "73")
            assertNull("Numeric editor must not expose alphabet keys", find(product, "q"))

            field(editor, "QA no-learning editor")
            visible("Private field")
            key("z")
            textEquals(editor, "QA no-learning editor", "z")
            key("Hide")
            await("IME dismissed") { find(product, "Hide") == null }
        } finally {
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
