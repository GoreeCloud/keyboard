package com.goreecloud.keyboard.typing

import org.junit.Assert.*
import org.junit.Test

class DictionaryCatalogTest {
    @Test fun curatedDomainsIndependentlySelected() {
        val base=DictionaryCatalog.words(emptySet(),emptySet())
        assertFalse("proxmox" in base)
        val homelab=DictionaryCatalog.words(setOf(DomainDictionary.HOMELAB),emptySet())
        assertTrue("proxmox" in homelab)
        assertFalse("wikipedia" in homelab)
        val all=DictionaryCatalog.words(DomainDictionary.entries.toSet(),emptySet())
        assertTrue(listOf("wikipedia","proxmox","kubernetes","webauthn").all{it in all})
        assertEquals(all.distinct(),all)
    }
    @Test fun personalWordProtectedFromCorrectionAndCompletes() {
        val engine=SuggestionEngine(DictionaryCatalog.words(emptySet(),setOf("goreecloud")), prefixOnly = setOf("goreecloud"))
        assertTrue(engine.suggest("goreecloud",true).none{it.kind==SuggestionKind.CORRECTION})
        assertTrue(engine.suggest("goreec",true).any{it.word=="goreecloud"})
        assertTrue(engine.suggest("goreec").isEmpty())
        assertTrue(engine.suggest("goreeclod",true).none{it.word=="goreecloud"})
    }
    @Test fun rejectsInvalidWordsAndKeepsCapitals() {
        assertEquals(setOf("HomeLab"),DictionaryCatalog.add(emptySet()," HomeLab "))
        assertEquals("capitals count",setOf("HomeLab","homelab"),DictionaryCatalog.add(setOf("HomeLab"),"homelab"))
        assertEquals(setOf("HomeLab"),DictionaryCatalog.add(setOf("HomeLab"),"HomeLab"))
        assertEquals(setOf("O'Brien"),DictionaryCatalog.add(emptySet(),"O\u2019Brien"))
        for(word in listOf("","two words","a1","a@b","é","'tis","x".repeat(25)))
            assertNull(DictionaryCatalog.add(emptySet(),word))
    }
    @Test fun personalCodecRoundTripAndRejectsCorruption() {
        val words=setOf("GoreeCloud","homelab","HomeLab","O'Brien")
        val b=PersonalDictionaryCodec.encode(words)
        assertEquals(words,PersonalDictionaryCodec.decode(b))
        assertThrows(Exception::class.java){PersonalDictionaryCodec.decode(b+byteArrayOf(0))}
        assertThrows(Exception::class.java){PersonalDictionaryCodec.decode(b.copyOf(b.size-1))}
        assertThrows(Exception::class.java){PersonalDictionaryCodec.encode(setOf("two words"))}
    }
}
