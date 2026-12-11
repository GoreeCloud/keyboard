package com.goreecloud.keyboard.typing

import android.content.Context
import com.goreecloud.keyboard.storage.EncryptedSnapshot
import java.io.*

/** Separate consent and key from clipboard; never learn words from an editor automatically. */
internal class PersonalDictionaryStore(context: Context) {
    private val snapshot = EncryptedSnapshot(context, EncryptedSnapshot.Scope.DICTIONARY)

    fun load(): Set<String> {
        val clear = snapshot.load() ?: return emptySet()
        return try { PersonalDictionaryCodec.decode(clear) } finally { clear.fill(0) }
    }
    fun save(words: Set<String>) = snapshot.save(PersonalDictionaryCodec.encode(words))
    /** Main-thread caller: reload current state, reject invalid/full, verify readback. */
    fun addExplicit(word: String): Boolean {
        val current = load()
        val next = DictionaryCatalog.add(current, word) ?: return false
        if (next != current) save(next)
        return load() == next
    }
    fun erase() = snapshot.erase()
}
internal object PersonalDictionaryCodec {
    fun encode(words: Set<String>): ByteArray {
        require(words.size <= DictionaryCatalog.MAX_PERSONAL && words.all { DictionaryCatalog.normalize(it) == it })
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(1); out.writeInt(words.size)
            words.sorted().forEach { out.writeUTF(it) }
        }
        return bytes.toByteArray()
    }
    fun decode(bytes: ByteArray): Set<String> = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
        require(input.readInt() == 1)
        val count = input.readInt()
        require(count in 0..DictionaryCatalog.MAX_PERSONAL)
        val words = List(count) { input.readUTF() }
        require(input.read() == -1 && words.distinct().size == count &&
            words.all { DictionaryCatalog.normalize(it) == it })
        words.toSet()
    }
}
