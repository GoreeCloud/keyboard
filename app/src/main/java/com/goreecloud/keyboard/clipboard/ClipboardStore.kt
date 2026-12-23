package com.goreecloud.keyboard.clipboard

import android.content.Context
import com.goreecloud.keyboard.storage.EncryptedSnapshot

/** Keep existing clipboard envelope, key, AAD and file path unchanged. */
internal class ClipboardStore(context: Context) {
    private val snapshot = EncryptedSnapshot(context, EncryptedSnapshot.Scope.CLIPBOARD)
    fun load(): ClipboardCollection {
        val clear = snapshot.load() ?: return ClipboardCollection()
        return try { ClipboardCodec.decode(clear) } finally { clear.fill(0) }
    }
    fun save(collection: ClipboardCollection) = snapshot.save(ClipboardCodec.encode(collection))
    fun erase() = snapshot.erase()
}
