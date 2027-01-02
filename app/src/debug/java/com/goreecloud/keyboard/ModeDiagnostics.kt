package com.goreecloud.keyboard

import android.os.Build
import android.util.Log
import android.view.inputmethod.EditorInfo

/** Debug builds only. Restricted to the dedicated synthetic editor on emulator builds. */
internal object ModeDiagnostics {
    private var remaining = 64
    private var lastRenderedGeneration = -1L
    private var lastRenderedMode: KeyboardMode? = null
    fun allowed(info: EditorInfo?): Boolean =
        ModeTracePolicy.allowed(info?.packageName, Build.HARDWARE)

    fun event(allowed: Boolean, trace: ModeTrace, generation: Long, mode: KeyboardMode) {
        if (!allowed || remaining <= 0) return
        if (trace == ModeTrace.RENDER) {
            if (generation == lastRenderedGeneration && mode == lastRenderedMode) return
            lastRenderedGeneration = generation
            lastRenderedMode = mode
        }
        remaining--
        Log.d("GCKeyboardModeQA", "event=${trace.name} generation=$generation symbols=${mode.symbols} case=${mode.letterCase.name}")
    }
}
