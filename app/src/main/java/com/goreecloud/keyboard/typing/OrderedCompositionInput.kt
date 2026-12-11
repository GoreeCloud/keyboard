package com.goreecloud.keyboard.typing

/** Bounded, transient input handoff. Caller must handle backpressure and
 * cancellation visibly; this is not a guarantee of lossless Android input. */
internal class OrderedCompositionInput(
    private val currentScope: () -> SuggestionScope?,
    engine: SuggestionEngine = SuggestionEngine(),
) {
    enum class Status { AWAITING_ACK, QUEUED, BACKPRESSURE, NOT_ATTEMPTED, UNKNOWN, CANCELLED }
    data class Result(val status: Status, val cancelled: Int = 0)
    data class Admission(val allowed: Boolean, val cancelled: Int)
    private sealed interface Command {
        class Letter(val value: Char) : Command {
            override fun toString() = "Letter(redacted)"
        }
        class Delimiter(val value: Char) : Command {
            override fun toString() = "Delimiter(redacted)"
        }
        object End : Command
    }

    private val writer = NativeComposingWriter(currentScope, engine)
    private val queue = ArrayDeque<Command>()
    private var scope: SuggestionScope? = null
    private var dispatching = false

    fun begin(origin: SuggestionScope, inputType: Int, imeOptions: Int,
        userEnabled: Boolean = false, incognito: Boolean = false): Admission {
        if (dispatching) return Admission(false, 0)
        val cancelled = finish()
        val allowed = writer.begin(origin, inputType, imeOptions, userEnabled, incognito)
        if (allowed) scope = origin
        return Admission(allowed, cancelled)
    }

    private fun current(origin: SuggestionScope): Boolean =
        scope?.matches(origin) == true && currentScope()?.matches(origin) == true

    fun letter(origin: SuggestionScope, value: Char): Result {
        if (dispatching) return Result(Status.BACKPRESSURE)
        if (value !in 'a'..'z' && value !in 'A'..'Z') {
            if (!current(origin)) return Result(Status.CANCELLED, finish())
            return Result(Status.NOT_ATTEMPTED)
        }
        return submit(origin, Command.Letter(value))
    }

    fun endWord(origin: SuggestionScope): Result = submit(origin, Command.End)

    fun delimiter(origin: SuggestionScope, value: Char): Result {
        if (dispatching) return Result(Status.BACKPRESSURE)
        if (!current(origin)) return Result(Status.CANCELLED, finish())
        if (!supportsDelimiter(value)) return Result(Status.NOT_ATTEMPTED)
        return submit(origin, Command.Delimiter(value))
    }

    private fun submit(origin: SuggestionScope, command: Command): Result {
        // Never accept an event during a reentrant native dispatch.
        if (dispatching) return Result(Status.BACKPRESSURE)
        if (!current(origin)) return Result(Status.CANCELLED, finish())
        if (queue.isNotEmpty()) return enqueue(command)
        return when (dispatch(origin, command)) {
            WriteOutcome.BUSY -> enqueue(command)
            WriteOutcome.AWAITING_ACK -> Result(Status.AWAITING_ACK)
            WriteOutcome.NOT_ATTEMPTED -> Result(Status.NOT_ATTEMPTED)
            WriteOutcome.UNKNOWN -> Result(Status.UNKNOWN, finish())
        }
    }

    private fun enqueue(command: Command): Result {
        if (queue.size == CAPACITY) return Result(Status.BACKPRESSURE)
        queue.addLast(command)
        return Result(Status.QUEUED)
    }

    private fun dispatch(origin: SuggestionScope, command: Command): WriteOutcome {
        dispatching = true
        return try {
            when (command) {
                is Command.Letter -> writer.append(origin, command.value)
                Command.End -> writer.endWord(origin)
                is Command.Delimiter -> writer.delimiter(origin, command.value)
            }
        } finally { dispatching = false }
    }

    /** Only an editor callback can drain the next queued command. Never
     * overtake the head, replay a dispatched command or process a batch blindly. */
    fun onSelection(origin: SuggestionScope, oldStart: Int, oldEnd: Int,
        newStart: Int, newEnd: Int, candidatesStart: Int, candidatesEnd: Int): Result? {
        if (dispatching) {
            writer.onSelection(origin, oldStart, oldEnd, newStart, newEnd, candidatesStart, candidatesEnd)
            return null
        }
        if (!current(origin)) return Result(Status.CANCELLED, finish())
        writer.onSelection(origin, oldStart, oldEnd, newStart, newEnd, candidatesStart, candidatesEnd)
        if (dispatching || queue.isEmpty()) return null
        val head = queue.removeFirst()
        val outcome = dispatch(origin, head)
        return when (outcome) {
            WriteOutcome.BUSY -> {
                if (!current(origin)) Result(Status.CANCELLED, 1 + finish())
                else { queue.addFirst(head); null }
            }
            WriteOutcome.AWAITING_ACK -> Result(Status.AWAITING_ACK)
            WriteOutcome.NOT_ATTEMPTED -> Result(Status.CANCELLED, 1 + finish())
            WriteOutcome.UNKNOWN -> Result(Status.UNKNOWN, finish())
        }
    }

    fun idle(origin: SuggestionScope): Boolean =
        current(origin) && queue.isEmpty() && !dispatching && writer.idle(origin)

    fun acknowledged(origin: SuggestionScope): CompositionTarget? {
        if (!current(origin) || queue.isNotEmpty() || dispatching) return null
        return writer.acknowledged(origin)
    }

    fun preview(origin: SuggestionScope): ComposingEditPlanner.Preview? {
        if (!current(origin) || queue.isNotEmpty() || dispatching) return null
        return writer.preview()
    }

    fun select(origin: SuggestionScope, preview: ComposingEditPlanner.Preview, index: Int): CommitResult {
        if (!current(origin) || queue.isNotEmpty() || dispatching) return CommitResult.STALE_OR_DENIED
        dispatching = true
        return try { writer.select(preview, index) } finally { dispatching = false }
    }

    /** Caller must report cancellation and never replay into a different editor. */
    fun finish(): Int {
        val cancelled = queue.size
        queue.clear()
        scope = null
        writer.finish()
        return cancelled
    }

    companion object { const val CAPACITY = 8 }
}
