package com.goreecloud.keyboard.typing

import java.net.URI
import java.net.URLEncoder

/** Fixed public HTTPS destinations. No network client, response ingestion or history. */
internal enum class OnlineDictionary(val label: String, val host: String, val path: String, val parameter: String) {
    WIKTIONARY("Wiktionary — words and meanings", "en.wiktionary.org", "/wiki/Special:Search", "search"),
    CAMBRIDGE("Cambridge Dictionary — English", "dictionary.cambridge.org", "/search/english/direct/", "q"),
    WIKIPEDIA("Wikipedia — topics and homelabbing", "en.wikipedia.org", "/wiki/Special:Search", "search"),
    MDN("MDN — web technology reference", "developer.mozilla.org", "/en-US/search", "q");

    fun destination(term: String): URI? {
        if (OnlineDictionaryLookup.validTerm(term) != term) return null
        val encoded = URLEncoder.encode(term, "UTF-8")
        return URI.create("https://$host$path?$parameter=$encoded")
    }
}

/** Main-thread, session-only, single-use confirmation. Caller must clear on pause
 * or focus loss; never supplies words from an arbitrary editor or clipboard.
 */
internal class OnlineDictionaryLookup(private val foreground: () -> Boolean) {
    var enabled = false
        private set
    private var pending: Offer? = null
    class Offer internal constructor(val provider: OnlineDictionary, val term: String) {
        override fun toString() = "OnlineDictionaryLookup.Offer(redacted)"
    }

    class TermDraft internal constructor(val term: String, val rejectedForLength: Boolean) {
        override fun toString() = "OnlineDictionaryLookup.TermDraft(redacted)"
    }

    /** Invalidate even a previously reviewed offer when the incoming edit is rejected.
     * Never retain an oversized input or silently turn it into a different query.
     */
    fun editTerm(input: String): TermDraft {
        invalidate()
        return if (input.length > MAX_TERM) TermDraft("", true) else TermDraft(input, false)
    }

    fun setEnabled(value: Boolean) {
        pending = null
        enabled = value && foreground()
    }

    fun request(provider: OnlineDictionary, term: String, explicit: Boolean = false): Offer? {
        pending = null
        if (!enabled || !foreground() || !explicit) return null
        val safe = validTerm(term) ?: return null
        return Offer(provider, safe).also { pending = it }
    }

    fun consume(offer: Offer, provider: OnlineDictionary, term: String, explicit: Boolean = false): URI? {
        if (pending !== offer) return null
        pending = null
        if (!enabled || !foreground() || !explicit || offer.provider != provider ||
            offer.term != validTerm(term)) return null
        return offer.provider.destination(offer.term)
    }

    fun invalidate() { pending = null }
    fun close() { setEnabled(false) }

    companion object {
        const val MAX_TERM = 64
        /** Deliberately a short term, not a URL, email address or arbitrary message. */
        fun validTerm(input: String): String? {
            if (input.length > MAX_TERM || input.any { it.isISOControl() }) return null
            val term = input.trim()
            if (term.isEmpty()) return null
            val cps = term.codePoints().toArray()
            if (!cps.any { Character.isLetter(it) }) return null
            if (!cps.all { c ->
                    Character.isLetterOrDigit(c) ||
                    Character.getType(c) in setOf(Character.NON_SPACING_MARK.toInt(),
                        Character.COMBINING_SPACING_MARK.toInt()) ||
                    c in intArrayOf(32, 39, 45, 43, 35, 0x2019)
                }) return null
            return term
        }
    }
}
