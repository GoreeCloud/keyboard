package com.goreecloud.keyboard.typing

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class PackReviewWorkerTest {
    private fun bytes(): ByteArray {
        val name = "dictionary-packs/networking-1.gcdict"
        return listOf(File(name), File("../$name")).first { it.isFile }.readBytes()
    }
    private fun awaitIdle(worker: PackReviewWorker) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
        while (worker.isBusy() && System.nanoTime() < deadline) Thread.sleep(5)
        assertFalse("Worker did not exit", worker.isBusy())
    }

    @Test fun abandonmentDoesNotReleaseBlockedProviderSlotOrDeliverLateBytes() {
        val worker = PackReviewWorker()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val data = bytes()
        val first = requireNotNull(worker.start {
            entered.countDown()
            check(release.await(3, TimeUnit.SECONDS))
            data
        })
        try {
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            assertSame(PackReviewWorker.Outcome.Pending, first.outcome())
            first.abandon()
            assertSame(PackReviewWorker.Outcome.Abandoned, first.outcome())
            assertTrue(worker.isBusy())
            assertNull(worker.start { error("Second reader must not start") })
        } finally { release.countDown() }
        awaitIdle(worker)
        assertSame(PackReviewWorker.Outcome.Abandoned, first.outcome())
        val next = requireNotNull(worker.start { data })
        awaitIdle(worker)
        assertEquals(PackEdition.NETWORKING, (next.outcome() as PackReviewWorker.Outcome.Verified).pack.edition)
    }

    @Test fun failuresReleaseSlotWithoutExposingProviderException() {
        val worker = PackReviewWorker()
        val failed = requireNotNull(worker.start { throw java.io.IOException("private provider data") })
        awaitIdle(worker)
        assertSame(PackReviewWorker.Outcome.Rejected, failed.outcome())
        val corrupt = requireNotNull(worker.start { byteArrayOf(1,2,3) })
        awaitIdle(worker)
        assertSame(PackReviewWorker.Outcome.Rejected, corrupt.outcome())
        val verified = requireNotNull(worker.start { bytes() })
        awaitIdle(worker)
        assertTrue(verified.outcome() is PackReviewWorker.Outcome.Verified)
        verified.abandon()
        assertSame(PackReviewWorker.Outcome.Abandoned, verified.outcome())
    }

    @Test fun alreadyAbandonedTicketRejectsCompletion() {
        val ticket = PackReviewWorker.Ticket()
        ticket.abandon()
        ticket.finish(PackReviewWorker.Outcome.Verified(ApprovedDictionaryPack.verify(bytes())))
        assertSame(PackReviewWorker.Outcome.Abandoned, ticket.outcome())
    }

    @Test fun lateProviderCompletionCannotWinDelayedUiPoll() {
        var now = 0L
        val ticket = PackReviewWorker.Ticket { now }
        val pack = ApprovedDictionaryPack.verify(bytes())
        now = PackReviewWorker.REVIEW_WAIT_MS * 1_000_000L
        ticket.finish(PackReviewWorker.Outcome.Verified(pack))
        assertSame(PackReviewWorker.Outcome.Expired, ticket.outcome())
    }

    @Test fun verifiedButUndeliveredResultExpiresAtDeadline() {
        var now = 1L
        val ticket = PackReviewWorker.Ticket { now }
        ticket.finish(PackReviewWorker.Outcome.Verified(ApprovedDictionaryPack.verify(bytes())))
        assertTrue(ticket.outcome() is PackReviewWorker.Outcome.Verified)
        now += PackReviewWorker.REVIEW_WAIT_MS * 1_000_000L
        assertSame(PackReviewWorker.Outcome.Expired, ticket.outcome())
        ticket.abandon()
        assertSame(PackReviewWorker.Outcome.Abandoned, ticket.outcome())
    }

    @Test fun pollingExpiresPendingTicketAndRejectsSubsequentCompletion() {
        var now = 0L
        val ticket = PackReviewWorker.Ticket { now }
        now = PackReviewWorker.REVIEW_WAIT_MS * 1_000_000L
        assertSame(PackReviewWorker.Outcome.Expired, ticket.outcome())
        ticket.finish(PackReviewWorker.Outcome.Verified(ApprovedDictionaryPack.verify(bytes())))
        assertSame(PackReviewWorker.Outcome.Expired, ticket.outcome())
    }
}
