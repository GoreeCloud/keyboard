package com.goreecloud.keyboard

/** Ephemeral layout/case state. No editor reads, timing history, persistence or IPC. */
internal enum class LetterCase { LOWER, SHIFT, CAPS_LOCK }

internal data class KeyboardMode(
    val symbols: Boolean = false,
    val letterCase: LetterCase = LetterCase.LOWER
) {
    val uppercase: Boolean get() = !symbols && letterCase != LetterCase.LOWER
    val shiftLabel: String get() = when (letterCase) {
        LetterCase.LOWER -> "Shift"
        LetterCase.SHIFT -> "Shift on"
        LetterCase.CAPS_LOCK -> "Caps lock on"
    }

    fun toggleShift(): KeyboardMode = if (symbols) this else copy(
        letterCase = if (letterCase == LetterCase.LOWER) LetterCase.SHIFT else LetterCase.LOWER
    )

    fun toggleCapsLock(): KeyboardMode = if (symbols) this else copy(
        letterCase = if (letterCase == LetterCase.CAPS_LOCK) LetterCase.LOWER else LetterCase.CAPS_LOCK
    )

    // Symbol transitions clear uppercase state, including Caps Lock.
    fun toggleSymbols(): KeyboardMode = KeyboardMode(symbols = !symbols)
    fun character(c: Char): String = (if (uppercase) c.uppercaseChar() else c).toString()
    fun afterCharacter(): KeyboardMode =
        if (!symbols && letterCase == LetterCase.SHIFT) copy(letterCase = LetterCase.LOWER) else this
}

/** Only explicit mode actions count; automatic case resets and ordinary typing never do. */
internal enum class ExplicitModeAction { SYMBOLS, CAPS_LOCK }
internal data class ModeTransition(val mode: KeyboardMode, val usage: UsageFeature?)
internal fun KeyboardMode.transition(action: ExplicitModeAction): ModeTransition {
    val next = when (action) {
        ExplicitModeAction.SYMBOLS -> toggleSymbols()
        ExplicitModeAction.CAPS_LOCK -> toggleCapsLock()
    }
    val feature = if (next == this) null else when (action) {
        ExplicitModeAction.SYMBOLS -> UsageFeature.LAYOUT_SWITCH
        ExplicitModeAction.CAPS_LOCK -> UsageFeature.CAPS_LOCK_CHANGE
    }
    return ModeTransition(next, feature)
}
