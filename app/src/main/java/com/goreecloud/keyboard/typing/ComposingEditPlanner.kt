package com.goreecloud.keyboard.typing

/**
 * Transient metadata for text composed by this IME, never surrounding editor text.
 * The integration must obtain these values from the active, verified composing session.
 * Not a logging type: the token is deliberately excluded from toString().
 */
internal class OwnedComposition(
    val editorGeneration: Long,
    val editRevision: Long,
    val start: Int,
    val end: Int,
    val selectionStart: Int,
    val selectionEnd: Int,
    val token: String,
) {
    internal fun eligible(): Boolean =
        editorGeneration >= 0 && editRevision >= 0 && start >= 0 && end >= start &&
            selectionStart == end && selectionEnd == end &&
            token.length in 1..SuggestionEngine.MAX_TOKEN &&
            end - start == token.length && token.all { it in 'a'..'z' || it in 'A'..'Z' }

    internal fun matches(other: OwnedComposition): Boolean =
        editorGeneration == other.editorGeneration && editRevision == other.editRevision &&
            start == other.start && end == other.end &&
            selectionStart == other.selectionStart && selectionEnd == other.selectionEnd &&
            token == other.token

    override fun toString() = "OwnedComposition(redacted)"
}

/**
 * Pure, single-use transaction planner. Main-thread only; no InputConnection,
 * editor reads, persistence, logs, network, or automatic text replacement.
 * All snapshots must describe the IME's own verified composing span.
 */
internal class ComposingEditPlanner(
    private val session: SuggestionSession = SuggestionSession(),
) {
    internal class Preview internal constructor(
        internal val batch: SuggestionSession.Batch,
    ) {
        val candidates: List<Suggestion> get() = batch.candidates
    }

    /** Proposed operation, not a command; a real editor adapter must revalidate
     * identity, revision, composing span and cursor immediately before applying.
     * Never apply using deleteSurroundingText on arbitrary surrounding content.
     */
    internal class Replacement internal constructor(
        val editorGeneration: Long,
        val editRevision: Long,
        val composingStart: Int,
        val composingEnd: Int,
        val replacement: String,
    ) {
        override fun toString() = "Replacement(redacted)"
    }

    private var pending: Preview? = null
    private var expected: OwnedComposition? = null

    fun begin(inputType: Int, imeOptions: Int, userEnabled: Boolean = false, incognito: Boolean = false) {
        clear()
        session.begin(inputType, imeOptions, userEnabled, incognito)
    }

    fun clear() {
        pending = null
        expected = null
        session.invalidate()
    }

    fun finish() {
        clear()
        session.finish()
    }

    fun preview(composition: OwnedComposition): Preview? {
        clear()
        if (!composition.eligible()) return null
        val batch = session.request(composition.token) ?: return null
        return Preview(batch).also {
            expected = composition
            pending = it
        }
    }

    /** A tap accepts only the active preview and exact current composition.
     * A mismatched editor, cursor, range, revision or token revokes the preview.
     * An unrelated stale tap cannot select or modify the current preview.
     */
    fun select(preview: Preview, index: Int, current: OwnedComposition): Replacement? {
        if (pending !== preview) return null
        val original = expected
        pending = null
        expected = null
        if (original == null || !current.eligible() || !original.matches(current)) {
            session.invalidate()
            return null
        }
        val suggestion = session.consume(preview.batch, index) ?: return null
        if (suggestion.word == current.token ||
            suggestion.word.length !in 1..SuggestionEngine.MAX_TOKEN ||
            !suggestion.word.all { it in 'a'..'z' || it in 'A'..'Z' }) return null
        return Replacement(current.editorGeneration, current.editRevision,
            current.start, current.end, suggestion.word)
    }
}
