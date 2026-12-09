package com.goreecloud.keyboard

import android.os.Build
import android.util.Log
import android.view.inputmethod.EditorInfo

/** Debug builds only. Restricted to the dedicated synthetic editor on emulator builds. */
internal object ModeDiagnostics {
    private var remaining = 64
    fun allowed(info: EditorInfo?): Boolean =
        info?.packageName == "com.goreecloud.keyboard.qa" &&
            (Build.FINGERPRINT.startsWith("generic") || Build.PRODUCT.startsWith("sdk_gphone"))

    fun event(allowed: Boolean, trace: ModeTrace, generation: Long, mode: KeyboardMode) {
        if (!allowed || remaining <= 0) return
        remaining--
        Log.d("GCKeyboardModeQA", "event=${trace.name} generation=$generation symbols=${mode.symbols} case=${mode.letterCase.name}")
    }
}
