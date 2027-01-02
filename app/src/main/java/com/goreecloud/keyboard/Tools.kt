package com.goreecloud.keyboard

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goreecloud.keyboard.settings.Hand
import com.goreecloud.keyboard.settings.KeyShape
import com.goreecloud.keyboard.settings.KeyboardChoices
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.settings.Tool
import com.goreecloud.keyboard.surface.Glyph

internal fun glyph(tool: Tool): Glyph = when (tool) {
    Tool.COPIED -> Glyph.SAVED; Tool.EDIT -> Glyph.CURSOR; Tool.EMOJI -> Glyph.EMOJI; Tool.UNDO -> Glyph.UNDO; Tool.REDO -> Glyph.REDO
    Tool.ASK_AI -> Glyph.AI; Tool.TRANSLATE -> Glyph.GLOBE; Tool.SPEAK -> Glyph.MIC; Tool.SNIPPETS -> Glyph.SNIPPET; Tool.MY_WORDS -> Glyph.WORDS
    Tool.GRAMMAR -> Glyph.GRAMMAR; Tool.SWIPE -> Glyph.SWIPE; Tool.NUMBERS -> Glyph.NUMBERS; Tool.ONE_HAND -> Glyph.HAND; Tool.FLOATING -> Glyph.FLOAT
    Tool.SIZE -> Glyph.SIZE; Tool.THEMES -> Glyph.LOOK; Tool.PRIVATE -> Glyph.SHIELD; Tool.SEARCH -> Glyph.SEARCH; Tool.SETTINGS -> Glyph.SETTINGS
}

/** What a screen reader says: a little more than the short label. */
internal fun spoken(tool: Tool): String = when (tool) {
    Tool.COPIED -> "Saved items"; Tool.NUMBERS -> "Number row"; Tool.ONE_HAND -> "One-handed"; Tool.SPEAK -> "Voice typing"
    Tool.FLOATING -> "Floating keyboard"; Tool.PRIVATE -> "Private typing"; Tool.SEARCH -> "Search the web"; else -> tool.label
}

/** Null for a tool that is not a switch. */
internal fun isOn(tool: Tool, choices: KeyboardChoices): Boolean? = when (tool) {
    Tool.GRAMMAR -> choices.grammar; Tool.SWIPE -> choices.swipe; Tool.NUMBERS -> choices.numberRow
    Tool.ONE_HAND -> choices.hand != Hand.OFF; Tool.FLOATING -> choices.floating; Tool.PRIVATE -> choices.privately
    else -> null
}

/** A tool that only changes a setting. */
internal fun flip(tool: Tool, c: KeyboardChoices): KeyboardChoices = when (tool) {
    Tool.GRAMMAR -> c.copy(grammar = !c.grammar); Tool.SWIPE -> c.copy(swipe = !c.swipe); Tool.NUMBERS -> c.copy(numberRow = !c.numberRow)
    Tool.ONE_HAND -> c.copy(hand = if (c.hand == Hand.OFF) Hand.RIGHT else Hand.OFF); Tool.FLOATING -> c.copy(floating = !c.floating)
    Tool.PRIVATE -> c.copy(privately = !c.privately); else -> c
}

/** Moves [tool] to the place of [target]; the others close up. */
internal fun arrange(tools: List<Tool>, tool: Tool, target: Tool): List<Tool> {
    val at = tools.indexOf(target)
    return if (at < 0 || tool == target || tool !in tools) tools else (tools - tool).toMutableList().apply { add(at, tool) }
}

internal val KeyShape.radius: Dp get() = if (this == KeyShape.ROUND) 24.dp else 14.dp

/** The face of a letter key in the chosen shape. [filled] is for a key that is pressed or has a meaning of its own. */
internal fun Modifier.keyFace(colors: KeyboardColors, fill: Color, radius: Dp, filled: Boolean): Modifier = drawBehind {
    val corner = CornerRadius(minOf(radius.toPx(), size.minDimension / 2))
    if (filled || colors.shape == KeyShape.SOFT || colors.shape == KeyShape.ROUND) drawRoundRect(fill, cornerRadius = corner)
    else if (colors.shape == KeyShape.OUTLINE) {
        val line = 1.5.dp.toPx()
        drawRoundRect(colors.line, androidx.compose.ui.geometry.Offset(line / 2, line / 2), androidx.compose.ui.geometry.Size(size.width - line, size.height - line),
            CornerRadius((corner.x - line / 2).coerceAtLeast(0f)), Stroke(line))
    }
}

