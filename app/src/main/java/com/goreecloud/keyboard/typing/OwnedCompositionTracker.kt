package com.goreecloud.keyboard.typing

import android.view.inputmethod.InputConnection

/**
 * Main-thread-only tracker of explicitly authorized IME-owned composing writes.
 * No editor reads, persistence, network or text logging. Never infer ownership
 * from a range reported by an arbitrary editor alone.
 *
 * The future service must provide a valid generation/connection and authorization,
 * invalidate on every external edit or policy transition, and record only successful
 * setComposingText calls for the exact IME-owned word. Until a matching selection
 * callback acknowledges the write, the tracker exposes no target.
 */
internal class OwnedCompositionTracker {
    private class Pending(
        val target: CompositionTarget,
        val oldCursor: Int,
    )

    private var connection: InputConnection? = null
    private var generation = -1L
    private var lastRevision = -1L
    private var pending: Pending? = null
    private var acknowledged: CompositionTarget? = null

    fun begin(connection: InputConnection, generation: Long, authorized: Boolean = false) {
        finish()
        if (!authorized || generation < 0) return
        this.connection = connection
        this.generation = generation
    }

    /** Called only after a successful IME-owned composing write. Any prior target
     * is revoked even if the new write is malformed or cannot be acknowledged.
     * oldCursor is the last known collapsed selection before the write.
     */
    fun recordWrite(
        connection: InputConnection,
        composition: OwnedComposition,
        oldCursor: Int,
    ): Boolean {
        invalidate()
        if (this.connection !== connection || composition.editorGeneration != generation ||
            !composition.eligible() || oldCursor < composition.start ||
            oldCursor > composition.end || composition.editRevision <= lastRevision) return false
        lastRevision = composition.editRevision
        pending = Pending(CompositionTarget(connection, composition), oldCursor)
        return true
    }

    /** Exact callback metadata is necessary, not sufficient proof of editor contents.
     * An unexpected callback discards ownership instead of recovering guessed offsets.
     * Duplicate callbacks that leave an already acknowledged selection unchanged are
     * tolerated; all other changes invalidate it.
     */
    fun onSelection(
        connection: InputConnection,
        generation: Long,
        oldStart: Int,
        oldEnd: Int,
        newStart: Int,
        newEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        if (this.connection !== connection || this.generation != generation) {
            invalidate()
            return
        }
        val write = pending
        if (write != null) {
            pending = null
            val c = write.target.composition
            if (oldStart == write.oldCursor && oldEnd == write.oldCursor &&
                newStart == c.end && newEnd == c.end &&
                candidatesStart == c.start && candidatesEnd == c.end) {
                acknowledged = write.target
            } else {
                acknowledged = null
            }
            return
        }
        val c = acknowledged?.composition ?: return
        if (oldStart != c.end || oldEnd != c.end ||
            newStart != c.end || newEnd != c.end ||
            candidatesStart != c.start || candidatesEnd != c.end) {
            invalidate()
        }
    }

    fun target(connection: InputConnection, generation: Long): CompositionTarget? {
        if (this.connection !== connection || this.generation != generation) {
            invalidate()
            return null
        }
        return acknowledged
    }

    /** Does not reset revision: a stale write must not become current again. */
    fun invalidate() {
        pending = null
        acknowledged = null
    }

    fun finish() {
        invalidate()
        connection = null
        generation = -1
        lastRevision = -1
    }
}
