package com.goreecloud.keyboard

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable internal fun KeyboardSurface(
    session: Session, onText: (String) -> Unit, onDelete: () -> Unit, onAction: () -> Unit,
    onSettings: () -> Unit, onSwitch: () -> Unit, onHide: () -> Unit,
    onUsage: (UsageFeature) -> Unit
) {
    var mode by remember(session.generation) { mutableStateOf(KeyboardMode()) }
    fun applyMode(action: ExplicitModeAction) {
        val transition = mode.transition(action)
        mode = transition.mode
        transition.usage?.let(onUsage)
    }
    val symbols = mode.symbols
    val policy = session.policy
    val compact = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val height = if (compact) 36.dp else 48.dp
    val colors = MaterialTheme.colorScheme
    // Reserve only the navigation and mandatory gesture areas that actually
    // reach this IME window. Do not consume the IME inset itself.
    val touchInsets = WindowInsets.navigationBars.union(WindowInsets.mandatorySystemGestures)
        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
    Column(Modifier.fillMaxWidth().background(colors.background)
        .windowInsetsPadding(touchInsets).padding(horizontal = 5.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Tool("Settings", onSettings, session.active)
            Text(if (policy.privateField) "Private field" else "Offline · English",
                Modifier.weight(1f).padding(horizontal = 4.dp), color = colors.onSurfaceVariant,
                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (session.active && policy.layout == Layout.TEXT && !symbols) {
                CapsControl(mode.letterCase == LetterCase.CAPS_LOCK) { applyMode(ExplicitModeAction.CAPS_LOCK) }
            }
            Tool("Switch", onSwitch, session.active)
            Tool("Hide", onHide, session.active)
        }
        if (!session.active || policy.layout == Layout.UNSUPPORTED) {
            Text("This editor does not provide a supported text input.", Modifier.padding(12.dp),
                color = colors.onSurfaceVariant, fontSize = 14.sp)
        } else if (policy.layout != Layout.TEXT) {
            val extras = when (policy.layout) {
                Layout.PHONE -> listOf("+", "*", "#")
                Layout.DATE -> listOf("/", ":", "-")
                Layout.NUMBER -> buildList { if (policy.decimal) add("."); if (policy.signed) add("-") }
            }
            listOf("123", "456", "789").forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { c -> Key(c.toString(), Modifier.weight(1f), height) { onText(c.toString()) } }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Key("0", Modifier.weight(1f), height) { onText("0") }
                extras.forEach { text -> Key(text, Modifier.weight(1f), height) { onText(text) } }
                Key("⌫", Modifier.weight(1f), height, "Delete", true, onClick = onDelete)
                Key(policy.actionLabel, Modifier.weight(1.3f), height, special = true, onClick = onAction)
            }
        } else {
            val rows = if (symbols) listOf("1234567890", "@#$%&*-+()", "!\"':;/?") else listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
            // Mode changes replace the character-key semantics rather than reusing
            // alphabetic node identities for unrelated symbols.
            key(symbols) {
            rows.forEachIndexed { i, row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (i == 1 && !symbols) Spacer(Modifier.weight(.5f))
                    if (i == 2 && symbols) Spacer(Modifier.weight(1.4f))
                    if (i == 2 && !symbols) Key(
                        if (mode.letterCase == LetterCase.CAPS_LOCK) "⇪" else "⇧",
                        Modifier.weight(1.4f), height, mode.shiftLabel, true, mode.uppercase,
                        onLongClick = { applyMode(ExplicitModeAction.CAPS_LOCK) }
                    ) { mode = mode.toggleShift() }
                    row.forEach { c ->
                        val value = mode.character(c)
                        Key(value, Modifier.weight(1f), height) {
                            onText(value)
                            mode = mode.afterCharacter()
                        }
                    }
                    if (i == 2) Key("⌫", Modifier.weight(1.4f), height, "Delete", true, onClick = onDelete)
                    if (i == 1 && !symbols) Spacer(Modifier.weight(.5f))
                }
            }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Key(if (symbols) "ABC" else "?123", Modifier.weight(1.45f), height,
                    if (symbols) "Letters" else "Numbers and symbols", true) { applyMode(ExplicitModeAction.SYMBOLS) }
                Key(",", Modifier.weight(.85f), height) { onText(",") }
                Key("English", Modifier.weight(4f), height, "Space") { onText(" ") }
                Key(".", Modifier.weight(.85f), height) { onText(".") }
                Key(policy.actionLabel, Modifier.weight(1.6f), height, special = true, emphasized = true, onClick = onAction)
            }
        }
    }
}

// Explicit switch provides the same state transition without requiring a timed gesture.
@Composable private fun CapsControl(locked: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(if (locked) colors.primaryContainer else colors.surface)
        .toggleable(value = locked, role = Role.Switch, onValueChange = { onToggle() })
        .semantics { contentDescription = "Caps lock control" }
        .padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        Text(if (locked) "CAPS" else "Caps",
            color = if (locked) colors.onPrimaryContainer else colors.onSurface,
            fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable private fun Tool(label: String, onClick: () -> Unit, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
        Text(label, color = colors.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun Key(label: String, modifier: Modifier, height: androidx.compose.ui.unit.Dp,
    description: String? = null, special: Boolean = false, emphasized: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background = if (emphasized) colors.primary else if (special) colors.primaryContainer else colors.surface
    val foreground = if (emphasized) colors.onPrimary else if (special) colors.onPrimaryContainer else colors.onSurface
    Box(modifier.height(height).clip(RoundedCornerShape(12.dp)).background(background)
        .then(if (onLongClick == null) Modifier.clickable(role = Role.Button, onClick = onClick)
            else Modifier.combinedClickable(role = Role.Button, onLongClickLabel = "Toggle caps lock",
                onLongClick = onLongClick, onClick = onClick))
        .then(if (description == null) Modifier else Modifier.semantics { contentDescription = description }),
        contentAlignment = Alignment.Center) {
        Text(label, color = foreground, fontSize = if (label.length > 2) 12.sp else 20.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
    }
}
