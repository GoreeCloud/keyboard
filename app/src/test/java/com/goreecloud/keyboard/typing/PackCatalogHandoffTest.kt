package com.goreecloud.keyboard.typing

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PackCatalogHandoffTest {
    @Test fun exactPublicFileDestinationsMatchApprovedCatalog() {
        for (edition in PackEdition.entries) {
            val url = PackCatalog.source(edition)
            assertEquals("https", url.scheme)
            assertEquals("github.com", url.host)
            assertEquals("/GoreeCloud/keyboard/blob/91d67300fd139c755f8782d4bfd05441301c965e/dictionary-packs/${edition.id}-1.gcdict", url.path)
            assertNull(url.query)
            assertNull(url.userInfo)
            assertNull(url.fragment)
            assertEquals(-1,url.port)
            val path = "dictionary-packs/${PackCatalog.fileName(edition)}"
            val pack = ApprovedDictionaryPack.verify(listOf(File(path), File("../$path")).first { it.isFile }.readBytes())
            assertEquals(edition,pack.edition)
            assertEquals(pack.words.size,PackCatalog.wordCount(edition))
        }
    }

    @Test fun explicitReviewAndConfirmationAreRequiredAndSingleUse() {
        val gate = PackCatalogHandoff { true }
        val e = PackEdition.NETWORKING
        assertNull(gate.review(e))
        val denied = requireNotNull(gate.review(e,true))
        assertNull(gate.consume(denied))
        val offer = requireNotNull(gate.review(e,true))
        assertEquals(PackCatalog.source(e),gate.consume(offer,true))
        assertNull(gate.consume(offer,true))
    }

    @Test fun focusLossAndClearRevokeAndStaleOfferDoesNotConsumeNewerOffer() {
        var allowed = true
        val gate = PackCatalogHandoff { allowed }
        val e = PackEdition.NETWORKING
        val first = requireNotNull(gate.review(e,true))
        val second = requireNotNull(gate.review(PackEdition.CYBERSECURITY,true))
        assertNull(gate.consume(first,true))
        assertEquals(PackCatalog.source(PackEdition.CYBERSECURITY),gate.consume(second,true))
        val revoked = requireNotNull(gate.review(e,true))
        allowed = false
        assertNull(gate.consume(revoked,true))
        assertNull(gate.review(e,true))
        allowed = true
        val cleared = requireNotNull(gate.review(e,true))
        gate.clear()
        assertNull(gate.consume(cleared,true))
    }
}
