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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
    private var view by mutableStateOf(ClipView.ALL)
    private var sort by mutableStateOf(ClipSort.MANUAL)
    private var query by mutableStateOf("")
    private var filter by mutableStateOf<ClipColor?>(null)

    fun close() {
        opened = false
        collection = ClipboardCollection()
        error = false
        status = ""
        confirmSave = false
        confirmErase = false
        query = ""
        filter = null
        view = ClipView.ALL
        sort = ClipSort.MANUAL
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

    private fun change(rejected: String = "Item not saved: empty, duplicate, unsupported, or collection full.",
        transform: (ClipboardCollection) -> ClipboardCollection?) {
        if (!opened || !foreground()) return
        try {
            // Reload before modifying; never save over unreadable state.
            val current = store.load().active(System.currentTimeMillis())
            val next = transform(current)
            if (next == null) { collection = current; status = rejected; return }
            store.save(next)
            collection = next
            status = "Saved locally"
        } catch (_: Exception) {
            close()
            error = true
            status = "Storage unavailable. Reopen to verify saved items."
        }
    }

    private fun moveVisible(id: String, offset: Int, selectedView: ClipView,
        selectedQuery: String, selectedColor: ClipColor?, neighborId: String) {
        if (sort != ClipSort.MANUAL || view != selectedView || query != selectedQuery || filter != selectedColor) return
        change("Order changed. Review the current items and try again.") { current ->
            current.move(id, offset, selectedView, selectedQuery, selectedColor, neighborId)
                .takeUnless { it === current }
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
        Text("Save selected plain text explicitly. Recent items expire after 24 hours. Pin to keep until removed; unpin to restart retention. No automatic history. Device sync is not available in this offline build.")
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
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ClipView.entries.forEach { v ->
                    FilterChip(selected = view == v, onClick = { view = v },
                        label = { Text(v.name.lowercase().replaceFirstChar { it.uppercase() }) })
                }
            }
            var showSort by remember { mutableStateOf(false) }
            var showColors by remember { mutableStateOf(false) }
            OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth(),
                label = { Text("Search titles and text") }, singleLine = true)
            TextButton(onClick = { showSort = !showSort }) { Text("Sort: ${sort.label}") }
            if (showSort) Column {
                ClipSort.entries.forEach { option ->
                    TextButton(onClick = { sort = option; showSort = false }) { Text(option.label) }
                }
            }
            TextButton(onClick = { showColors = !showColors }) { Text("Filter: ${filter?.name?.lowercase() ?: "All colors"}") }
            if (showColors) Column {
                TextButton(onClick = { filter = null; showColors = false }) { Text("All colors") }
                ClipColor.entries.forEach { option ->
                    TextButton(onClick = { filter = option; showColors = false }) {
                        Text(option.name.lowercase().replaceFirstChar { it.uppercase() })
                    }
                }
            }
            val selectedView = view
            val selectedQuery = query
            val selectedColor = filter
            val items = collection.visible(selectedView, sort, selectedQuery, selectedColor)
            if (items.isEmpty()) Text("No matching items")
            val manual = sort == ClipSort.MANUAL
            if (manual && (selectedQuery.isNotBlank() || selectedColor != null))
                Text("Move matching items without changing hidden item positions.")
            ClipboardMasonry {
                items.forEachIndexed { index, clip ->
                    key(clip.id) {
                        val label = clip.color.name.lowercase().replaceFirstChar { it.uppercase() }
                        var menu by remember { mutableStateOf(false) }
                        var editing by remember { mutableStateOf(false) }
                        var draft by remember { mutableStateOf(clip.title) }
                        OutlinedCard {
                            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.fillMaxWidth().height(4.dp).background(clipColor(clip.color)))
                                // One coherent accessibility summary links the visible
                                // ordinal, color, title and payload. Actions remain separate
                                // focusable controls; no dependence on virtual parent depth.
                                val summary = clipboardCardSummary(index, clip)
                                Column(Modifier.fillMaxWidth().clearAndSetSemantics {
                                    contentDescription = summary
                                }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Item ${index + 1} · $label", style = MaterialTheme.typography.labelMedium)
                                    Text("Title: ${clip.title}", style = MaterialTheme.typography.titleSmall)
                                    if (clip.pinned) Text("Pinned", style = MaterialTheme.typography.labelSmall)
                                    Text(clip.text, maxLines = 8, overflow = TextOverflow.Ellipsis)
                                }
                                TextButton(onClick = { draft = clip.title; editing = !editing }) { Text("Edit title") }
                                if (editing) {
                                    OutlinedTextField(draft, { draft = it.take(ClipboardCollection.MAX_TITLE) },
                                        Modifier.fillMaxWidth(), label = { Text("Item title") }, singleLine = true)
                                    TextButton(enabled = ClipboardCollection.validTitle(draft.trim()), onClick = {
                                        change { it.rename(clip.id, draft) }; editing = false
                                    }) { Text("Save title") }
                                    TextButton(onClick = { editing = false }) { Text("Cancel title edit") }
                                }
                                TextButton(onClick = { change { it.pin(clip.id, !clip.pinned, System.currentTimeMillis()) } }) {
                                    Text(if (clip.pinned) "Unpin" else "Pin until removed")
                                }
                                if (manual) {
                                    val previousId = items.getOrNull(index - 1)?.id
                                    val nextId = items.getOrNull(index + 1)?.id
                                    TextButton(enabled = previousId != null, onClick = {
                                        previousId?.let { moveVisible(clip.id, -1, selectedView, selectedQuery, selectedColor, it) }
                                    }) { Text("Move item ${index + 1} up") }
                                    TextButton(enabled = nextId != null, onClick = {
                                        nextId?.let { moveVisible(clip.id, 1, selectedView, selectedQuery, selectedColor, it) }
                                    }) { Text("Move item ${index + 1} down") }
                                }
                                TextButton(onClick = { menu = !menu }) { Text("Item ${index + 1} color: $label") }
                                if (menu) Column {
                                    ClipColor.entries.forEach { color ->
                                        TextButton(onClick = { menu = false; change { it.color(clip.id, color) } }) {
                                            Text(color.name.lowercase().replaceFirstChar { it.uppercase() })
                                        }
                                    }
                                }
                                TextButton(onClick = { copy(clip.id) }) { Text("Copy") }
                                TextButton(onClick = { change { it.remove(clip.id) } }) { Text("Remove") }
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
}


/** Bounded collection, measured staggered grid within the activity's scroll
 * container. Shortest-column placement, not equal-height rows. One column at
 * narrow widths or enlarged text. Source order remains the accessibility order.
 */
@Composable private fun ClipboardMasonry(content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    Layout(content = content, modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val gap = 8.dp.roundToPx()
        val columns = if (constraints.maxWidth >= 320.dp.roundToPx() && density.fontScale <= 1.3f) 2 else 1
        val width = (constraints.maxWidth - gap * (columns - 1)) / columns
        val heights = IntArray(columns)
        val placed = measurables.map { measurable ->
            val child = measurable.measure(Constraints.fixedWidth(width))
            val column = heights.indices.minBy { heights[it] }
            val y = heights[column]
            heights[column] += child.height + gap
            Triple(child, column * (width + gap), y)
        }
        val height = (heights.maxOrNull() ?: 0).let { (it - gap).coerceAtLeast(0) }
        layout(constraints.maxWidth, height) {
            placed.forEach { (child, x, y) -> child.placeRelative(x, y) }
        }
    }
}

/** The mark shown beside a saved item, in the app and in the keyboard. */
internal fun clipColor(color: ClipColor): Color = when (color) {
    ClipColor.NONE -> Color(0xFF808080)
    ClipColor.RED -> Color(0xFFC65C61)
    ClipColor.AMBER -> Color(0xFFD69B38)
    ClipColor.GREEN -> Color(0xFF47986C)
    ClipColor.BLUE -> Color(0xFF527FC8)
    ClipColor.PURPLE -> Color(0xFF926AC8)
}
