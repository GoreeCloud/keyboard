package com.goreecloud.keyboard.typing

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.goreecloud.keyboard.EditorPolicy
import com.goreecloud.keyboard.Layout
import java.util.Collections

/**
 * Main-thread-only, transient authorization gate for a future IME integration.
 * Never reads an editor, stores a source token, or changes an InputConnection.
 * A candidate is a one-use preview, NOT authorization to replace editor text.
 */
internal class SuggestionSession(private val engine: SuggestionEngine = SuggestionEngine()) {
    class Batch internal constructor(candidates: List<Suggestion>) {
        val candidates: List<Suggestion> = Collections.unmodifiableList(candidates.toList())
    }

    private var permitted = false
    private var pending: Batch? = null

    /** Every editor transition, including restart, must start a new authorization scope. */
    fun begin(inputType: Int, imeOptions: Int, userEnabled: Boolean = false, incognito: Boolean = false) {
        finish()
        permitted = allowsSuggestions(inputType, imeOptions, userEnabled, incognito)
    }

    /** Call on any text/selection mutation or abandoned preview. */
    fun invalidate() {
        pending = null
    }

    /** Call on focus loss, hide, privacy/settings changes, and service destruction. */
    fun finish() {
        permitted = false
        invalidate()
    }

    fun request(token: String): Batch? {
        invalidate()
        if (!permitted) return null
        val candidates = engine.suggest(token, allowed = true)
        if (candidates.isEmpty()) return null
        return Batch(candidates).also { pending = it }
    }

    /** Returns one current preview choice once. A separate editor transaction must revalidate
     * active editor identity, connection, selection and expected composing text before any change.
     */
    fun consume(batch: Batch, index: Int): Suggestion? {
        if (!permitted || pending !== batch) return null
        invalidate()
        return batch.candidates.getOrNull(index)
    }
}


/** Shared fail-closed metadata gate for composition ownership and suggestion requests. */
internal fun allowsSuggestions(inputType: Int, imeOptions: Int,
    userEnabled: Boolean = false, incognito: Boolean = false): Boolean {
    val policy = EditorPolicy.from(inputType, imeOptions)
    val variation = inputType and InputType.TYPE_MASK_VARIATION
    // Conservative allowlist: do not analyze addresses, usernames, filters, or unknown variations.
    val prose = variation in setOf(InputType.TYPE_TEXT_VARIATION_NORMAL,
        InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE, InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE)
    val editorOwnsSuggestions = inputType and
        (InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE) != 0
    return userEnabled && !incognito && policy.layout == Layout.TEXT &&
        !policy.privateField && prose && !editorOwnsSuggestions &&
        imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING == 0
}
