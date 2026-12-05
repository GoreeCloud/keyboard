package com.goreecloud.keyboard.typing

import android.view.inputmethod.InputConnection

/** A snapshot supplied by the future IME-owned composition tracker on its main thread.
 * Do not construct it from guessed offsets or arbitrary surrounding editor text.
 */
internal class CompositionTarget(
    val connection: InputConnection,
    val composition: OwnedComposition,
) {
    fun matches(other: CompositionTarget): Boolean =
        connection === other.connection && composition.matches(other.composition)

    override fun toString() = "CompositionTarget(redacted)"
}

internal enum class CommitResult {
    APPLIED, STALE_OR_DENIED, EDITOR_REJECTED_OR_UNKNOWN
}

/**
 * A candidate native InputConnection adapter. Deliberately not wired into KeyboardService.
 * Call exclusively on the IME main thread. The provider must return null unless its
 * current, acknowledged, IME-owned composition and authorization are valid.
 * Android has no cross-process compare-and-swap for editor text: a successful return
 * is an acknowledgement, not proof of an atomic edit against arbitrary external editors.
 */
internal class SuggestionCommitAdapter(
    private val currentTarget: () -> CompositionTarget?,
    private val planner: ComposingEditPlanner = ComposingEditPlanner(),
) {
    private var pending: ComposingEditPlanner.Preview? = null
    private var expected: CompositionTarget? = null

    // Keep only monotonic metadata, never a token or editor connection. An attempted
    // IPC may have applied even if the editor returned false or threw. Do not offer
    // that composition (or an older one) again, even after clear/begin/finish.
    // The service must use increasing editor generations for this adapter's lifetime.
    private var attemptedGeneration = -1L
    private var attemptedRevision = -1L

    private fun newerThanAttempt(c: OwnedComposition): Boolean =
        c.editorGeneration > attemptedGeneration ||
            (c.editorGeneration == attemptedGeneration && c.editRevision > attemptedRevision)

    fun begin(inputType: Int, imeOptions: Int, userEnabled: Boolean = false, incognito: Boolean = false) {
        clear()
        planner.begin(inputType, imeOptions, userEnabled, incognito)
    }

    fun clear() {
        pending = null
        expected = null
        planner.clear()
    }

    fun finish() {
        clear()
        planner.finish()
    }

    fun preview(): ComposingEditPlanner.Preview? {
        clear()
        val target = currentTarget() ?: return null
        if (!newerThanAttempt(target.composition)) return null
        val preview = planner.preview(target.composition) ?: return null
        expected = target
        pending = preview
        return preview
    }

    /** Consume the active preview once and commit only an existing composing span.
     * No setSelection, setComposingRegion, deleteSurroundingText, surrounding reads,
     * fallback key events or retry. Caller's tracker must invalidate on every editor,
     * connection, selection, composition, privacy or text mutation.
     */
    fun select(preview: ComposingEditPlanner.Preview, index: Int): CommitResult {
        if (pending !== preview) return CommitResult.STALE_OR_DENIED
        val original = expected
        val current = currentTarget()
        pending = null
        expected = null
        if (original == null || current == null || !original.matches(current)) {
            planner.clear()
            return CommitResult.STALE_OR_DENIED
        }
        val proposal = planner.select(preview, index, current.composition)
            ?: return CommitResult.STALE_OR_DENIED
        // Recheck the identity and acknowledged composing span immediately before IPC.
        val latest = currentTarget()
        if (latest == null || !current.matches(latest) || !latest.composition.eligible() ||
            !newerThanAttempt(latest.composition)) {
            return CommitResult.STALE_OR_DENIED
        }
        // Burn the revision before IPC, including unknown or rejected outcomes.
        attemptedGeneration = latest.composition.editorGeneration
        attemptedRevision = latest.composition.editRevision
        return try {
            if (latest.connection.commitText(proposal.replacement, 1)) CommitResult.APPLIED
            else CommitResult.EDITOR_REJECTED_OR_UNKNOWN
        } catch (_: RuntimeException) {
            // Do not retry: a remote editor might have applied an edit before reporting failure.
            CommitResult.EDITOR_REJECTED_OR_UNKNOWN
        }
    }
}
