package com.goreecloud.keyboard.typing

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File

class DictionaryPackTest {
    private fun bytes(edition: PackEdition): ByteArray {
        val name = "dictionary-packs/${edition.id}-1.gcdict"
        return listOf(File(name), File("../$name")).first { it.isFile }.readBytes()
    }
    @Test fun approvedRepositoryFilesVerifyAndRoundTrip() {
        val packs = PackEdition.entries.map { ApprovedDictionaryPack.verify(bytes(it)) }
        assertEquals(listOf(38,41), packs.map { it.words.size })
        val restored = PackCollectionCodec.decode(PackCollectionCodec.encode(packs))
        assertEquals(packs.map { it.edition }, restored.map { it.edition })
        assertEquals(packs.map { it.words }, restored.map { it.words })
    }
    @Test fun changedBytesCannotBeInstalled() {
        val b = bytes(PackEdition.NETWORKING)
        b[b.lastIndex - 1] = 'x'.code.toByte()
        assertThrows(IllegalArgumentException::class.java) { ApprovedDictionaryPack.verify(b) }
    }
    @Test fun malformedAndOversizedInputsRejected() {
        val max = ApprovedDictionaryPack.MAX_BYTES
        assertThrows(IllegalArgumentException::class.java) {
            ApprovedDictionaryPack.read(ByteArrayInputStream(ByteArray(max + 1)))
        }
        val header = "GC-DICTIONARY-1\nnetworking\n1\nen\nMIT\n"
        for (body in listOf("two words\n", "abc\nabc\n", "z\na\n", "../x\n", "ABC\n", "abc", "é\n", "\n", "abc\r\n")) {
            assertThrows(IllegalArgumentException::class.java) {
                ApprovedDictionaryPack.parse((header+body).toByteArray(), "networking",1,"MIT")
            }
        }
    }
    @Test fun collectionRejectsDuplicateAndTrailingOrTruncatedData() {
        val p = ApprovedDictionaryPack.verify(bytes(PackEdition.NETWORKING))
        assertThrows(IllegalArgumentException::class.java) { PackCollectionCodec.encode(listOf(p,p)) }
        val b = PackCollectionCodec.encode(listOf(p))
        assertThrows(Exception::class.java) { PackCollectionCodec.decode(b.copyOf(b.size-1)) }
        assertThrows(Exception::class.java) { PackCollectionCodec.decode(b+byteArrayOf(0)) }
    }
    @Test fun reviewedVocabularyCompletesWithoutFuzzyCorrectionOrAutomaticUse() {
        val p = ApprovedDictionaryPack.verify(bytes(PackEdition.NETWORKING))
        val baseline = PackCollectionCodec.vocabulary(emptySet(),emptySet(),emptyList())
        assertFalse("conntrack" in baseline)
        val engine = SuggestionEngine(PackCollectionCodec.vocabulary(emptySet(),emptySet(),listOf(p)), p.words.toSet())
        assertTrue(engine.suggest("conntr",true).any { it.word == "conntrack" })
        assertTrue(engine.suggest("conntr").isEmpty())
        assertTrue(engine.suggest("conntrak",true).none { it.word == "conntrack" })
        assertTrue(engine.suggest("conntrack",true).none { it.kind == SuggestionKind.CORRECTION })
    }
    @Test fun returnedBytesCannotMutateVerifiedPack() {
        val pack = ApprovedDictionaryPack.verify(bytes(PackEdition.CYBERSECURITY))
        pack.bytes().fill(0)
        assertEquals(pack.words, ApprovedDictionaryPack.verify(pack.bytes()).words)
    }
}
