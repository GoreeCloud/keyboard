package com.goreecloud.keyboard.typing

/**
 * Main-thread, opt-in composing writer for future service integration.
 * Only ASCII letters explicitly supplied by the caller are retained, at most
 * one bounded word. No editor reads, guessed ranges, deletions, or retry.
 *
 * NOT_ATTEMPTED means no write IPC occurred; AWAITING_ACK means an editor
 * accepted the write but ownership is not established until its callback.
 * BUSY means the caller must retain the next input outside this component
 * or use a separately qualified lossless handoff. Never drop or replay input.
 * UNKNOWN means a write may have happened; do not retry or fall back to commitText.
 */
internal enum class WriteOutcome { NOT_ATTEMPTED, BUSY, AWAITING_ACK, UNKNOWN }

internal class NativeComposingWriter(
    private val currentScope: () -> SuggestionScope?,
    engine: SuggestionEngine = SuggestionEngine(),
) {
    private sealed interface State {
        object Unobserved : State
        class Idle(val cursor: Int) : State
        class Pending(val composition: OwnedComposition, val oldCursor: Int) : State
        class Acknowledged(val composition: OwnedComposition) : State
        class Ending(val cursor: Int) : State
        class Separating(val oldCursor: Int, val newCursor: Int) : State
        object InFlight : State
        object Blocked : State
    }

    private val coordinator = LiveSuggestionCoordinator(currentScope, engine)
    private var scope: SuggestionScope? = null
    private var state: State = State.Unobserved
    private var revision = 0L
    private var visible: ComposingEditPlanner.Preview? = null

    fun begin(origin: SuggestionScope, inputType: Int, imeOptions: Int,
        userEnabled: Boolean = false, incognito: Boolean = false): Boolean {
        finish()
        if (!coordinator.begin(origin, inputType, imeOptions, userEnabled, incognito)) return false
        scope = origin
        return true
    }

    private fun active(): SuggestionScope? {
        val origin = scope ?: return null
        if (currentScope()?.matches(origin) != true) {
            finish()
            return null
        }
        return origin
    }

    private fun block() {
        visible = null
        coordinator.invalidate()
        state = State.Blocked
    }

    /**
     * A collapsed cursor and explicit absence of a composing range establish an
     * idle position only. Never adopt an existing editor's composition.
     * Subsequent callbacks must acknowledge exactly the pending owned write.
     */
    fun onSelection(origin: SuggestionScope, oldStart: Int, oldEnd: Int,
        newStart: Int, newEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        val live = active() ?: return
        if (!live.matches(origin)) { block(); return }
        when (val before = state) {
            State.Unobserved, is State.Idle -> {
                if (newStart >= 0 && newStart == newEnd &&
                    candidatesStart == -1 && candidatesEnd == -1) {
                    state = State.Idle(newStart)
                } else block()
            }
            is State.Pending -> {
                val c = before.composition
                if (oldStart == before.oldCursor && oldEnd == before.oldCursor &&
                    newStart == c.end && newEnd == c.end &&
                    candidatesStart == c.start && candidatesEnd == c.end) {
                    coordinator.onSelection(origin, oldStart, oldEnd, newStart, newEnd,
                        candidatesStart, candidatesEnd)
                    state = State.Acknowledged(c)
                } else block()
            }
            is State.Acknowledged -> {
                val c = before.composition
                if (oldStart == c.end && oldEnd == c.end &&
                    newStart == c.end && newEnd == c.end &&
                    candidatesStart == c.start && candidatesEnd == c.end) {
                    coordinator.onSelection(origin, oldStart, oldEnd, newStart, newEnd,
                        candidatesStart, candidatesEnd)
                } else block()
            }
            is State.Ending -> {
                if (oldStart == before.cursor && oldEnd == before.cursor &&
                    newStart == before.cursor && newEnd == before.cursor &&
                    candidatesStart == -1 && candidatesEnd == -1) {
                    state = State.Idle(before.cursor)
                } else block()
            }
            is State.Separating -> {
                if (oldStart == before.oldCursor && oldEnd == before.oldCursor &&
                    newStart == before.newCursor && newEnd == before.newCursor &&
                    candidatesStart == -1 && candidatesEnd == -1) {
                    state = State.Idle(before.newCursor)
                } else block()
            }
            State.InFlight -> block() // Reentrant acknowledgement is ambiguous.
            State.Blocked -> Unit
        }
    }

    fun append(origin: SuggestionScope, letter: Char): WriteOutcome {
        val live = active() ?: return WriteOutcome.NOT_ATTEMPTED
        if (!live.matches(origin)) return WriteOutcome.NOT_ATTEMPTED
        if (letter !in 'a'..'z' && letter !in 'A'..'Z') return WriteOutcome.NOT_ATTEMPTED
        val before = state
        val start: Int
        val oldCursor: Int
        val token: String
        when (before) {
            is State.Idle -> {
                start = before.cursor
                oldCursor = before.cursor
                token = letter.toString()
            }
            is State.Acknowledged -> {
                val c = before.composition
                if (c.token.length >= SuggestionEngine.MAX_TOKEN) return WriteOutcome.NOT_ATTEMPTED
                start = c.start
                oldCursor = c.end
                token = c.token + letter
            }
            is State.Pending, is State.Ending, is State.Separating, State.InFlight -> return WriteOutcome.BUSY
            else -> return WriteOutcome.NOT_ATTEMPTED
        }
        if (start > Int.MAX_VALUE - token.length || revision == Long.MAX_VALUE)
            return WriteOutcome.NOT_ATTEMPTED
        val end = start + token.length
        val receipt = OwnedComposition(origin.generation, ++revision, start, end, end, end, token)
        visible = null
        coordinator.invalidate()
        state = State.InFlight
        val accepted = try {
            live.connection.setComposingText(token, 1)
        } catch (_: RuntimeException) {
            false
        }
        // A reentrant callback or scope change may have invalidated this operation.
        if (active()?.matches(live) != true) return WriteOutcome.UNKNOWN
        if (!accepted || state !== State.InFlight ||
            !coordinator.recordWrite(live, receipt, oldCursor)) {
            block()
            return WriteOutcome.UNKNOWN
        }
        state = State.Pending(receipt, oldCursor)
        return WriteOutcome.AWAITING_ACK
    }

    /**
     * End only an acknowledged owned span, preserving the exact text already
     * inserted. No commitText, deletion, or delimiter insertion. Wait for a
     * matching no-composition callback before admitting another word.
     */
    fun endWord(origin: SuggestionScope): WriteOutcome {
        val live = active() ?: return WriteOutcome.NOT_ATTEMPTED
        if (!live.matches(origin)) return WriteOutcome.NOT_ATTEMPTED
        val before = state
        if (before is State.Pending || before is State.Ending || before is State.Separating || before === State.InFlight)
            return WriteOutcome.BUSY
        if (before !is State.Acknowledged) return WriteOutcome.NOT_ATTEMPTED
        visible = null
        coordinator.invalidate()
        state = State.InFlight
        val accepted = try {
            live.connection.finishComposingText()
        } catch (_: RuntimeException) { false }
        if (active()?.matches(live) != true) return WriteOutcome.UNKNOWN
        if (!accepted || state !== State.InFlight) {
            block()
            return WriteOutcome.UNKNOWN
        }
        state = State.Ending(before.composition.end)
        return WriteOutcome.AWAITING_ACK
    }

    /** Insert one explicit delimiter only at an observed idle cursor.
     * An owned word must be finished and acknowledged first. No fallback,
     * automatic correction, or implicit delimiter after a candidate selection.
     */
    fun delimiter(origin: SuggestionScope, value: Char): WriteOutcome {
        val live = active() ?: return WriteOutcome.NOT_ATTEMPTED
        if (!live.matches(origin) || !supportsDelimiter(value)) return WriteOutcome.NOT_ATTEMPTED
        val before = state
        if (before is State.Pending || before is State.Ending ||
            before is State.Separating || before === State.InFlight) return WriteOutcome.BUSY
        if (before !is State.Idle || before.cursor == Int.MAX_VALUE) return WriteOutcome.NOT_ATTEMPTED
        visible = null
        coordinator.invalidate()
        state = State.InFlight
        val accepted = try {
            live.connection.commitText(value.toString(), 1)
        } catch (_: RuntimeException) { false }
        if (active()?.matches(live) != true) return WriteOutcome.UNKNOWN
        if (!accepted || state !== State.InFlight) {
            block()
            return WriteOutcome.UNKNOWN
        }
        state = State.Separating(before.cursor, before.cursor + 1)
        return WriteOutcome.AWAITING_ACK
    }

    /** No composition or pending operation remains in this known active scope. */
    fun idle(origin: SuggestionScope): Boolean =
        active()?.matches(origin) == true && state is State.Idle

    fun acknowledged(origin: SuggestionScope): CompositionTarget? {
        val live = active() ?: return null
        val owned = (state as? State.Acknowledged)?.composition ?: return null
        if (!live.matches(origin)) return null
        return coordinator.acknowledged(live)?.takeIf { it.composition.matches(owned) }
    }

    fun preview(): ComposingEditPlanner.Preview? {
        visible = null
        if (active() == null || state !is State.Acknowledged) return null
        return coordinator.preview().also { visible = it }
    }

    fun select(preview: ComposingEditPlanner.Preview, index: Int): CommitResult {
        val live = active() ?: return CommitResult.STALE_OR_DENIED
        if (state !is State.Acknowledged || visible !== preview) return CommitResult.STALE_OR_DENIED
        visible = null
        state = State.InFlight
        val result = coordinator.select(preview, index)
        // Even a denied attempt revokes this writer's ownership. No guessing
        // about the remote composing state; a new editor generation is required.
        if (active()?.matches(live) == true) block()
        return result
    }

    /** Before unrelated input or policy/lifecycle changes, revoke all ownership.
     * Does not finish a remote composing span or perform a fallback edit.
     */
    fun invalidate() = block()

    fun finish() {
        scope = null
        visible = null
        coordinator.finish()
        state = State.Unobserved
        revision = 0
    }
}

internal fun supportsDelimiter(value: Char): Boolean = value in " ,.!?;:"
