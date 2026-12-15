package com.goreecloud.keyboard.typing

import android.view.inputmethod.InputConnection

/** Current service scope, supplied by a main-thread provider, not inferred from editor text. */
internal class SuggestionScope(val connection: InputConnection, val generation: Long) {
    fun matches(other: SuggestionScope): Boolean =
        connection === other.connection && generation == other.generation
    override fun toString() = "SuggestionScope(redacted)"
}

/**
 * Integration boundary for a future live suggestion strip. Main-thread only.
 * Requires an explicitly authorized current editor and an acknowledged IME-owned
 * composing write. Never starts a composing span, reads editor contents, or
 * retries an ambiguous mutation. Caller must invalidate before every other edit.
 */
internal class LiveSuggestionCoordinator(
    private val currentScope: () -> SuggestionScope?,
    engine: SuggestionEngine = SuggestionEngine(),
) {
    private val tracker = OwnedCompositionTracker()
    private var scope: SuggestionScope? = null
    private var lastGeneration = -1L
    private var visible: ComposingEditPlanner.Preview? = null
    private val adapter = SuggestionCommitAdapter(
        currentTarget = { activeScope()?.let { tracker.target(it.connection, it.generation) } },
        planner = ComposingEditPlanner(SuggestionSession(engine)),
    )

    fun begin(candidate: SuggestionScope, inputType: Int, imeOptions: Int,
        userEnabled: Boolean = false, incognito: Boolean = false): Boolean {
        finish()
        if (candidate.generation <= lastGeneration) return false
        lastGeneration = candidate.generation
        if (!allowsSuggestions(inputType, imeOptions, userEnabled, incognito) ||
            currentScope()?.matches(candidate) != true) return false
        scope = candidate
        tracker.begin(candidate.connection, candidate.generation, authorized = true)
        adapter.begin(inputType, imeOptions, userEnabled, incognito)
        return true
    }

    private fun activeScope(): SuggestionScope? {
        val expected = scope ?: return null
        if (currentScope()?.matches(expected) != true) {
            finish()
            return null
        }
        return expected
    }

    /** An acknowledgement receipt, not a request to create or guess a composition.
     * The service supplies this only after a successful setComposingText IPC.
     */
    fun recordWrite(origin: SuggestionScope, composition: OwnedComposition, oldCursor: Int): Boolean {
        val current = activeScope() ?: return false
        if (!current.matches(origin)) return false
        invalidate()
        return tracker.recordWrite(current.connection, composition, oldCursor)
    }

    fun onSelection(origin: SuggestionScope, oldStart: Int, oldEnd: Int, newStart: Int,
        newEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        val current = activeScope() ?: return
        if (!current.matches(origin)) {
            invalidate()
            return
        }
        tracker.onSelection(current.connection, current.generation, oldStart, oldEnd,
            newStart, newEnd, candidatesStart, candidatesEnd)
        if (tracker.target(current.connection, current.generation) == null) {
            visible = null
            adapter.clear()
        }
    }

    /** Only a current acknowledged owned composition, never a guessed token. */
    fun acknowledged(origin: SuggestionScope): CompositionTarget? {
        val live = activeScope() ?: return null
        if (!live.matches(origin)) return null
        return tracker.target(live.connection, live.generation)
    }

    fun preview(): ComposingEditPlanner.Preview? {
        visible = null
        if (activeScope() == null) return null
        return adapter.preview().also { visible = it }
    }

    fun select(preview: ComposingEditPlanner.Preview, index: Int): CommitResult {
        if (visible !== preview || activeScope() == null) return CommitResult.STALE_OR_DENIED
        visible = null
        return try {
            adapter.select(preview, index)
        } finally {
            // An attempted selection consumes ownership even if IPC is ambiguous.
            invalidate()
        }
    }

    fun invalidate() {
        visible = null
        adapter.clear()
        tracker.invalidate()
    }

    fun finish() {
        scope = null
        visible = null
        adapter.finish()
        tracker.finish()
    }
}
