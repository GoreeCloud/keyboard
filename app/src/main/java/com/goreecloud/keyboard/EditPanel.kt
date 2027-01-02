package com.goreecloud.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.surface.Glyph
import com.goreecloud.keyboard.surface.TouchTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the editing panel can do to the text box that has focus. */
internal enum class EditorTool(val label: String, val glyph: Glyph? = null, val text: String? = null, val needsSelection: Boolean = false, val repeats: Boolean = false) {
    LINE_START("Start of the line", Glyph.LINE_START), UP("Up", Glyph.CARET_UP, repeats = true), LINE_END("End of the line", Glyph.LINE_END),
    SELECT_ALL("Select all", text = "All"), UNDO("Undo", Glyph.UNDO),
    LEFT("Left", Glyph.CARET_LEFT, repeats = true), SELECT("Select with the arrows", text = "Select"), RIGHT("Right", Glyph.OPEN_SMALL, repeats = true),
    CUT("Cut", text = "Cut", needsSelection = true), COPY("Copy", text = "Copy", needsSelection = true),
    WORD_LEFT("One word left", Glyph.WORD_LEFT, repeats = true), DOWN("Down", Glyph.CARET_DOWN, repeats = true), WORD_RIGHT("One word right", Glyph.WORD_RIGHT, repeats = true),
    PASTE("Paste", text = "Paste"),
    LETTERS("Letters", text = "ABC"), SPACE("Space", text = "English"), DELETE("Delete", Glyph.DELETE, repeats = true), ACTION("Enter"),
}

private enum class Face { KEY, SIDE, MAIN }
private val Gap = 5.dp

/** The approved editing panel. It takes exactly the place of the keys, so the keyboard does not change its height. */
@Composable internal fun EditPanel(screen: KeyboardScreen, handler: KeyboardHandler, height: Dp) {
    val generation = screen.session.generation
    BoxWithConstraints(Modifier.fillMaxWidth().height(height).padding(bottom = 7.dp)) {
        val unit = (maxWidth - Gap * 4) / 5
        // A wide key also takes the space between its two columns, so that the columns stay in line.
        @Composable fun tool(tool: EditorTool, face: Face = Face.SIDE, columns: Int = 1) =
            EditKey(tool, face, unit * columns + Gap * (columns - 1), on = tool == EditorTool.SELECT && screen.selecting, off = tool.needsSelection && !screen.hasSelection,
                label = if (tool == EditorTool.ACTION) screen.session.policy.actionLabel else tool.label) { handler.edit(generation, tool) }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            @Composable fun line(content: @Composable () -> Unit) =
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(Gap)) { content() }
            line { tool(EditorTool.LINE_START); tool(EditorTool.UP, Face.KEY); tool(EditorTool.LINE_END); tool(EditorTool.SELECT_ALL); tool(EditorTool.UNDO) }
            line { tool(EditorTool.LEFT, Face.KEY); tool(EditorTool.SELECT, Face.KEY); tool(EditorTool.RIGHT, Face.KEY); tool(EditorTool.CUT); tool(EditorTool.COPY) }
            line { tool(EditorTool.WORD_LEFT); tool(EditorTool.DOWN, Face.KEY); tool(EditorTool.WORD_RIGHT); tool(EditorTool.PASTE, columns = 2) }
            line { tool(EditorTool.LETTERS); tool(EditorTool.SPACE, Face.KEY, 2); tool(EditorTool.DELETE); tool(EditorTool.ACTION, Face.MAIN) }
        }
    }
}

@Composable private fun EditKey(tool: EditorTool, face: Face, width: Dp, on: Boolean, off: Boolean, label: String, act: () -> Unit) {
    val colors = LocalKeyboardColors.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(act)
    val idle by rememberUpdatedState(off)
    var down by remember { mutableStateOf(false) }
    val lit = on || down && !off
    val fill = when { face == Face.MAIN -> colors.accent; lit -> colors.tint; face == Face.KEY -> colors.key; else -> colors.special }
    val ink = when { face == Face.MAIN -> colors.onAccent; off -> colors.soft; lit -> colors.onTint; else -> colors.onKey }
    val corner = if (face == Face.MAIN) 23.dp else 12.dp
    Box(Modifier.width(width).fillMaxHeight()
        .drawBehind { if (face == Face.KEY && !lit) drawRoundRect(colors.keyEdge, Offset(0f, 1.dp.toPx()), size, CornerRadius(corner.toPx())) }
        .clip(RoundedCornerShape(corner)).background(fill)
        .then(if (on) Modifier.border(2.dp, colors.accent, RoundedCornerShape(corner)) else Modifier)
        .pointerInput(tool) {
            detectTapGestures(onPress = {
                if (idle) return@detectTapGestures
                down = true
                if (KeyboardSettings.choices.buzz) view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                var repeated = false
                val hold = if (!tool.repeats) null else scope.launch {
                    delay(TouchTracker.HOLD_MS)
                    while (true) { repeated = true; latest(); delay(TouchTracker.REPEAT_MS) }
                }
                try { if (tryAwaitRelease() && !repeated) latest() } finally { hold?.cancel(); down = false }
            })
        }
        .clearAndSetSemantics {
            contentDescription = label; role = Role.Button; selected = on
            if (off) disabled() else onClick { latest(); true }
        }, contentAlignment = Alignment.Center) {
        val glyph = if (tool == EditorTool.ACTION) actionGlyph(label) else tool.glyph
        if (glyph != null) Glyph(glyph, ink, size = 22.dp)
        else FixedText(tool.text.orEmpty(), 14.dp, ink, if (on) FontWeight.SemiBold else FontWeight.Medium)
    }
}
