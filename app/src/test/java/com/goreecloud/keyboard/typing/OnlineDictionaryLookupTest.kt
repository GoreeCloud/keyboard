package com.goreecloud.keyboard.typing

import org.junit.Assert.*
import org.junit.Test

class OnlineDictionaryLookupTest {
    private var focused = true
    private val gate = OnlineDictionaryLookup { focused }
    private val wiki = OnlineDictionary.WIKTIONARY

    @Test fun defaultOffAndExplicitRequestAndConfirm() {
        assertNull(gate.request(wiki, "homelab", true))
        gate.setEnabled(true)
        assertNull(gate.request(wiki, "homelab"))
        val offer = requireNotNull(gate.request(wiki, "homelab", true))
        assertNull(gate.consume(offer, wiki, "homelab"))
        val next = requireNotNull(gate.request(wiki, "homelab", true))
        assertEquals("https://en.wiktionary.org/wiki/Special:Search?search=homelab",
            gate.consume(next, wiki, "homelab", true).toString())
        assertNull(gate.consume(next, wiki, "homelab", true))
    }

    @Test fun providerAndTermChangeInvalidateConfirmation() {
        gate.setEnabled(true)
        val a = requireNotNull(gate.request(wiki, "container", true))
        assertNull(gate.consume(a, OnlineDictionary.MDN, "container", true))
        val b = requireNotNull(gate.request(wiki, "container", true))
        assertNull(gate.consume(b, wiki, "hypervisor", true))
    }

    @Test fun staleOfferCannotConsumeCurrentOffer() {
        gate.setEnabled(true)
        val a = requireNotNull(gate.request(wiki, "old", true))
        val b = requireNotNull(gate.request(wiki, "new", true))
        assertNull(gate.consume(a, wiki, "old", true))
        assertNotNull(gate.consume(b, wiki, "new", true))
    }

    @Test fun focusLossAndDisableBlockTransmission() {
        gate.setEnabled(true)
        val a = requireNotNull(gate.request(wiki, "word", true))
        focused = false
        assertNull(gate.consume(a, wiki, "word", true))
        gate.setEnabled(true)
        assertFalse(gate.enabled)
        focused = true
        gate.setEnabled(true)
        val b = requireNotNull(gate.request(wiki, "word", true))
        gate.close()
        assertFalse(gate.enabled)
        assertNull(gate.consume(b, wiki, "word", true))
    }

    @Test fun shortMultilingualAndTechnicalTermsEncodedAsOneParameter() {
        for (provider in OnlineDictionary.entries) {
            for (term in listOf("C++", "C#", "café", "自宅サーバー", "virtual machine", "l’esprit")) {
                val url = requireNotNull(provider.destination(term))
                assertEquals("https", url.scheme)
                assertEquals(provider.host, url.host)
                assertEquals(provider.path, url.path)
                assertNull(url.fragment)
                assertNull(url.userInfo)
                assertEquals(-1, url.port)
                assertEquals(term, java.net.URLDecoder.decode(url.rawQuery.substringAfter('='), "UTF-8"))
                assertFalse(url.rawQuery.contains("&"))
            }
        }
    }

    @Test fun rejectsUrlsEmailControlOnlyNumericAndOversize() {
        for (term in listOf("", "   ", "123456", "https://example.org", "a@b", "a&redirect=x",
            "a?x=y", "a/b", "a\nb", "a\u202Eb", "x".repeat(65), "\uD800", "emoji🌿")) {
            assertNull(OnlineDictionaryLookup.validTerm(term))
            assertNull(wiki.destination(term))
        }
    }

    @Test fun oversizedEditClearsInputAndRevokesPreviouslyConfirmedTerm() {
        gate.setEnabled(true)
        val exact = "a".repeat(OnlineDictionaryLookup.MAX_TERM)
        val accepted = gate.editTerm(exact)
        assertEquals(exact, accepted.term)
        assertFalse(accepted.rejectedForLength)
        val old = requireNotNull(gate.request(wiki, accepted.term, true))
        val rejected = gate.editTerm(exact + "b")
        assertTrue(rejected.rejectedForLength)
        assertEquals("", rejected.term)
        assertNull(gate.consume(old, wiki, exact, true))
        assertNull(gate.request(wiki, rejected.term, true))
        assertFalse(accepted.toString().contains(exact))
        val corrected = gate.editTerm("container")
        assertFalse(corrected.rejectedForLength)
        val new = requireNotNull(gate.request(wiki, corrected.term, true))
        assertNotNull(gate.consume(new, wiki, corrected.term, true))
    }

    @Test fun supplementaryLetterIsNeverSplitAtUtf16Boundary() {
        val letter = "\uD801\uDC00"
        val exact = "a".repeat(62) + letter
        val accepted = gate.editTerm(exact)
        assertEquals(exact, accepted.term)
        assertEquals(exact, OnlineDictionaryLookup.validTerm(accepted.term))
        assertFalse(accepted.rejectedForLength)
        val rejected = gate.editTerm("a".repeat(63) + letter)
        assertTrue(rejected.rejectedForLength)
        assertEquals("", rejected.term)
    }

    @Test fun offerRedactedAndExplicitCancelRevokes() {
        gate.setEnabled(true)
        val a = requireNotNull(gate.request(wiki, "synthetic", true))
        assertFalse(a.toString().contains("synthetic"))
        gate.invalidate()
        assertNull(gate.consume(a, wiki, "synthetic", true))
    }
}
