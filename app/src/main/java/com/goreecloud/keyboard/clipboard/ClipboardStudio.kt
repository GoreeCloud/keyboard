package com.goreecloud.keyboard.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goreecloud.keyboard.GlyphButton
import com.goreecloud.keyboard.LocalKeyboardColors
import com.goreecloud.keyboard.MainButton
import com.goreecloud.keyboard.PanelText
import com.goreecloud.keyboard.Pill
import com.goreecloud.keyboard.SoftButton
import com.goreecloud.keyboard.clipShade
import com.goreecloud.keyboard.kindGlyph
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.surface.Glyph

/** The person's copied and saved text in settings. The keyboard takes in copied text by itself; see KeyboardService.keepCopy. */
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
    /** The item that the keyboard asked to edit. */
    private var wanted by mutableStateOf<String?>(null)

    fun want(id: String?) { wanted = id }
    /** Opens the list as soon as this page is really in front. Before that, nothing is read. */
    fun show() { if (!opened && !error) open() }
    /** Only for a page of this app, never for another one. */
    fun text(id: String): String? = if (!foreground()) null else runCatching { store.load().active(System.currentTimeMillis()).items.find { it.id == id }?.text }.getOrNull()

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

    @OptIn(ExperimentalLayoutApi::class)
    @Composable fun Panel() {
        val colors = LocalKeyboardColors.current
        val keeps = KeyboardSettings.choices.history
        PanelText(if (keeps) "What you copy on this phone waits here and in the keyboard, ready to paste with one tap. It leaves after 10 minutes unless you pin it. It is encrypted and stays on this phone."
            else "Save copied text here and paste it from the keyboard with one tap. It leaves after 10 minutes unless you pin it. It is encrypted and stays on this phone.")
        if (status.isNotEmpty()) PanelText(status, strong = true)
        LaunchedEffect(Unit) { show() }
        if (!opened) {
            MainButton("Open saved clipboard", Modifier.fillMaxWidth()) { open() }
        } else {
            // By hand only while nothing is kept by itself.
            if (keeps) Unit
            else if (!confirmSave) MainButton("Save current clipboard", Modifier.fillMaxWidth()) { confirmSave = true }
            // Inline confirmation retains the Activity's actual window focus for
            // foreground-only clipboard access and avoids dialog-focus races.
            else {
                PanelText("Save what you copied last? Do not save passwords, codes or payment details. Keyboard cannot always tell that text is sensitive.", strong = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("Save text") { confirmSave = false; saveCurrent() }
                    TextButton(onClick = { confirmSave = false }) { Text("Cancel") }
                }
            }
            PanelText("${collection.items.size} of ${ClipboardCollection.MAX_ITEMS} items")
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
            if (collection.items.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(colors.raised).padding(horizontal = 18.dp),
                    contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Search saved items", Modifier.clearAndSetSemantics { }, colors.soft, fontSize = 16.sp)
                    BasicTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth().semantics { contentDescription = "Search titles and text" },
                        textStyle = TextStyle(colors.onKey, fontSize = 16.sp), singleLine = true, cursorBrush = SolidColor(colors.accent))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ClipView.entries.forEach { v -> Pill(name(v.name), view == v) { view = v } }
                }
            }
            var showSort by remember { mutableStateOf(false) }
            var showColors by remember { mutableStateOf(false) }
            if (collection.items.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { showSort = !showSort; showColors = false }) { Text("Sort: ${sort.label}") }
                TextButton(onClick = { showColors = !showColors; showSort = false }) { Text("Filter: ${filter?.name?.lowercase() ?: "All colors"}") }
            }
            if (showSort) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ClipSort.entries.forEach { option -> Pill(option.label, sort == option) { sort = option; showSort = false } }
            }
            if (showColors) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("All colors", filter == null) { filter = null; showColors = false }
                ClipColor.entries.forEach { option -> Pill(name(option.name), filter == option, clipColor(option)) { filter = option; showColors = false } }
            }
            val selectedView = view
            val selectedQuery = query
            val selectedColor = filter
            val items = collection.visible(selectedView, sort, selectedQuery, selectedColor)
            if (items.isEmpty()) PanelText(if (collection.items.isEmpty()) "Nothing saved yet." else "No matching items")
            val manual = sort == ClipSort.MANUAL
            if (manual && (selectedQuery.isNotBlank() || selectedColor != null))
                PanelText("Move matching items without changing hidden item positions.")
            ClipboardMasonry {
                items.forEachIndexed { index, clip ->
                    key(clip.id) {
                        val label = name(clip.color.name)
                        var menu by remember { mutableStateOf(false) }
                        var editing by remember { mutableStateOf(false) }
                        var draft by remember { mutableStateOf(clip.title) }
                        var actions by remember { mutableStateOf(wanted == clip.id) }
                        var writing by remember { mutableStateOf(if (wanted == clip.id) clip.text else null) }
                        LaunchedEffect(Unit) { if (wanted == clip.id) wanted = null }
                        val shade = clipShade(clip.color, colors.dark)
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(shade.first)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            // One coherent accessibility summary links the visible
                            // ordinal, color, title and payload. Actions remain separate
                            // focusable controls; no dependence on virtual parent depth.
                            val summary = clipboardCardSummary(index, clip)
                            Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = summary }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(Modifier.padding(end = 30.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Glyph(if (clip.pinned) Glyph.PIN else kindGlyph(clip.text), shade.second, size = 18.dp)
                                    Text(clip.title, Modifier.weight(1f), shade.second, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Text(clip.text, color = colors.onKey, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 8, overflow = TextOverflow.Ellipsis)
                            }
                            writing?.let { text ->
                                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.page).padding(12.dp, 10.dp)) {
                                    BasicTextField(text, { writing = it.take(ClipboardCollection.MAX_CHARS) }, Modifier.fillMaxWidth().heightIn(max = 220.dp).semantics { contentDescription = "Item text" },
                                        textStyle = TextStyle(colors.onKey, fontSize = 15.sp, lineHeight = 20.sp), cursorBrush = SolidColor(colors.accent))
                                }
                                FlowRow {
                                    TextButton(enabled = ClipboardCollection.validText(text), onClick = { change("Not saved. Another item may have the same text.") { it.edit(clip.id, text) }; writing = null }) { Text("Save text change") }
                                    TextButton(onClick = { writing = null }) { Text("Cancel text change") }
                                }
                            }
                            if (editing) {
                                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.page).padding(12.dp, 10.dp)) {
                                    BasicTextField(draft, { draft = it.take(ClipboardCollection.MAX_TITLE) }, Modifier.fillMaxWidth().semantics { contentDescription = "Item title" },
                                        textStyle = TextStyle(colors.onKey, fontSize = 15.sp), singleLine = true, cursorBrush = SolidColor(colors.accent))
                                }
                                FlowRow {
                                    TextButton(enabled = ClipboardCollection.validTitle(draft.trim()), onClick = {
                                        change { it.rename(clip.id, draft) }; editing = false
                                    }) { Text("Save title") }
                                    TextButton(onClick = { editing = false }) { Text("Cancel title edit") }
                                }
                            }
                            if (actions) FlowRow {
                                GlyphButton(Glyph.COPY, "Copy") { copy(clip.id) }
                                GlyphButton(if (clip.pinned) Glyph.UNPIN else Glyph.PIN, if (clip.pinned) "Unpin" else "Pin until removed") {
                                    change { it.pin(clip.id, !clip.pinned, System.currentTimeMillis()) }
                                }
                                GlyphButton(Glyph.EDIT, "Edit text") { writing = if (writing == null) clip.text else null }
                                GlyphButton(Glyph.LINES, "Edit title") { draft = clip.title; editing = !editing }
                                GlyphButton(Glyph.COLOR, "Item ${index + 1} color: $label", tint = clipColor(clip.color)) { menu = !menu }
                                if (manual) {
                                    val previousId = items.getOrNull(index - 1)?.id
                                    val nextId = items.getOrNull(index + 1)?.id
                                    GlyphButton(Glyph.UP, "Move item ${index + 1} up", previousId != null) {
                                        previousId?.let { moveVisible(clip.id, -1, selectedView, selectedQuery, selectedColor, it) }
                                    }
                                    GlyphButton(Glyph.DOWN, "Move item ${index + 1} down", nextId != null) {
                                        nextId?.let { moveVisible(clip.id, 1, selectedView, selectedQuery, selectedColor, it) }
                                    }
                                }
                                GlyphButton(Glyph.REMOVE, "Remove") { change { it.remove(clip.id) } }
                            }
                            if (menu && actions) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                ClipColor.entries.forEach { color ->
                                    GlyphButton(Glyph.COLOR, name(color.name), tint = clipColor(color)) { menu = false; change { it.color(clip.id, color) } }
                                }
                            }
                        }
                        Box(Modifier.align(Alignment.TopEnd)) { GlyphButton(Glyph.MORE, "Menu of item ${index + 1}", tint = shade.second) { actions = !actions } }
                        }
                    }
                }
            }
        }
        if (opened || error) {
            if (!confirmErase) TextButton(onClick = { confirmErase = true }) { Text("Clear all saved items") }
            else {
                PanelText("Delete all saved items and their key? What you copied last in Android stays.", strong = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("Delete all") {
                        confirmErase = false
                        if (foreground()) {
                            try { store.erase(); close(); status = "Saved collection cleared" }
                            catch (_: Exception) { close(); error = true; status = "Clear not verified; retry." }
                        }
                    }
                    TextButton(onClick = { confirmErase = false }) { Text("Cancel") }
                }
            }
        }
    }

    private fun name(value: String) = value.lowercase().replaceFirstChar { it.uppercase() }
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
