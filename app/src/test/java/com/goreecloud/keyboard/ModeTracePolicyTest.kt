package com.goreecloud.keyboard

import org.junit.Assert.*
import org.junit.Test

class ModeTracePolicyTest {
    @Test fun supportedEmulatorHardwareDoesNotDependOnProductName() {
        for (hardware in listOf("ranchu", "goldfish")) {
            assertTrue(ModeTracePolicy.allowed("com.goreecloud.keyboard.qa", hardware))
        }
    }

    @Test fun nonEmulatorAndUnknownHardwareAreDenied() {
        for (hardware in listOf("", "qcom", "mtk", "unknown", "ranchu-extra")) {
            assertFalse(ModeTracePolicy.allowed("com.goreecloud.keyboard.qa", hardware))
        }
    }

    @Test fun otherOrMissingEditorsAreDenied() {
        for (pkg in listOf(null, "", "com.goreecloud.keyboard", "com.goreecloud.keyboard.qa.extra")) {
            assertFalse(ModeTracePolicy.allowed(pkg, "ranchu"))
        }
    }
}
