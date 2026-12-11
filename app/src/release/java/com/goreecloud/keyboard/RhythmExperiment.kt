package com.goreecloud.keyboard

import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.Composable
import com.goreecloud.keyboard.typing.SuggestionScope

/** No experimental input panel in release builds. */
@Suppress("UNUSED_PARAMETER")
internal class RhythmExperiment(context: android.content.Context, current: () -> SuggestionScope?) {
    val eligible = false
    fun configure(info: EditorInfo?, generation: Long) = Unit
    fun stop() = Unit
    fun selection(oldStart: Int, oldEnd: Int, newStart: Int, newEnd: Int,
        candidatesStart: Int, candidatesEnd: Int) = Unit
    @Composable fun Panel(expected: Long, onHide: () -> Unit) = Unit
}
