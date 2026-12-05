package com.goreecloud.keyboard.qa

import android.app.UiAutomation
import android.os.Bundle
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

/** Tests real IME touch events and a separate synthetic editor. Refuses physical devices. */
@RunWith(AndroidJUnit4::class)
class KeyboardRuntimeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation: UiAutomation get() = instrumentation.uiAutomation
    private val product = "com.goreecloud.keyboard"
    private val testPackage = "com.goreecloud.keyboard.test"
    private val ime = "$product/.KeyboardService"

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().use { it.readText().trim() }

    private fun match(node: AccessibilityNodeInfo?, pkg: String, label: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.packageName?.toString() == pkg && node.isVisibleToUser &&
            (node.text?.toString() == label || node.contentDescription?.toString() == label ||
                node.hintText?.toString() == label)) return node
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

    private fun await(label: String, check: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (check()) return
            SystemClock.sleep(150)
        }
        fail("Synthetic QA timeout: $label")
    }

    private fun node(pkg: String, label: String): AccessibilityNodeInfo {
        await(label) { find(pkg, label) != null }
        return requireNotNull(find(pkg, label)) { "Node disappeared: $label" }
    }

    private fun tap(pkg: String, label: String) {
        val bounds = Rect()
        node(pkg, label).getBoundsInScreen(bounds)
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

    private fun key(label: String) = tap(product, label)
    private fun field(label: String) = tap(testPackage, label)
    private fun textEquals(label: String, expected: String) {
        await("expected synthetic editor content: $label") {
            find(testPackage, label)?.text?.toString() == expected
        }
    }
    private fun visible(pkg: String, label: String) = await(label) { find(pkg, label) != null }

    @Test fun realImeTypingAndPrivacyTransitions() {
        assertTrue("Only a disposable Android emulator is authorized",
            shell("getprop ro.kernel.qemu") == "1" || shell("getprop ro.boot.qemu") == "1")
        val previousIme = shell("settings get secure default_input_method")
        val previouslyEnabled = shell("ime list -s").lineSequence().any { it.trim() == ime }
        val previousHardwareSetting = shell("settings get secure show_ime_with_hard_keyboard")
        val safeComponent = Regex("[A-Za-z0-9_./]+")
        assertTrue("Expected existing IME for restoration", safeComponent.matches(previousIme) && previousIme.contains("/"))
        val info = automation.serviceInfo
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        automation.serviceInfo = info
        try {
            shell("settings put secure show_ime_with_hard_keyboard 1")
            shell("ime enable $ime")
            shell("ime set $ime")
            await("keyboard selected") { shell("settings get secure default_input_method") == ime }
            shell("am start -W -n $testPackage/com.goreecloud.keyboard.qa.QaEditorActivity")

            field("QA plain editor")
            visible(product, "Offline · English")
            key("h"); key("i"); key("Space"); key("Shift"); key("A"); key("Delete")
            textEquals("QA plain editor", "hi ")
            key("Numbers and symbols"); key("1")
            textEquals("QA plain editor", "hi 1")
            key("Letters")

            val selection = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, 2)
            }
            assertTrue("Selection request failed",
                node(testPackage, "QA plain editor").performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selection))
            await("selection applied") {
                find(testPackage, "QA plain editor")?.let { it.textSelectionStart == 0 && it.textSelectionEnd == 2 } == true
            }
            SystemClock.sleep(250)
            key("Delete")
            textEquals("QA plain editor", " 1")
            key("Next")
            visible(testPackage, "QA status: Next delivered")

            field("QA password editor")
            visible(product, "Private field")
            key("x")
            visible(testPackage, "QA password length: 1")
            key("Delete")
            visible(testPackage, "QA password length: 0")

            field("QA numeric editor")
            visible(product, "Offline · English")
            key("7"); key("3")
            textEquals("QA numeric editor", "73")
            assertNull("Numeric editor must not expose alphabet keys", find(product, "q"))

            field("QA no-learning editor")
            visible(product, "Private field")
            key("z")
            textEquals("QA no-learning editor", "z")
            key("Hide")
            await("IME dismissed") { find(product, "Hide") == null }
        } finally {
            // Restore only the emulator's previous input configuration, regardless of test outcome.
            shell("am force-stop $testPackage")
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
