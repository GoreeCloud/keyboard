package com.goreecloud.keyboard.typing

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.goreecloud.keyboard.storage.EncryptedSnapshot
import kotlinx.coroutines.delay
import android.os.SystemClock

internal class DictionaryPackStudio(
    private val context: Context,
    private val foreground: () -> Boolean,
    private val changed: () -> Unit,
) {
    private val store by lazy { EncryptedSnapshot(context, EncryptedSnapshot.Scope.PACKS) }
    private var opened by mutableStateOf(false)
    private var installed by mutableStateOf<List<ApprovedDictionaryPack>>(emptyList())
    private var selected by mutableStateOf<Uri?>(null)
    private var candidate by mutableStateOf<ApprovedDictionaryPack?>(null)
    private var request by mutableStateOf<PackReviewWorker.Ticket?>(null)
    private var resetRequested by mutableStateOf(false)
    private var status by mutableStateOf("")
    private var picking by mutableStateOf(false)

    val activePacks: List<ApprovedDictionaryPack> get() = if (opened) installed else emptyList()

    private fun load(): List<ApprovedDictionaryPack> {
        val bytes = store.load() ?: return emptyList()
        return try { PackCollectionCodec.decode(bytes) } finally { bytes.fill(0) }
    }

    fun close() {
        opened = false; installed = emptyList(); selected = null
        candidate = null; request?.abandon(); request = null; status = ""; resetRequested = false
        changed()
    }

    private fun open() {
        if (!foreground()) return
        try { installed = load(); opened = true; status = ""; changed() }
        catch (_: Exception) { close(); status = "Pack storage unavailable; no data overwritten." }
    }

    private fun save(next: (List<ApprovedDictionaryPack>) -> List<ApprovedDictionaryPack>) {
        if (!foreground() || !opened) return
        try {
            val result = next(load())
            val encoded = PackCollectionCodec.encode(result)
            store.save(encoded)
            installed = load()
            check(installed.map { it.edition }.toSet() == result.map { it.edition }.toSet())
            candidate = null; selected = null; status = "Verified dictionary collection saved locally"
            changed()
        } catch (_: Exception) {
            close(); status = "Pack storage unavailable; reopen to verify."
        }
    }

    @Composable fun Panel() {
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (picking) {
                picking = false
                // Result alone cannot trigger a read or installation.
                selected = uri?.takeIf { it.scheme == "content" }
                candidate = null; request = null
                status = if (selected == null) "No supported file selected" else "File selected; review before installation"
            }
        }
        val review = request
        LaunchedEffect(review) {
            if (review != null) {
                val start = SystemClock.elapsedRealtime()
                while (request === review && review.outcome() == PackReviewWorker.Outcome.Pending &&
                    SystemClock.elapsedRealtime() - start < PackReviewWorker.REVIEW_WAIT_MS) delay(100)
                if (request === review) {
                    val outcome = review.outcome()
                    review.abandon()
                    request = null
                    selected = null
                    if (foreground()) {
                        candidate = (outcome as? PackReviewWorker.Outcome.Verified)?.pack
                        status = when (outcome) {
                            is PackReviewWorker.Outcome.Verified -> "Reviewed bytes match the approved catalog"
                            PackReviewWorker.Outcome.Pending -> "Review timed out. Nothing installed. The provider may still be busy."
                            else -> "File unavailable or not an approved edition. Nothing installed."
                        }
                    }
                }
            }
        }
        Text("Downloadable dictionary packs", style = MaterialTheme.typography.titleMedium)
        Text("Download an approved .gcdict file separately, then select it here. Only exact reviewed first-party editions are accepted. No automatic downloads.")
        if (!opened) OutlinedButton(onClick = { open() }) { Text("Open installed dictionary packs") }
        else {
            Text("Installed packs active for this practice visit")
            installed.forEach { pack ->
                Text("${pack.edition.label} · ${pack.words.size} words · MIT · v${pack.edition.version}")
                TextButton(onClick = { save { it.filterNot { p -> p.edition == pack.edition } } }) {
                    Text("Remove ${pack.edition.label} pack")
                }
            }
            if (installed.isEmpty()) Text("No installed packs")
            TextButton(onClick = { close() }) { Text("Close dictionary packs") }
        }
        OutlinedButton(enabled = request == null && !picking, onClick = {
            if (foreground()) {
                selected = null; candidate = null; status = ""
                picking = true
                try { picker.launch("*/*") }
                catch (_: Exception) { picking = false; status = "File picker unavailable" }
            }
        }) { Text("Choose dictionary pack file") }
        if (selected != null) {
            OutlinedButton(enabled = request == null, onClick = {
                if (foreground()) {
                    if (!opened) open()
                    if (opened) selected?.let { uri ->
                        val resolver = context.applicationContext.contentResolver
                        val ticket = PackReviewWorker.shared.start {
                            resolver.openInputStream(uri)?.use { ApprovedDictionaryPack.read(it) }
                                ?: error("Unavailable file")
                        }
                        candidate = null
                        if (ticket == null) status = "Previous document provider still busy. Nothing installed."
                        else { request = ticket; status = "" }
                    }
                }
            }) { Text("Verify selected pack") }
        }
        if (request != null) {
            Text("Checking approved edition")
            TextButton(onClick = {
                request?.abandon(); request = null; selected = null; candidate = null
                status = "Review cancelled. Nothing installed."
            }) { Text("Cancel pack review") }
        }
        candidate?.let { pack ->
            Text("${pack.edition.label} · English · ${pack.words.size} words · MIT · version ${pack.edition.version}")
            Text("Publisher: GoreeCloud · exact reviewed SHA-256 matched")
            Button(onClick = {
                if (candidate === pack) save { existing ->
                    if (existing.any { it.edition == pack.edition }) existing else existing + pack
                }
            }) { Text("Install verified dictionary pack") }
            TextButton(onClick = { candidate = null; status = "" }) { Text("Cancel pack installation") }
        }
        TextButton(enabled = request == null && !picking, onClick = { resetRequested = true }) {
            Text("Reset installed dictionary packs")
        }
        if (resetRequested) {
            Text("Remove all installed packs and their local encryption key? Personal words and clipboard items are not affected.")
            Row {
                TextButton(onClick = {
                    resetRequested = false
                    if (foreground()) try {
                        store.erase()
                        close()
                        status = "Installed packs cleared"
                    } catch (_: Exception) {
                        close(); status = "Reset not verified; reopen to check."
                    }
                }) { Text("Confirm pack reset") }
                TextButton(onClick = { resetRequested = false }) { Text("Cancel reset") }
            }
        }
        if (status.isNotEmpty()) Text(status)
    }
}
