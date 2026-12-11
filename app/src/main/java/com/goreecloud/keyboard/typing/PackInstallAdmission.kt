package com.goreecloud.keyboard.typing

/** Main-thread only. Review and install are distinct explicit actions.
 * A consumed offer cannot be retried after a failed or uncertain write.
 */
internal class PackInstallAdmission(
    private val allowed: () -> Boolean,
    private val install: (ApprovedDictionaryPack) -> List<ApprovedDictionaryPack>,
) {
    class Offer internal constructor(val pack: ApprovedDictionaryPack) {
        override fun toString() = "PackInstallAdmission.Offer(${pack.edition.id})"
    }

    sealed interface Result {
        data object Denied : Result
        data object Unverified : Result
        class Saved(val packs: List<ApprovedDictionaryPack>) : Result
    }

    private var pending: Offer? = null

    fun review(pack: ApprovedDictionaryPack, explicit: Boolean = false): Offer? {
        clear()
        if (!explicit || !allowed()) return null
        return Offer(pack).also { pending = it }
    }

    fun confirm(offer: Offer, explicit: Boolean = false): Result {
        if (pending !== offer) return Result.Denied
        clear()
        if (!explicit || !allowed()) return Result.Denied
        return try {
            val result = install(offer.pack)
            if (result.any { it.edition == offer.pack.edition }) Result.Saved(result.toList())
            else Result.Unverified
        } catch (_: Exception) { Result.Unverified }
    }

    fun clear() { pending = null }
}