/** The line above a panel: the way back, its name and at most one action. */
@Composable internal fun PanelTitle(title: String, back: () -> Unit, backLabel: String = "Letters", action: String? = null, act: () -> Unit = {}) {
    val colors = LocalKeyboardColors.current
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(CircleShape).clickable(role = Role.Button, onClick = back)
            .clearAndSetSemantics { contentDescription = backLabel; role = Role.Button; onClick { back(); true } }, contentAlignment = Alignment.Center) {
            Glyph(Glyph.CARET_LEFT, colors.onKey, size = 22.dp)
        }
        Text(title, Modifier.weight(1f).padding(start = 6.dp), colors.onKey, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (action != null) Box(Modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button, onClick = act)
            .padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { Text(action, color = colors.onKey, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
    }
}

/** All tools in place of the letters. While they are [pinning], a tap puts a tool above the keys or takes it away. */
@Composable internal fun ToolsPanel(handler: KeyboardHandler, height: Dp, pinning: Boolean) {
    val choices = KeyboardSettings.choices
    val tools = if (pinning) choices.tools else choices.shownTools
    val rows = (tools.size + 4) / 5
    val tile = ((height - 4.dp) / rows.coerceAtLeast(1)).coerceIn(54.dp, 72.dp)
    LazyVerticalGrid(GridCells.Fixed(5), Modifier.fillMaxWidth().height(height)) {
        items(tools, key = { it.name }) { tool ->
            val pinned = tool in choices.pinnedTools
            ToolTile(tool, if (pinning) pinned else isOn(tool, choices), tile, faint = pinning && !pinned && choices.pinnedTools.size >= KeyboardChoices.MOST_PINS, marked = pinning && pinned,
                said = if (!pinning) spoken(tool) else if (pinned) "Unpin ${tool.label}" else "Pin ${tool.label}") {
                if (pinning) KeyboardSettings.change { it.pin(tool) } else handler.tool(tool)
            }
        }
    }
}

@Composable private fun ToolTile(tool: Tool, on: Boolean?, height: Dp, faint: Boolean, marked: Boolean, said: String, act: () -> Unit) {
    val colors = LocalKeyboardColors.current
    Box {
    Column(Modifier.fillMaxWidth().height(height).padding(2.dp).clip(RoundedCornerShape(15.dp)).background(if (on == true) colors.tint else Color.Transparent)
        .clickable(role = Role.Button, onClick = act)
        .clearAndSetSemantics {
            contentDescription = said; role = Role.Button; onClick { act(); true }
            if (on != null) { selected = on; stateDescription = if (on) "On" else "Off" }
        }, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        val ink = (if (on == true) colors.onTint else colors.onKey).copy(alpha = if (faint) .45f else 1f)
        Glyph(glyph(tool), ink, size = 22.dp)
        Spacer(Modifier.height(3.dp))
        FixedText(tool.label, 12.5.dp, ink, if (on == true) FontWeight.SemiBold else FontWeight.Normal)
    }
    if (marked) Glyph(Glyph.UNPIN, colors.onTint, Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 7.dp), size = 13.dp)
    }
}

/** A tool in the row above the keys. What lights up is smaller than what can be touched, so that it does not seem to reach the keys. */
@Composable internal fun RowTool(tool: Tool, choices: KeyboardChoices, modifier: Modifier, act: () -> Unit) =
    RowButton(glyph(tool), spoken(tool), isOn(tool, choices), modifier, act)

@Composable internal fun RowButton(glyph: Glyph, label: String, on: Boolean?, modifier: Modifier, act: () -> Unit) {
    val colors = LocalKeyboardColors.current
    val touch = remember { MutableInteractionSource() }
    Box(modifier.height(44.dp).clickable(touch, null, role = Role.Button, onClick = act)
        .clearAndSetSemantics { contentDescription = label; role = Role.Button; if (on != null) selected = on; onClick { act(); true } },
        contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 52.dp).fillMaxWidth().padding(horizontal = 3.dp).height(MarkHeight).clip(RoundedCornerShape(MarkHeight / 2))
            .background(if (on == true) colors.tint else Color.Transparent).indication(touch, LocalIndication.current), contentAlignment = Alignment.Center) {
            Glyph(glyph, if (on == true) colors.onTint else colors.onKey)
        }
    }
}
