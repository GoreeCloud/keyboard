package com.goreecloud.keyboard.clipboard

import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class ClipboardCollectionTest {
    private val now = 100000L
    private fun two() = ClipboardCollection().add("first",now)!!.add("second",now)!!
    @Test fun reorderAndColorPersistThroughCodec() {
        val c = two()
        val id = c.items[1].id
        val changed = c.move(id,-1).color(id,ClipColor.PURPLE)
        val restored = ClipboardCodec.decode(ClipboardCodec.encode(changed))
        assertEquals(listOf("first","second"),restored.items.map { it.text })
        assertEquals(ClipColor.PURPLE,restored.items.first().color)
        assertEquals(id,restored.items.first().id)
        assertEquals(now+ClipboardCollection.TTL_MS,restored.items.first().expiresAt)
        assertEquals(listOf("second","first"),c.items.map { it.text })
    }
    @Test fun boundaryMovesDoNotChangeOrder() {
        val c = two()
        assertSame(c,c.move(c.items.first().id,-1))
        assertSame(c,c.move(c.items.last().id,1))
        assertSame(c,c.move(c.items.first().id,2))
        assertSame(c,c.move("unknown",1))
    }
    @Test fun duplicateBlankMalformedAndOverlongRejected() {
        val c = two()
        for (s in listOf("first"," ","","x".repeat(ClipboardCollection.MAX_CHARS + 1),"\u0000","\uD800"))
            assertNull(c.add(s,now))
        assertNull(c.add("new",now,c.items.first().id))
        assertNull(c.add("new",now,"invalid"))
        assertNull(c.add("new",Long.MAX_VALUE))
    }
    @Test fun expirationIsNotExtendedByReorderingOrColor() {
        val original = two()
        val c = original.color(original.items.first().id,ClipColor.RED).move(original.items.first().id,1)
        assertEquals(2,c.active(now+ClipboardCollection.TTL_MS-1).items.size)
        assertTrue(c.active(now+ClipboardCollection.TTL_MS).items.isEmpty())
    }
    @Test fun capacityNoSilentEvictionAndRemoval() {
        var c=ClipboardCollection()
        repeat(ClipboardCollection.MAX_ITEMS) { c=c.add("item $it",now)!! }
        assertNull(c.add("overflow",now))
        c=c.remove(c.items.first().id)
        assertNotNull(c.add("new",now))
    }
    @Test fun roundTripUnicodeAndNewlines() {
        val c=ClipboardCollection().add("hello\n世界 🌿",now)!!
        assertEquals(c.items.first().text,ClipboardCodec.decode(ClipboardCodec.encode(c)).items.first().text)
    }
    @Test fun codecRejectsTruncationTrailingAndUnsupportedVersion() {
        val b=ClipboardCodec.encode(two())
        assertThrows(Exception::class.java) { ClipboardCodec.decode(b.copyOf(b.size-1)) }
        assertThrows(Exception::class.java) { ClipboardCodec.decode(b+byteArrayOf(0)) }
        b[3]=3
        assertThrows(Exception::class.java) { ClipboardCodec.decode(b) }
    }
    @Test fun representationsDoNotRevealText() {
        val c=two()
        assertFalse(c.toString().contains("first"))
        assertFalse(c.items.last().toString().contains("first"))
    }

    @Test fun generatedTitleAndEditedTitleRoundTrip() {
        val c=ClipboardCollection().add("Long first line with many words and more",now)!!
        val id=c.items.single().id
        assertEquals("Long first line with many…",c.items.single().title)
        val edited=c.rename(id,"My notes")!!
        assertEquals("My notes",ClipboardCodec.decode(ClipboardCodec.encode(edited)).items.single().title)
        assertEquals(c.items.single().text,edited.items.single().text)
        assertNull(c.rename(id," "))
        assertNull(c.rename(id,"x".repeat(81)))
    }
    @Test fun titlesRemainWellFormedAtUnicodeBoundary() {
        val title=ClipboardCollection.autoTitle("a".repeat(47)+"🌿hello")
        assertTrue(ClipboardCollection.validTitle(title))
        assertTrue(title.endsWith("…"))
        assertEquals("Saved text",ClipboardCollection.autoTitle("\u0001"))
    }
    @Test fun pinIsExplicitAndUnpinRestartsExpiry() {
        val c=two()
        val id=c.items.first().id
        val pinned=c.pin(id,true,now)!!
        val future=now+2*ClipboardCollection.TTL_MS
        val active=pinned.active(future)
        assertEquals(listOf(id),active.items.map { it.id })
        val unpinned=active.pin(id,false,future)!!
        assertEquals(future+ClipboardCollection.TTL_MS,unpinned.items.single().expiresAt)
        assertEquals(now,unpinned.items.single().createdAt)
        assertTrue(unpinned.active(future+ClipboardCollection.TTL_MS).items.isEmpty())
    }
    @Test fun sortingFilteringAndViewsDoNotChangeManualOrder() {
        val c=ClipboardCollection().add("zebra",now)!!.add("a",now+1)!!.add("middle",now+2)!!
        val z=c.items.last().id
        val pinned=c.pin(z,true,now+3)!!.color(z,ClipColor.BLUE)
        assertEquals(listOf("a","middle","zebra"),pinned.visible(ClipView.ALL,ClipSort.TITLE).map{it.text})
        assertEquals(listOf("zebra","a","middle"),pinned.visible(ClipView.ALL,ClipSort.OLDEST).map{it.text})
        assertEquals(listOf("a","zebra","middle"),pinned.visible(ClipView.ALL,ClipSort.SHORTEST).map{it.text})
        assertEquals(listOf("zebra"),pinned.visible(ClipView.PINNED,ClipSort.MANUAL).map{it.text})
        assertEquals(listOf("middle","a"),pinned.visible(ClipView.RECENT,ClipSort.MANUAL).map{it.text})
        assertEquals(listOf("zebra"),pinned.visible(ClipView.ALL,ClipSort.COLOR,"ze",ClipColor.BLUE).map{it.text})
        assertEquals(listOf("middle","a","zebra"),pinned.items.map{it.text})
    }
    @Test fun subsetReorderKeepsOtherViewPositions() {
        val c=ClipboardCollection().add("a",now)!!.add("b",now+1)!!.add("c",now+2)!!
        val pinned=c.pin(c.items[1].id,true,now+3)!!
        val moved=pinned.move(c.items[2].id,-1,ClipView.RECENT)
        assertEquals(listOf("a","b","c"),moved.items.map{it.text})
        val decoded=ClipboardCodec.decode(ClipboardCodec.encode(moved))
        assertTrue(decoded.items[1].pinned)
    }
    @Test fun filteredManualMovePreservesHiddenSlotsAndMetadata() {
        val original = ClipboardCollection().add("alpha one",now)!!.add("hidden",now+1)!!
            .add("alpha two",now+2)!!.add("alpha other",now+3)!!
        val one = original.items.last().id
        val two = original.items[1].id
        val colored = original.color(one,ClipColor.BLUE).color(two,ClipColor.BLUE)
        val moved = colored.move(one,-1,ClipView.ALL,"ALPHA",ClipColor.BLUE,two)
        assertEquals(listOf("alpha other","alpha one","hidden","alpha two"),moved.items.map { it.text })
        assertEquals(listOf("alpha one","alpha two"),moved.visible(ClipView.ALL,ClipSort.MANUAL,"alpha",ClipColor.BLUE).map { it.text })
        assertSame(colored.items[0],moved.items[0])
        assertSame(colored.items[2],moved.items[2])
        assertSame(colored.items[3],moved.items[1])
        val restored = ClipboardCodec.decode(ClipboardCodec.encode(moved))
        assertEquals(moved.items.map { it.id },restored.items.map { it.id })
        assertEquals(moved.items.map { it.expiresAt },restored.items.map { it.expiresAt })
        assertEquals(moved.items.map { it.color },restored.items.map { it.color })
    }

    @Test fun filteredMoveRejectsStaleNeighborOrExcludedItem() {
        val c = ClipboardCollection().add("alpha one",now)!!.add("alpha two",now+1)!!
            .add("alpha three",now+2)!!.add("hidden",now+3)!!
        val one = c.items.last().id
        val two = c.items[2].id
        val three = c.items[1].id
        assertSame(c,c.move(one,-1,ClipView.ALL,"alpha",null,three))
        assertSame(c,c.move(c.items.first().id,1,ClipView.ALL,"alpha"))
        assertSame(c,c.move(three,-1,ClipView.ALL,"alpha"))
        val pinned = c.pin(two,true,now+4)!!
        assertSame(pinned,pinned.move(one,-1,ClipView.RECENT,"alpha",null,two))
        assertEquals(listOf("hidden","alpha one","alpha two","alpha three"),
            pinned.move(one,-1,ClipView.RECENT,"alpha",null,three).items.map { it.text })
    }

    @Test fun legacySnapshotMigratesWithoutLosingContentOrOrder() {
        val c=two()
        val bytes=java.io.ByteArrayOutputStream()
        java.io.DataOutputStream(bytes).use { out ->
            out.writeInt(1); out.writeInt(c.items.size)
            c.items.forEach { out.writeUTF(it.id); out.writeUTF(it.text); out.writeUTF(it.color.name); out.writeLong(it.expiresAt) }
        }
        val migrated=ClipboardCodec.decode(bytes.toByteArray())
        assertEquals(c.items.map{it.id},migrated.items.map{it.id})
        assertEquals(c.items.map{it.text},migrated.items.map{it.text})
        assertEquals(c.items.map{it.expiresAt},migrated.items.map{it.expiresAt})
        assertTrue(migrated.items.all{it.title.isNotBlank()&&!it.pinned})
    }

    @Test fun accessibleSummaryTracksExactItemAfterReorderingAndColorChange() {
        val c = ClipboardCollection().add("GC synthetic alpha",now)!!.add("GC synthetic beta",now+1)!!
        val alpha = c.items.last().id
        val next = c.move(alpha,-1).color(alpha,ClipColor.BLUE)
        assertEquals("Item 1 · Blue\nTitle: GC synthetic alpha\nGC synthetic alpha",
            clipboardCardSummary(0,next.items.first()))
        assertEquals("Item 2 · Purple\nTitle: GC synthetic beta\nGC synthetic beta",
            clipboardCardSummary(1,next.items.last()))
    }

    @Test fun accessibleSummaryDistinguishesEditedTitleFromUnchangedPayloadAndPin() {
        val c = ClipboardCollection().add("GC synthetic sample",now)!!
        val id = c.items.single().id
        val pinned = c.rename(id,"Edited title")!!.pin(id,true,now)!!
        assertEquals("Item 1 · Purple\nTitle: Edited title\nPinned\nGC synthetic sample",
            clipboardCardSummary(0,pinned.items.single()))
    }

    private val start = 1_800_000_000_000L
    private val minute = 60_000L

    @Test fun copiedTextWaitsTenMinutesUnlessPinned() {
        var all = ClipboardCollection().capture("first", start)!!.capture("second", start + minute)!!
        assertEquals(listOf("second", "first"), all.items.map { it.text })
        assertEquals(start + 10 * minute, all.nextExpiry())
        all = all.pin(all.items.last().id, true, start + minute)!!
        assertEquals(start + 11 * minute, all.nextExpiry())
        assertEquals(listOf("second", "first"), all.active(start + 11 * minute - 1).items.map { it.text })
        assertEquals(listOf("first"), all.active(start + 11 * minute).items.map { it.text })
        assertEquals("a pinned item never expires", 1, all.active(start + 1_000_000 * minute).items.size)
        assertEquals(null, all.active(start + 11 * minute).nextExpiry())
    }

    @Test fun copyingTheSameTextAgainStartsItsTimeAnew() {
        val first = ClipboardCollection().capture("same", start)!!
        val named = first.rename(first.items[0].id, "My title")!!.color(first.items[0].id, ClipColor.BLUE).capture("other", start + 1)!!
        val again = named.capture("same", start + 9 * minute)!!
        assertEquals(listOf("same", "other"), again.items.map { it.text })
        assertEquals(first.items[0].id, again.items[0].id)
        assertEquals("My title", again.items[0].title); assertEquals(ClipColor.BLUE, again.items[0].color)
        assertTrue(again.active(start + 18 * minute).items.any { it.text == "same" })
        val pinned = again.pin(again.items[0].id, true, start + 9 * minute)!!
        assertEquals("a pinned text stays as it is", pinned.items.map { it.id to it.pinned }, pinned.capture("same", start + 10 * minute)!!.items.map { it.id to it.pinned })
    }

    @Test fun theOldestUnpinnedItemMakesWay() {
        var all = ClipboardCollection()
        repeat(ClipboardCollection.MAX_ITEMS) { all = all.capture("item $it", start + it)!! }
        val oldest = all.items.last()
        all = all.pin(oldest.id, true, start + 100)!!.capture("one more", start + 101)!!
        assertEquals(ClipboardCollection.MAX_ITEMS, all.items.size)
        assertTrue("pinned stays", all.items.any { it.id == oldest.id })
        assertFalse("the next oldest went", all.items.any { it.text == "item 1" })
        var full = ClipboardCollection()
        repeat(ClipboardCollection.MAX_ITEMS) { full = full.capture("pin $it", start)!!; full = full.pin(full.items[0].id, true, start)!! }
        assertEquals("nothing pinned is ever pushed out", null, full.capture("no room", start))
    }

    @Test fun longTextsFitTheEncryptedFile() {
        val long = "\u20ac".repeat(ClipboardCollection.MAX_CHARS)
        var all = ClipboardCollection()
        repeat(12) { all = all.capture(long.dropLast(2) + "%02d".format(it), start + it)!! }
        assertTrue(all.items.sumOf { it.text.length } <= ClipboardCollection.MAX_TOTAL)
        assertTrue(ClipboardCodec.encode(all).size < 590_000)
        assertEquals(all.items.map { it.text }, ClipboardCodec.decode(ClipboardCodec.encode(all)).items.map { it.text })
        assertEquals(null, ClipboardCollection().capture(long + "!", start))
    }

    @Test fun onlyUsableTextIsKept() {
        assertEquals("one\ntwo", CopiedText.keep(listOf("one", null, "two")))
        listOf(emptyList(), listOf(null), listOf(" \n"), listOf("a\u0000b"), listOf("x".repeat(ClipboardCollection.MAX_CHARS + 1)))
            .forEach { assertEquals(null, CopiedText.keep(it)) }
    }
}
