package com.goreecloud.keyboard.clipboard

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.*
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** No plaintext on disk. App-private, backup-excluded, authenticated whole snapshot.
 * A failed read is not an empty collection; callers must never overwrite it.
 */
internal class ClipboardStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "clipboard-studio-v1.bin"))
    private val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(create: Boolean): SecretKey {
        (keys.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        check(create) { "Clipboard key unavailable" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }

    // InputStream.readNBytes is API 33+, while Keyboard supports API 29.
    private fun boundedRead(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer, 0, minOf(buffer.size, MAX_FILE + 1 - output.size()))
            if (read == -1) break
            check(read > 0)
            output.write(buffer, 0, read)
            require(output.size() <= MAX_FILE)
        }
        return output.toByteArray()
    }

    fun load(): ClipboardCollection {
        val bytes = try {
            file.openRead().use { boundedRead(it) }
        } catch (e: FileNotFoundException) {
            if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists() ||
                File(file.baseFile.path + ".new").exists()) throw e
            return ClipboardCollection()
        }
        require(bytes.size in 30..MAX_FILE && bytes[0] == VERSION)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes.copyOfRange(1, 13)))
        cipher.updateAAD(AAD)
        val clear = cipher.doFinal(bytes, 13, bytes.size - 13)
        try { return ClipboardCodec.decode(clear) } finally { clear.fill(0) }
    }

    fun save(collection: ClipboardCollection) {
        val clear = ClipboardCodec.encode(collection)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(true))
            cipher.updateAAD(AAD)
            require(cipher.iv.size == 12)
            val bytes = byteArrayOf(VERSION) + cipher.iv + cipher.doFinal(clear)
            require(bytes.size <= MAX_FILE)
            val output = file.startWrite()
            try {
                output.write(bytes)
                file.finishWrite(output)
            } catch (e: Exception) {
                file.failWrite(output)
                throw e
            }
            // AtomicFile's finishWrite may log rather than propagate a rename failure.
            check(file.openRead().use { boundedRead(it).contentEquals(bytes) })
        } finally { clear.fill(0) }
    }

    /** Explicit destructive reset remains available even when the key is lost. */
    fun erase() {
        // Revoke the key first so any surviving encrypted snapshot is unreadable.
        if (keys.containsAlias(ALIAS)) keys.deleteEntry(ALIAS)
        check(!keys.containsAlias(ALIAS))
        file.delete()
        check(!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists() &&
            !File(file.baseFile.path + ".new").exists())
    }

    companion object {
        private const val ALIAS = "goreecloud.keyboard.clipboard.studio.v1"
        private const val VERSION: Byte = 1
        private const val MAX_FILE = 600_000
        private val AAD = "GoreeCloud Keyboard Clipboard Studio v1".toByteArray(Charsets.UTF_8)
    }
}
