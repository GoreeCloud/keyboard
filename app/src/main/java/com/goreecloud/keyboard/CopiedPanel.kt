package com.goreecloud.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goreecloud.keyboard.clipboard.ClipColor
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.snippets.Snippet
import com.goreecloud.keyboard.surface.Glyph
import kotlinx.coroutines.delay

/** What the menu of a copied item can do. */
internal enum class ClipAction { PIN, EDIT, COPY, SHARE, OPEN, JOIN, SNIPPET, DELETE }

/** The pale shade of a kind of text and the strong one that stands on it, in both lights. */
internal fun clipShade(color: ClipColor, dark: Boolean): Pair<Color, Color> = when (color) {
    ClipColor.NONE -> if (dark) Color(0xFF2D3033) to Color(0xFFC3CBD2) else Color(0xFFECEFF2) to Color(0xFF4A5158)
    ClipColor.RED -> if (dark) Color(0xFF43222A) to Color(0xFFFFB3C0) else Color(0xFFFCE3E7) to Color(0xFF97243B)
    ClipColor.AMBER -> if (dark) Color(0xFF3D2F14) to Color(0xFFFFD485) else Color(0xFFFDEECD) to Color(0xFF774A00)
    ClipColor.GREEN -> if (dark) Color(0xFF1B3626) to Color(0xFF9FE0B5) else Color(0xFFDDF3E3) to Color(0xFF1C6336)
    ClipColor.BLUE -> if (dark) Color(0xFF1C2D47) to Color(0xFFA9CBFF) else Color(0xFFE1ECFC) to Color(0xFF1B4F9F)
    ClipColor.PURPLE -> if (dark) Color(0xFF2E2745) to Color(0xFFCDBFFF) else Color(0xFFEBE6FB) to Color(0xFF51329B)
}
private val OnLight = Color(0xFF1A1C1E)
private val OnDark = Color(0xFFF4F5F7)

internal fun kindGlyph(text: String): Glyph = when (ClipColor.of(text)) {
    ClipColor.BLUE -> Glyph.LINK; ClipColor.GREEN -> if ('@' in text) Glyph.LINK else Glyph.PHONE; ClipColor.AMBER -> Glyph.NUMBER; else -> Glyph.LINES
}

/** "9 min" until an item leaves. Never less than one minute, because an item is gone when its time is over. */
internal fun timeLeft(expiresAt: Long, now: Long): String = "${((expiresAt - now + 59_999) / 60_000).coerceAtLeast(1)} min"

/** One tap uses the text. Holding it opens its menu, like the three dots. */
@Composable private fun Card(shade: Pair<Color, Color>, mark: Glyph, line: String, text: String, said: String, use: () -> Unit, more: (() -> Unit)?) {
    val colors = LocalKeyboardColors.current
    val body = if (colors.dark) OnDark else OnLight
    Box(Modifier.fillMaxWidth().height(109.dp).clip(RoundedCornerShape(18.dp)).background(shade.first)
        .combinedClickable(role = Role.Button, onClickLabel = "Paste", onLongClickLabel = if (more == null) null else "Pin, copy or delete", onLongClick = more, onClick = use)
        .semantics { contentDescription = said }) {
        Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 12.dp)) {
            Row(Modifier.fillMaxWidth().height(42.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Glyph(mark, shade.second, size = 20.dp)
                Text(line, color = shade.second, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(text, Modifier.clearAndSetSemantics { }, body, fontSize = 15.5.sp, lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (more != null) Box(Modifier.align(Alignment.TopEnd).size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = more)
            .clearAndSetSemantics { contentDescription = "Menu for: ${text.take(60)}"; role = Role.Button; onClick { more(); true } }, contentAlignment = Alignment.Center) {
            Glyph(Glyph.MORE, shade.second, size = 20.dp)
        }
    }
}

@Composable private fun Cards(content: androidx.compose.foundation.lazy.grid.LazyGridScope.() -> Unit) =
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)), verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

@Composable internal fun CopiedPanel(screen: KeyboardScreen, handler: KeyboardHandler, height: Dp) {
    val dark = LocalKeyboardColors.current.dark
    Box(Modifier.fillMaxWidth().height(height).padding(bottom = 4.dp)) {
        when (val state = screen.saved) {
            SavedState.Loading -> Unit
            SavedState.Locked -> PanelMessage("Unlock the phone first", "What you copied stays hidden while the phone is locked.")
            SavedState.Unavailable -> PanelMessage("Your copied text cannot be opened.", "Open settings to check it. Nothing was changed.", "Open settings") { handler.open(Page.SAVED) }
            is SavedState.Ready -> if (state.items.isEmpty())
                if (KeyboardSettings.choices.history && !KeyboardSettings.choices.privately) PanelMessage("Nothing copied yet", "What you copy appears here to paste with one tap. It leaves after 10 minutes unless you pin it.")
                else PanelMessage("Nothing is kept now", if (KeyboardSettings.choices.privately) "Private typing is on." else "Keeping what you copy is turned off.", "Open settings") { handler.open(Page.SAVED) }
            else {
                val now by produceState(System.currentTimeMillis()) { while (true) { delay(5_000); value = System.currentTimeMillis() } }
                Cards {
                    items(state.items, key = { it.id }) { clip ->
                        val line = if (clip.pinned) "Pinned" else timeLeft(clip.expiresAt, now)
                        val joining = screen.joining != null
                        Card(clipShade(clip.color, dark), if (clip.pinned) Glyph.PIN else kindGlyph(clip.text), line, clip.text,
                            (if (joining) "Add to: " else "") + clip.text, { if (joining) handler.join(clip) else handler.paste(clip) },
                            if (joining) null else ({ handler.clip(clip) }))
                    }
                }
            }
        }
    }
}

