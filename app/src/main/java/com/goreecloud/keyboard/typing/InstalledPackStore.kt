package com.goreecloud.keyboard.typing

import android.content.Context
import com.goreecloud.keyboard.storage.EncryptedSnapshot

/** Main-thread only. Never interpret unreadable storage as an empty collection. */
internal class InstalledPackStore(context: Context) {
    private val snapshot = EncryptedSnapshot(context, EncryptedSnapshot.Scope.PACKS)

    fun load(): List<ApprovedDictionaryPack> {
        val clear = snapshot.load() ?: return emptyList()
        return try { PackCollectionCodec.decode(clear) } finally { clear.fill(0) }
    }

    private fun update(change: (List<ApprovedDictionaryPack>) -> List<ApprovedDictionaryPack>): List<ApprovedDictionaryPack> {
        val existing = load()
        val next = change(existing)
        if (existing.map { it.edition }.toSet() != next.map { it.edition }.toSet())
            snapshot.save(PackCollectionCodec.encode(next))
        val restored = load()
        // Decode re-verifies every pinned digest, so edition equality implies exact bytes.
        check(restored.map { it.edition }.toSet() == next.map { it.edition }.toSet())
        return restored
    }

    fun install(pack: ApprovedDictionaryPack) = update { existing ->
        if (existing.any { it.edition == pack.edition }) existing else existing + pack
    }

    fun remove(edition: PackEdition) = update { existing ->
        existing.filterNot { it.edition == edition }
    }

    fun erase() {
        snapshot.erase()
        check(load().isEmpty())
    }
}
