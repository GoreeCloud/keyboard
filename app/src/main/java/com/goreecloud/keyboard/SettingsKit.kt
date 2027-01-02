package com.goreecloud.keyboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goreecloud.keyboard.surface.Glyph

/** One settings page: its name beside the way back, then a flat list. No cards. */
@Composable internal fun SettingsPage(title: String, back: () -> Unit, side: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalKeyboardColors.current
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp).heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = back).semantics { contentDescription = "Back" },
                contentAlignment = Alignment.Center) { Glyph(Glyph.CARET_LEFT, colors.onKey) }
            Text(title, Modifier.weight(1f).padding(horizontal = 6.dp).semantics { heading() },
                colors.onKey, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.2).sp, lineHeight = 27.sp)
            side?.invoke()
        }
        content()
        Spacer(Modifier.height(28.dp))
    }
}

@Composable internal fun SettingRow(glyph: Glyph?, title: String, detail: String? = null, onClick: (() -> Unit)? = null) {
    val colors = LocalKeyboardColors.current
    Row(Modifier.fillMaxWidth().then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
        .heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        RowText(glyph, title, detail)
        if (onClick != null) Glyph(Glyph.OPEN, colors.soft, size = 18.dp)
    }
}

@Composable internal fun SwitchRow(glyph: Glyph?, title: String, detail: String? = null, on: Boolean, change: (Boolean) -> Unit) {
    val colors = LocalKeyboardColors.current
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change)
        .heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        RowText(glyph, title, detail)
        Track(on, Modifier.padding(start = 12.dp))
    }
}

@Composable private fun Track(on: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalKeyboardColors.current
    val track by animateColorAsState(if (on) colors.accent else if (colors.dark) Color(0xFF555C63) else Color(0xFF7A828A), label = "track")
    val place by animateDpAsState(if (on) 24.dp else 4.dp, label = "thumb")
    Box(modifier.size(52.dp, 32.dp).clip(RoundedCornerShape(16.dp)).background(track)) {
        Box(Modifier.offset(place, 4.dp).size(24.dp).clip(CircleShape).background(if (on) colors.onAccent else Color.White))
    }
}

/** A switch without a line of its own. */
@Composable internal fun Toggle(on: Boolean, label: String, change: (Boolean) -> Unit) {
    Box(Modifier.size(62.dp, 48.dp).toggleable(on, role = Role.Switch, onValueChange = change).semantics { contentDescription = label }, contentAlignment = Alignment.Center) { Track(on) }
}

@Composable private fun RowScope.RowText(glyph: Glyph?, title: String, detail: String?) {
    val colors = LocalKeyboardColors.current
    if (glyph != null) { Glyph(glyph, colors.onKey, size = 24.dp); Spacer(Modifier.width(16.dp)) }
    Column(Modifier.weight(1f)) {
        Text(title, color = colors.onKey, fontSize = 16.5.sp, lineHeight = 21.sp)
        if (detail != null) Text(detail, color = colors.soft, fontSize = 14.sp, lineHeight = 19.sp)
    }
}

/** A few named choices side by side. They wrap when the text is large. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun <T> ChoiceRow(title: String, choices: List<Pair<T, String>>, chosen: T, choose: (T) -> Unit) {
    val colors = LocalKeyboardColors.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp)) {
        Text(title, Modifier.semantics { heading() }, colors.onKey, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { (value, label) ->
                val on = value == chosen
                Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(if (on) colors.tint else colors.raised)
                    .selectable(on, role = Role.RadioButton) { choose(value) }.padding(horizontal = 17.dp), contentAlignment = Alignment.Center) {
                    Text(label, color = if (on) colors.onTint else colors.onKey, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable internal fun MainButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalKeyboardColors.current
    Box(modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(if (enabled) colors.accent else colors.special)
        .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Text(label, color = if (enabled) colors.onAccent else colors.soft, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable internal fun SoftButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalKeyboardColors.current
    Box(modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(colors.tint)
        .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
        Text(label, color = if (enabled) colors.onTint else colors.soft, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

/** A choice that undoes or stops something. */
@Composable internal fun QuietButton(label: String, said: String = label, onClick: () -> Unit) {
    val colors = LocalKeyboardColors.current
    Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(colors.raised).clickable(role = Role.Button, onClick = onClick)
        .semantics { contentDescription = said }.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) { Text(label, color = colors.onKey, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
}

@Composable internal fun PageText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(horizontal = 18.dp, vertical = 6.dp), LocalKeyboardColors.current.soft, fontSize = 15.sp, lineHeight = 21.5.sp)
}

@Composable internal fun PageHeading(text: String) {
    Text(text, Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 2.dp).semantics { heading() },
        LocalKeyboardColors.current.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
}

/** A named action as a small round glyph, for tight places. The name is spoken and never only a picture for a screen reader. */
@Composable internal fun GlyphButton(glyph: Glyph, label: String, enabled: Boolean = true, tint: androidx.compose.ui.graphics.Color? = null, onClick: () -> Unit) {
    val colors = LocalKeyboardColors.current
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center) {
        Glyph(glyph, (tint ?: colors.onKey).copy(alpha = if (enabled) 1f else .3f), size = 21.dp)
    }
}

/** One choice of a small set, in a wrapping row. */
@Composable internal fun Pill(label: String, on: Boolean, dot: androidx.compose.ui.graphics.Color? = null, onClick: () -> Unit) {
    val colors = LocalKeyboardColors.current
    Row(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(if (on) colors.tint else colors.raised)
        .selectable(on, role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (dot != null) Box(Modifier.size(12.dp).clip(CircleShape).background(dot))
        Text(label, color = if (on) colors.onTint else colors.onKey, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable internal fun PanelText(text: String, strong: Boolean = false) {
    val colors = LocalKeyboardColors.current
    Text(text, color = if (strong) colors.onKey else colors.soft, fontSize = 15.sp, lineHeight = 21.sp)
}
