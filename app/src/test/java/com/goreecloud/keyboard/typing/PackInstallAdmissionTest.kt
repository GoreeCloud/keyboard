package com.goreecloud.keyboard.typing

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PackInstallAdmissionTest {
    private fun pack(edition: PackEdition = PackEdition.NETWORKING): ApprovedDictionaryPack {
        val name = "dictionary-packs/${edition.id}-1.gcdict"
        return ApprovedDictionaryPack.verify(listOf(File(name), File("../$name")).first { it.isFile }.readBytes())
    }

    @Test fun requiresExplicitReviewAndConfirmationAndConsumesOffer() {
        val pack = pack()
        var writes = 0
        val gate = PackInstallAdmission({ true }) { writes++; listOf(it) }
        assertNull(gate.review(pack))
        val a = requireNotNull(gate.review(pack, true))
        assertSame(PackInstallAdmission.Result.Denied, gate.confirm(a))
        assertEquals(0, writes)
        val b = requireNotNull(gate.review(pack, true))
        assertTrue(gate.confirm(b, true) is PackInstallAdmission.Result.Saved)
        assertSame(PackInstallAdmission.Result.Denied, gate.confirm(b, true))
        assertEquals(1, writes)
    }

    @Test fun staleOfferCannotConsumeNewReview() {
        val pack = pack()
        var writes = 0
        val gate = PackInstallAdmission({ true }) { writes++; listOf(it) }
        val a = requireNotNull(gate.review(pack, true))
        val b = requireNotNull(gate.review(pack(PackEdition.CYBERSECURITY), true))
        assertSame(PackInstallAdmission.Result.Denied, gate.confirm(a, true))
        assertTrue(gate.confirm(b, true) is PackInstallAdmission.Result.Saved)
        assertEquals(1, writes)
    }

    @Test fun focusLossOrCancellationDeniesInstall() {
        var allowed = true
        val gate = PackInstallAdmission({ allowed }) { error("Unauthorized install") }
        val a = requireNotNull(gate.review(pack(), true))
        allowed = false
        assertSame(PackInstallAdmission.Result.Denied, gate.confirm(a, true))
        assertNull(gate.review(pack(), true))
        allowed = true
        val b = requireNotNull(gate.review(pack(), true))
        gate.clear()
        assertSame(PackInstallAdmission.Result.Denied, gate.confirm(b, true))
    }

    @Test fun missingReadbackAndExceptionsConsumeOfferWithoutReplay() {
        for (throwing in listOf(false, true)) {
            var writes = 0
            val gate = PackInstallAdmission({ true }) {
                writes++
                if (throwing) throw java.io.IOException("synthetic")
                emptyList()
            }
            val offer = requireNotNull(gate.review(pack(), true))
            assertSame(PackInstallAdmission.Result.Unverified, gate.confirm(offer, true))
            assertSame(PackInstallAdmission.Result.Denied, gate.confirm(offer, true))
            assertEquals(1, writes)
        }
    }
}
