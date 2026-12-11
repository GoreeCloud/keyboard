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

    @Test fun offerRedactedAndExplicitCancelRevokes() {
        gate.setEnabled(true)
        val a = requireNotNull(gate.request(wiki, "synthetic", true))
        assertFalse(a.toString().contains("synthetic"))
        gate.invalidate()
        assertNull(gate.consume(a, wiki, "synthetic", true))
    }
}
