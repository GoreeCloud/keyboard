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
        for (s in listOf("first"," ","","x".repeat(4097),"\u0000","\uD800"))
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
        b[3]=2
        assertThrows(Exception::class.java) { ClipboardCodec.decode(b) }
    }
    @Test fun representationsDoNotRevealText() {
        val c=two()
        assertFalse(c.toString().contains("first"))
        assertFalse(c.items.last().toString().contains("first"))
    }
}
