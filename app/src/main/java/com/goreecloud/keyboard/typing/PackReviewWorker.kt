package com.goreecloud.keyboard.typing

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** One process-wide provider read. Abandonment revokes delivery, not the provider's
 * I/O. Never release the slot until the actual worker exits. No Activity reference
 * may be captured by a reader; use only application-scoped resolver and selected URI.
 */
internal class PackReviewWorker {
    sealed interface Outcome {
        data object Pending : Outcome
        data object Abandoned : Outcome
        data object Rejected : Outcome
        data object Expired : Outcome
        class Verified(val pack: ApprovedDictionaryPack) : Outcome
    }
    class Ticket internal constructor(private val clock: () -> Long = System::nanoTime) {
        private val started = clock()
        private val result = AtomicReference<Outcome>(Outcome.Pending)
        private fun expired() = clock() - started >= REVIEW_WAIT_MS * 1_000_000L

        // Deadline belongs to the ticket, not to a particular UI composition.
        // A late provider result must not win a delayed polling race.
        fun outcome(): Outcome {
            while (true) {
                val current = result.get()
                if (!expired() || (current !== Outcome.Pending && current !is Outcome.Verified)) return current
                if (result.compareAndSet(current, Outcome.Expired)) return Outcome.Expired
            }
        }
        fun abandon() { result.set(Outcome.Abandoned) }
        internal fun finish(value: Outcome) {
            result.compareAndSet(Outcome.Pending, if (expired()) Outcome.Expired else value)
        }
    }
    private val busy = AtomicBoolean(false)
    fun isBusy(): Boolean = busy.get()

    fun start(read: () -> ByteArray): Ticket? {
        if (!busy.compareAndSet(false, true)) return null
        val ticket = Ticket()
        try {
            Thread({
                try {
                    val pack = ApprovedDictionaryPack.verify(read())
                    ticket.finish(Outcome.Verified(pack))
                } catch (_: Exception) {
                    ticket.finish(Outcome.Rejected)
                } finally {
                    // Also revoke delivery if the worker encountered an unrecoverable Error.
                    ticket.finish(Outcome.Rejected)
                    busy.set(false)
                }
            }, "dictionary-pack-review").apply { isDaemon = true }.start()
        } catch (_: RuntimeException) {
            busy.set(false)
            ticket.finish(Outcome.Rejected)
        }
        return ticket
    }
    companion object {
        val shared = PackReviewWorker()
        const val REVIEW_WAIT_MS = 10_000L
    }
}
