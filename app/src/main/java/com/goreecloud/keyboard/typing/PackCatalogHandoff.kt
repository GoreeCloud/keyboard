package com.goreecloud.keyboard.typing

import java.net.URI

/** Only first-party, exact-revision public file pages. No user terms in URLs.
 * Browser downloads are separate from verified installation.
 */
internal object PackCatalog {
    const val SOURCE_REVISION = "91d67300fd139c755f8782d4bfd05441301c965e"
    const val HOST = "github.com"
    fun fileName(edition: PackEdition) = "${edition.id}-${edition.version}.gcdict"
    fun wordCount(edition: PackEdition) = when (edition) {
        PackEdition.NETWORKING -> 38
        PackEdition.CYBERSECURITY -> 41
    }
    fun source(edition: PackEdition): URI =
        URI.create("https://$HOST/GoreeCloud/keyboard/blob/$SOURCE_REVISION/dictionary-packs/${fileName(edition)}")
}

/** Main-thread one-use foreground admission for external browser handoff. */
internal class PackCatalogHandoff(private val allowed: () -> Boolean) {
    class Offer internal constructor(val edition: PackEdition)
    private var pending: Offer? = null
    fun review(edition: PackEdition, explicit: Boolean = false): Offer? {
        clear()
        if (!explicit || !allowed()) return null
        return Offer(edition).also { pending = it }
    }
    fun consume(offer: Offer, explicit: Boolean = false): URI? {
        if (pending !== offer) return null
        clear()
        if (!explicit || !allowed()) return null
        return PackCatalog.source(offer.edition)
    }
    fun clear() { pending = null }
}
