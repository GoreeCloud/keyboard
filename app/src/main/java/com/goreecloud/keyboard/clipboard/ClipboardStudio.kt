package com.goreecloud.keyboard.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Explicit foreground saves, no listener, background reads or automatic import. */
internal class ClipboardStudio(private val context: Context, private val foreground: () -> Boolean) {
    private val store by lazy { ClipboardStore(context) }
    private val system get() = context.getSystemService(ClipboardManager::class.java)
    private var collection by mutableStateOf(ClipboardCollection())
    private var opened by mutableStateOf(false)
    private var error by mutableStateOf(false)
    private var status by mutableStateOf("")
    private var confirmSave by mutableStateOf(false)
    private var confirmErase by mutableStateOf(false)

    fun close() {
        opened = false
        collection = ClipboardCollection()
        error = false
        status = ""
        confirmSave = false
        confirmErase = false
    }

    private fun open() {
        if (!foreground()) return
        try {
            val loaded = store.load()
            val active = loaded.active(System.currentTimeMillis())
            if (active.items.size != loaded.items.size) store.save(active)
            collection = active
            opened = true
            error = false
            status = ""
        } catch (_: Exception) {
            close()
            error = true
            status = "Saved items unavailable. No changes made. Clear all to reset."
        }
    }

    private fun change(transform: (ClipboardCollection) -> ClipboardCollection?) {
        if (!opened || !foreground()) return
        try {
            // Reload before modifying; never save over unreadable state.
            val current = store.load().active(System.currentTimeMillis())
            val next = transform(current)
            if (next == null) { collection = current; status = "Item not saved: empty, duplicate, unsupported, or collection full."; return }
            store.save(next)
            collection = next
            status = "Saved locally"
        } catch (_: Exception) {
            close()
            error = true
            status = "Storage unavailable. Reopen to verify saved items."
        }
    }

    private fun saveCurrent() {
        if (!opened || !foreground()) return
        try {
            val clip = system.primaryClip
            val desc = clip?.description
            // Android sensitive clipboard flag (literal for pre-API 33 compatibility). Missing metadata is not proof of safety.
            if (clip == null || desc == null || clip.itemCount != 1 ||
                !desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                desc.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true) {
                status = "Clipboard unavailable or marked sensitive. Nothing saved."; return
            }
            val item = clip.getItemAt(0)
            if (item.uri != null || item.intent != null || item.htmlText != null ||
                item.text !is String && item.text !is android.text.Spanned) {
                status = "Only plain text is supported. Nothing saved."; return
            }
            val text = item.text?.takeIf { it.length <= ClipboardCollection.MAX_CHARS }?.toString()
            if (text == null) { status = "Only bounded plain text is supported."; return }
            change { it.add(text, System.currentTimeMillis()) }
        } catch (_: Exception) { status = "Clipboard unavailable. Nothing saved." }
    }

    private fun copy(id: String) {
        if (!opened || !foreground()) return
        try {
            val current = store.load().active(System.currentTimeMillis())
            val clip = current.items.firstOrNull { it.id == id } ?: run {
                collection = current; status = "Item expired or removed."; return
            }
            val data = ClipData.newPlainText("Clipboard Studio", clip.text)
            data.description.extras = android.os.PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
            system.setPrimaryClip(data)
            status = "Copied to Android clipboard"
        } catch (_: Exception) { status = "Copy unavailable." }
    }

    @Composable fun Panel() {
        Text("Clipboard Studio", style = MaterialTheme.typography.titleLarge)
        Text("Save selected plain text explicitly. Items expire after 24 hours; no automatic history. Device sync is not available in this offline build.")
        if (status.isNotEmpty()) Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!opened) {
            OutlinedButton(onClick = { open() }) { Text("Open saved clipboard") }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { confirmSave = true }) { Text("Save current clipboard") }
                TextButton(onClick = { close() }) { Text("Close") }
            }
        // Inline confirmation retains the Activity's actual window focus for
        // foreground-only clipboard access and avoids dialog-focus races.
        if (confirmSave && opened) {
            Text("Save current clipboard?", style = MaterialTheme.typography.titleMedium)
            Text("Only save text you intend to retain. Do not save passwords, codes, payment or other sensitive information. Unmarked sensitive text cannot always be detected.")
            Row {
                TextButton(onClick = { confirmSave = false; saveCurrent() }) { Text("Save text") }
                TextButton(onClick = { confirmSave = false }) { Text("Cancel") }
            }
        }
            Text("${collection.items.size} of ${ClipboardCollection.MAX_ITEMS} items")
            // Redact the entire panel promptly on expiry even while left open.
            LaunchedEffect(opened) {
                while (opened) {
                    kotlinx.coroutines.delay(1000)
                    val active = collection.active(System.currentTimeMillis())
                    if (active.items.size != collection.items.size) {
                        collection = active
                        if (foreground()) change { it }
                        else close()
                    }
                }
            }
            collection.items.forEachIndexed { index, clip ->
                key(clip.id) {
                    val label = clip.color.name.lowercase().replaceFirstChar { it.uppercase() }
                    OutlinedCard {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(Modifier.size(20.dp).background(swatch(clip.color)))
                                Text("Item ${index + 1} · $label")
                            }
                            Text(clip.text, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(enabled = index > 0, onClick = { change { it.move(clip.id, -1) } }) { Text("Move item ${index + 1} up") }
                                TextButton(enabled = index < collection.items.lastIndex, onClick = { change { it.move(clip.id, 1) } }) { Text("Move item ${index + 1} down") }
                            }
                            var menu by remember { mutableStateOf(false) }
                            Row {
                                TextButton(onClick = { menu = !menu }) { Text("Item ${index + 1} color: $label") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { copy(clip.id) }) { Text("Copy") }
                                TextButton(onClick = { change { it.remove(clip.id) } }) { Text("Remove") }
                            }
                            if (menu) Column {
                                ClipColor.entries.forEach { color ->
                                    TextButton(onClick = { menu = false; change { it.color(clip.id, color) } }) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(Modifier.size(16.dp).background(swatch(color)))
                                            Text(color.name.lowercase().replaceFirstChar { it.uppercase() })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (opened || error) TextButton(onClick = { confirmErase = true }) { Text("Clear all saved items") }
        if (confirmErase) {
            Text("Delete all saved items?", style = MaterialTheme.typography.titleMedium)
            Text("This removes the local collection and its encryption key, not Android's current clipboard.")
            Row {
                TextButton(onClick = {
                    confirmErase = false
                    if (foreground()) {
                        try { store.erase(); close(); status = "Saved collection cleared" }
                        catch (_: Exception) { close(); error = true; status = "Clear not verified; retry." }
                    }
                }) { Text("Delete all") }
                TextButton(onClick = { confirmErase = false }) { Text("Cancel") }
            }
        }
    }

    private fun swatch(color: ClipColor): Color = when (color) {
        ClipColor.NONE -> Color(0xFF808080)
        ClipColor.RED -> Color(0xFFC65C61)
        ClipColor.AMBER -> Color(0xFFD69B38)
        ClipColor.GREEN -> Color(0xFF47986C)
        ClipColor.BLUE -> Color(0xFF527FC8)
        ClipColor.PURPLE -> Color(0xFF926AC8)
    }
}
