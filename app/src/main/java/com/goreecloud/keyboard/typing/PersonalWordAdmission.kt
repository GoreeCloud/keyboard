package com.goreecloud.keyboard.typing

/** Single-use explicit permission to save an acknowledged IME-owned token.
 * Main-thread only. Provider must return null for revoked consent, private
 * editors, pending input, stale selection, and all lifecycle transitions.
 * No editor reads, editor mutation, implicit learning, or replay.
 */
internal class PersonalWordAdmission(
    private val currentTarget: () -> CompositionTarget?,
    private val persist: (String) -> Boolean,
) {
    enum class Result { SAVED, STALE_OR_DENIED, NOT_SAVED_OR_UNKNOWN }

    class Offer internal constructor(internal val target: CompositionTarget, val word: String) {
        override fun toString() = "PersonalWordAdmission.Offer(redacted)"
    }

    private var pending: Offer? = null
    private var attemptedGeneration = -1L
    private var attemptedRevision = -1L

    private fun fresh(c: OwnedComposition): Boolean = c.editorGeneration > attemptedGeneration ||
        (c.editorGeneration == attemptedGeneration && c.editRevision > attemptedRevision)

    fun request(explicit: Boolean = false): Offer? {
        clear()
        if (!explicit) return null
        val target = currentTarget() ?: return null
        val c = target.composition
        if (!c.eligible() || !fresh(c)) return null
        val word = DictionaryCatalog.normalize(c.token) ?: return null
        return Offer(target, word).also { pending = it }
    }

    fun confirm(offer: Offer, explicit: Boolean = false): Result {
        if (pending !== offer) return Result.STALE_OR_DENIED
        clear()
        if (!explicit) return Result.STALE_OR_DENIED
        val current = currentTarget() ?: return Result.STALE_OR_DENIED
        if (!offer.target.matches(current) || !current.composition.eligible() ||
            !fresh(current.composition) || DictionaryCatalog.normalize(current.composition.token) != offer.word)
            return Result.STALE_OR_DENIED
        // Consume the revision before durable storage; no retry after uncertainty.
        attemptedGeneration = current.composition.editorGeneration
        attemptedRevision = current.composition.editRevision
        return try {
            if (persist(offer.word)) Result.SAVED else Result.NOT_SAVED_OR_UNKNOWN
        } catch (_: Exception) { Result.NOT_SAVED_OR_UNKNOWN }
    }

    fun clear() { pending = null }
}