@Composable internal fun SnippetPanel(handler: KeyboardHandler, snippets: List<Snippet>?, height: Dp) {
    val dark = LocalKeyboardColors.current.dark
    Box(Modifier.fillMaxWidth().height(height).padding(bottom = 4.dp)) {
        when {
            snippets == null -> PanelMessage("Your snippets cannot be opened.", "Open settings to check them. Nothing was changed.", "Open settings") { handler.open(Page.SNIPPETS) }
            snippets.isEmpty() -> PanelMessage("No snippets yet", "A snippet turns a few letters into a whole text, such as “omw” into “I am on my way.”", "Add a snippet") { handler.open(Page.SNIPPETS) }
            else -> Cards { items(snippets, key = { it.short }) { one -> Card(clipShade(ClipColor.PURPLE, dark), Glyph.SNIPPET, one.short, one.text, "${one.short}: ${one.text}", { handler.write(one.text) }, null) } }
        }
    }
}

/** The menu of one copied item, in place of the list. */
@Composable internal fun ClipMenu(screen: KeyboardScreen, handler: KeyboardHandler, height: Dp) {
    val colors = LocalKeyboardColors.current
    val clip = (screen.saved as? SavedState.Ready)?.items?.find { it.id == screen.clip } ?: return
    val shade = clipShade(clip.color, colors.dark)
    Column(Modifier.fillMaxWidth().height(height).padding(bottom = 4.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(16.dp)).background(shade.first).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
            Text(clip.text.replace('\n', ' '), color = if (colors.dark) OnDark else OnLight, fontSize = 15.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Color", Modifier.weight(1f).padding(start = 12.dp), colors.onKey, fontSize = 15.sp)
            listOf(ClipColor.PURPLE, ClipColor.BLUE, ClipColor.GREEN, ClipColor.AMBER, ClipColor.RED).forEach { color ->
                val on = color == clip.color
                val name = if (color == ClipColor.RED) "Rose" else color.name.lowercase().replaceFirstChar { it.uppercase() }
                Box(Modifier.size(46.dp, 44.dp).clickable(role = Role.RadioButton) { handler.recolor(clip, color) }
                    .clearAndSetSemantics { contentDescription = name; role = Role.RadioButton; selected = on; onClick { handler.recolor(clip, color); true } }, contentAlignment = Alignment.Center) {
                    if (on) Box(Modifier.size(34.dp).border(2.5.dp, colors.onKey, CircleShape))
                    // The strong shade of the light look is too dark on a dark board.
                    Box(Modifier.size(24.dp).clip(CircleShape).background(clipShade(color, colors.dark).second))
                }
            }
        }
        val many = ((screen.saved as SavedState.Ready).items.size) > 1
        listOf(listOf(ClipAction.PIN, ClipAction.EDIT, ClipAction.COPY, ClipAction.SHARE), listOf(ClipAction.OPEN, ClipAction.JOIN, ClipAction.SNIPPET, ClipAction.DELETE)).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                line.forEach { action ->
                    val (mark, label) = when (action) {
                        ClipAction.PIN -> if (clip.pinned) Glyph.UNPIN to "Unpin" else Glyph.PIN to "Pin"
                        ClipAction.EDIT -> Glyph.EDIT to "Edit"; ClipAction.COPY -> Glyph.COPY to "Copy"; ClipAction.SHARE -> Glyph.SHARE to "Share"
                        ClipAction.OPEN -> Glyph.OUT to "Open"; ClipAction.JOIN -> Glyph.JOIN to "Add to"
                        ClipAction.SNIPPET -> Glyph.STAR to "Snippet"; ClipAction.DELETE -> Glyph.REMOVE to "Delete"
                    }
                    val can = action != ClipAction.JOIN || many
                    val ink = if (action == ClipAction.DELETE) (if (colors.dark) clipShade(ClipColor.RED, true).second else clipShade(ClipColor.RED, false).second) else colors.onKey
                    Column(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(15.dp)).background(if (colors.key == colors.board) colors.special else colors.key)
                        .clickable(can, role = Role.Button) { handler.act(action, clip) }
                        .clearAndSetSemantics { contentDescription = label; role = Role.Button; if (can) onClick { handler.act(action, clip); true } else disabled() },
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Glyph(mark, ink.copy(alpha = if (can) 1f else .4f), size = 21.dp)
                        Spacer(Modifier.height(2.dp))
                        FixedText(label, 13.dp, ink.copy(alpha = if (can) 1f else .4f))
                    }
                }
            }
        }
    }
}

@Composable internal fun PanelMessage(title: String, text: String, action: String? = null, act: () -> Unit = {}) {
    val colors = LocalKeyboardColors.current
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = colors.onKey, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(text, Modifier.padding(top = 4.dp, bottom = 12.dp), colors.soft, fontSize = 14.5.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
        if (action != null) Box(Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(colors.tint).clickable(role = Role.Button, onClick = act)
            .padding(horizontal = 20.dp), contentAlignment = Alignment.Center) { Text(action, color = colors.onTint, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
    }
}
