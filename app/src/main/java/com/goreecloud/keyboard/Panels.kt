package com.goreecloud.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.goreecloud.keyboard.surface.Glyph
import com.goreecloud.keyboard.surface.KeyBox
import com.goreecloud.keyboard.surface.KeyGrid
import com.goreecloud.keyboard.surface.KeyKind

/** Emoji in place of the letters. The keyboard keeps its height, so the page above does not jump. */
@Composable internal fun KeyboardPanel(screen: KeyboardScreen, handler: KeyboardHandler, height: Dp, keyHeight: Dp) {
    val colors = LocalKeyboardColors.current
    Column(Modifier.fillMaxWidth().height(height)) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 4.dp)) {
            EmojiPanel(screen, handler)
        }
        Row(Modifier.fillMaxWidth().padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            BarKey(Modifier.weight(3f), keyHeight, "Letters", colors.special, { handler.panel(Panel.NONE) }) { FixedText("ABC", 15.dp, colors.onKey) }
            BarKey(Modifier.weight(9f), keyHeight, "Space", colors.key, { handler.key(barKey(KeyGrid.SPACE, KeyKind.SPACE)) }) { FixedText("Space", 13.dp, colors.soft) }
            BarKey(Modifier.weight(3f), keyHeight, "Delete", colors.special, { handler.key(barKey(KeyGrid.DELETE, KeyKind.DELETE)) }) { Glyph(Glyph.DELETE, colors.onKey) }
        }
    }
}

private fun barKey(id: String, kind: KeyKind) = KeyBox(id, kind, 0f, 0f, 1f, 1f)

@Composable private fun BarKey(modifier: Modifier, height: Dp, label: String, fill: androidx.compose.ui.graphics.Color, act: () -> Unit, face: @Composable () -> Unit) {
    Box(modifier.height(height).clip(RoundedCornerShape(LocalKeyboardColors.current.shape.radius)).background(fill).clickable(role = Role.Button, onClick = act)
        .clearAndSetSemantics { contentDescription = label; role = Role.Button; onClick { act(); true } },
        contentAlignment = Alignment.Center) { face() }
}

@Composable private fun EmojiPanel(screen: KeyboardScreen, handler: KeyboardHandler) {
    val colors = LocalKeyboardColors.current
    val catalog = screen.emoji
    val recent = remember { screen.recent }
    LazyVerticalGrid(GridCells.Adaptive(44.dp), Modifier.fillMaxSize()) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(22.dp)).background(colors.key)
                .clickable(role = Role.Button) { handler.panel(Panel.EMOJI_SEARCH) }.padding(horizontal = 16.dp)
                .clearAndSetSemantics { contentDescription = "Search emoji"; role = Role.Button; onClick { handler.panel(Panel.EMOJI_SEARCH); true } },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Glyph(Glyph.SEARCH, colors.soft, size = 20.dp)
                FixedText("Search emoji", 16.dp, colors.soft)
            }
        }
        section("Recent", recent, handler)
        catalog?.groups?.forEach { group -> section(group.name, group.emoji.map { it.text }, handler) }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.section(name: String, emoji: List<String>, handler: KeyboardHandler) {
    item(span = { GridItemSpan(maxLineSpan) }) {
        FixedText(name, 13.dp, LocalKeyboardColors.current.soft, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp))
    }
    items(emoji) { text -> EmojiKey(text, handler) }
}

@Composable private fun EmojiKey(text: String, handler: KeyboardHandler, modifier: Modifier = Modifier) {
    Box(modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { handler.emoji(text) },
        contentAlignment = Alignment.Center) { FixedText(text, 27.dp, LocalKeyboardColors.current.onKey) }
}

/** While someone searches, the letters stay below and this row shows what they typed and what it finds. */
@Composable internal fun RowScope.EmojiSearchRow(screen: KeyboardScreen, handler: KeyboardHandler) {
    val colors = LocalKeyboardColors.current
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { handler.panel(Panel.EMOJI) }
        .clearAndSetSemantics { contentDescription = "Back to emoji"; role = Role.Button; onClick { handler.panel(Panel.EMOJI); true } },
        contentAlignment = Alignment.Center) { Glyph(Glyph.BACK, colors.onKey) }
    Box(Modifier.widthIn(max = 140.dp).height(38.dp).clip(RoundedCornerShape(19.dp)).background(colors.key)
        .padding(horizontal = 14.dp).clearAndSetSemantics { contentDescription = "Emoji search: ${screen.query}" },
        contentAlignment = Alignment.CenterStart) {
        FixedText(screen.query.ifEmpty { "Type a word" }, 15.dp, if (screen.query.isEmpty()) colors.soft else colors.onKey)
    }
    val found = remember(screen.query, screen.emoji) { screen.emoji?.search(screen.query).orEmpty() }
    if (found.isEmpty()) FixedText(if (screen.query.isEmpty()) "" else "No emoji for that word", 14.dp, colors.soft, modifier = Modifier.padding(start = 12.dp).weight(1f))
    else Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 6.dp)) {
        found.forEach { EmojiKey(it, handler, Modifier.width(44.dp)) }
    }
}
