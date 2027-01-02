package com.goreecloud.keyboard.storage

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
internal class EncryptedSnapshot(context: Context, scope: Scope) {
    enum class Scope(val fileName: String, val alias: String, val aad: String) {
        CLIPBOARD("clipboard-studio-v1.bin", "goreecloud.keyboard.clipboard.studio.v1", "GoreeCloud Keyboard Clipboard Studio v1"),
        DICTIONARY("personal-words-v1.bin", "goreecloud.keyboard.personal.words.v1", "GoreeCloud Keyboard Personal Words v1"),
        PACKS("dictionary-packs-v1.bin", "goreecloud.keyboard.dictionary.packs.v1", "GoreeCloud Keyboard Dictionary Packs v1"),
        SNIPPETS("snippets-v1.bin", "goreecloud.keyboard.snippets.v1", "GoreeCloud Keyboard Snippets v1"),
        ONLINE("online-access-v1.bin", "goreecloud.keyboard.online.access.v1", "GoreeCloud Keyboard Online Access v1"),
        PATTERNS("writing-habits-v1.bin", "goreecloud.keyboard.writing.habits.v1", "GoreeCloud Keyboard Writing Habits v1")
    }
    private val file = AtomicFile(File(context.noBackupFilesDir, scope.fileName))
    private val alias = scope.alias
    private val aad = scope.aad.toByteArray(Charsets.UTF_8)
    private val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(create: Boolean): SecretKey {
        (keys.getKey(alias, null) as? SecretKey)?.let { return it }
        check(create) { "Snapshot key unavailable" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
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

    fun load(): ByteArray? {
        val bytes = try {
            file.openRead().use { boundedRead(it) }
        } catch (e: FileNotFoundException) {
            if (file.baseFile.exists() || File(file.baseFile.path + ".bak").exists() ||
                File(file.baseFile.path + ".new").exists()) throw e
            return null
        }
        require(bytes.size in 30..MAX_FILE && bytes[0] == VERSION)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes.copyOfRange(1, 13)))
        cipher.updateAAD(aad)
        return cipher.doFinal(bytes, 13, bytes.size - 13)
    }

    fun save(clear: ByteArray) {
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(true))
            cipher.updateAAD(aad)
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
        if (keys.containsAlias(alias)) keys.deleteEntry(alias)
        check(!keys.containsAlias(alias))
        file.delete()
        check(!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists() &&
            !File(file.baseFile.path + ".new").exists())
    }

    companion object {
        private const val VERSION: Byte = 1
        private const val MAX_FILE = 600_000
    }
}
