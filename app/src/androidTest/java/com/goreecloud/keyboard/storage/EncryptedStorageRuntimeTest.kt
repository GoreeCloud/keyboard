package com.goreecloud.keyboard.storage

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.goreecloud.keyboard.clipboard.*
import com.goreecloud.keyboard.typing.*
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.security.KeyStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Real Android Keystore, synthetic records only. Refuse existing collections. */
@RunWith(AndroidJUnit4::class)
class EncryptedStorageRuntimeTest {
    @Test fun encryptedMigrationTamperAndScopedRecovery() {
        val inst = InstrumentationRegistry.getInstrumentation()
        fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
            inst.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
        assertTrue("Only disposable emulator authorized",
            shell("getprop ro.kernel.qemu") == "1" || shell("getprop ro.boot.qemu") == "1")
        val context = inst.targetContext
        assertEquals("com.goreecloud.keyboard", context.packageName)
        val scopes = EncryptedSnapshot.Scope.entries
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        fun file(scope: EncryptedSnapshot.Scope) = File(context.noBackupFilesDir, scope.fileName)
        // No resets or writes if any pre-existing data or key is found.
        for (scope in scopes) {
            assertFalse("Existing key: refusing synthetic test", keys.containsAlias(scope.alias))
            for (suffix in listOf("", ".new", ".bak")) {
                assertFalse("Existing snapshot: refusing synthetic test",
                    File(file(scope).path + suffix).exists())
            }
        }
        val clipScope = EncryptedSnapshot.Scope.CLIPBOARD
        val dictScope = EncryptedSnapshot.Scope.DICTIONARY
        val packScope = EncryptedSnapshot.Scope.PACKS
        val clip = EncryptedSnapshot(context, clipScope)
        val dictionary = PersonalDictionaryStore(context)
        val packs = InstalledPackStore(context)
        val text = "GC synthetic encrypted migration sample"
        val id = "00000000-0000-4000-8000-000000000001"
        val now = System.currentTimeMillis()
        val expiry = now + ClipboardCollection.TTL_MS
        val legacy = ByteArrayOutputStream().also { bytes ->
            DataOutputStream(bytes).use { out ->
                out.writeInt(1); out.writeInt(1)
                out.writeUTF(id); out.writeUTF(text); out.writeUTF("BLUE"); out.writeLong(expiry)
            }
        }.toByteArray()
        fun rejects(block: () -> Unit) {
            var rejected = false
            try { block() } catch (_: Exception) { rejected = true }
            assertTrue("Corrupt or cross-scope data must be rejected", rejected)
        }
        try {
            assertNull(clip.load())
            clip.save(legacy)
            assertTrue("Snapshot save must clear input bytes", legacy.all { it == 0.toByte() })
            val migrated = ClipboardStore(context).load()
            val item = migrated.items.single()
            assertEquals(id, item.id)
            assertEquals(text, item.text)
            assertEquals(ClipColor.BLUE, item.color)
            assertEquals(expiry, item.expiresAt)
            assertEquals(ClipboardCollection.autoTitle(text), item.title)
            val edited = requireNotNull(requireNotNull(migrated.rename(id, "Synthetic title")).pin(id, true, now))
            ClipboardStore(context).save(edited)
            val first = file(clipScope).readBytes()
            ClipboardStore(context).save(edited)
            val original = file(clipScope).readBytes()
            assertFalse("Identical saves must use fresh IVs", first.copyOfRange(1,13).contentEquals(original.copyOfRange(1,13)))
            assertFalse("Plaintext marker must not appear in envelope",
                original.toString(Charsets.ISO_8859_1).contains(text))
            val reopened = ClipboardStore(context).load().items.single()
            assertEquals("Synthetic title", reopened.title)
            assertTrue(reopened.pinned)
            assertEquals(text, reopened.text)
            assertTrue(dictionary.addExplicit("syntheticword"))
            val approved = PackEdition.entries.map { edition ->
                inst.context.assets.open("${edition.id}-1.gcdict").use {
                    ApprovedDictionaryPack.verify(ApprovedDictionaryPack.read(it))
                }
            }
            var allowed = true
            val installer = PackInstallAdmission({ allowed }, { packs.install(it) })
            val denied = requireNotNull(installer.review(approved.first(), explicit = true))
            allowed = false
            assertSame(PackInstallAdmission.Result.Denied, installer.confirm(denied, explicit = true))
            assertTrue(packs.load().isEmpty())
            allowed = true
            for (pack in approved) {
                val offer = requireNotNull(installer.review(pack, explicit = true))
                assertTrue(installer.confirm(offer, explicit = true) is PackInstallAdmission.Result.Saved)
                assertSame(PackInstallAdmission.Result.Denied, installer.confirm(offer, explicit = true))
            }
            val restored = InstalledPackStore(context).load()
            assertEquals(approved.map { it.edition }, restored.map { it.edition })
            val engine = SuggestionEngine(PackCollectionCodec.vocabulary(emptySet(), emptySet(), restored),
                restored.flatMap { it.words }.toSet())
            assertTrue(engine.suggest("conntr", true).any { it.word == "conntrack" })
            assertTrue(engine.suggest("conntrak", true).none { it.word == "conntrack" })
            assertTrue(packs.remove(PackEdition.NETWORKING).none { it.edition == PackEdition.NETWORKING })
            assertTrue(packs.load().any { it.edition == PackEdition.CYBERSECURITY })
            // Tamper exactly one ciphertext/tag byte, and prove failed read does not rewrite it.
            val corrupt = original.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
            file(clipScope).writeBytes(corrupt)
            rejects { ClipboardStore(context).load() }
            assertTrue(corrupt.contentEquals(file(clipScope).readBytes()))
            file(clipScope).writeBytes(file(dictScope).readBytes())
            rejects { ClipboardStore(context).load() }
            file(clipScope).writeBytes(original)
            assertEquals("Synthetic title", ClipboardStore(context).load().items.single().title)
            packs.erase()
            assertNull(EncryptedSnapshot(context, packScope).load())
            assertFalse(keys.containsAlias(packScope.alias))
            assertEquals(setOf("syntheticword"), PersonalDictionaryStore(context).load())
            assertEquals("Synthetic title", ClipboardStore(context).load().items.single().title)
            // Independent durable ordering/color check, separate from UI semantics.
            val secondId = "00000000-0000-4000-8000-000000000002"
            val second = requireNotNull(ClipboardStore(context).load().add("GC synthetic second sample", now + 1, secondId))
            val reordered = second.move(id, -1).color(id, ClipColor.PURPLE)
            ClipboardStore(context).save(reordered)
            val reopenedOrder = ClipboardStore(context).load().items
            assertEquals(listOf(id, secondId), reopenedOrder.map { it.id })
            assertEquals(listOf(ClipColor.PURPLE, ClipColor.NONE), reopenedOrder.map { it.color })
            assertEquals(listOf(text, "GC synthetic second sample"), reopenedOrder.map { it.text })
            assertEquals("Synthetic title", reopenedOrder.first().title)
            println("QA checkpoint: encrypted migration, fresh IV, tamper denial, scoped pack recovery and durable order/color")
        } finally {
            // All three scopes were proven empty before the test started.
            for (scope in scopes) EncryptedSnapshot(context, scope).erase()
        }
        for (scope in scopes) {
            assertFalse(keys.containsAlias(scope.alias))
            assertFalse(file(scope).exists())
        }
    }
}
