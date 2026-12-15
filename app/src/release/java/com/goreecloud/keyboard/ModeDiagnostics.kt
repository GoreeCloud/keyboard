package com.goreecloud.keyboard

import android.view.inputmethod.EditorInfo

/** No release diagnostic output. */
@Suppress("UNUSED_PARAMETER")
internal object ModeDiagnostics {
    fun allowed(info: EditorInfo?): Boolean = false
    fun event(allowed: Boolean, trace: ModeTrace, generation: Long, mode: KeyboardMode) = Unit
}
