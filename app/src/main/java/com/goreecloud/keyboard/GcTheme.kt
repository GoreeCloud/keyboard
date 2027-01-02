package com.goreecloud.keyboard

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.goreecloud.keyboard.settings.Accent
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.settings.Look

/** White and neutral grays, as the founder asked on January 2, 2027, with the accents approved on December 27, 2026. */
@Immutable internal data class KeyboardColors(
    val dark: Boolean,
    val board: Color, val key: Color, val onKey: Color, val special: Color, val soft: Color,
    val page: Color, val raised: Color, val keyEdge: Color,
    val accent: Color, val onAccent: Color, val tint: Color, val onTint: Color,
)

private class AccentColors(val accent: Long, val onAccent: Long, val tint: Long, val onTint: Long)

private val LightAccents = mapOf(
    Accent.EMBER to AccentColors(0xFFB93C14, 0xFFFFFFFF, 0xFFFBE3DA, 0xFF7C2509),
    Accent.LAGOON to AccentColors(0xFF0A6577, 0xFFFFFFFF, 0xFFD3EDF2, 0xFF064552),
    Accent.IRIS to AccentColors(0xFF5445BD, 0xFFFFFFFF, 0xFFE5E1FB, 0xFF382C93),
    Accent.MOSS to AccentColors(0xFF3F6827, 0xFFFFFFFF, 0xFFDFEED3, 0xFF2A4A17),
)
private val DarkAccents = mapOf(
    Accent.EMBER to AccentColors(0xFFFF9A78, 0xFF3A1204, 0xFF4C2416, 0xFFFFD3C3),
    Accent.LAGOON to AccentColors(0xFF6FCFE2, 0xFF02292F, 0xFF123D47, 0xFFC2EEF7),
    Accent.IRIS to AccentColors(0xFFB9B0FF, 0xFF1C1356, 0xFF332C66, 0xFFE2DEFF),
    Accent.MOSS to AccentColors(0xFFA9D68A, 0xFF142A06, 0xFF29421A, 0xFFD6F0C4),
)

internal fun keyboardColors(accent: Accent, dark: Boolean): KeyboardColors {
    val tone = (if (dark) DarkAccents else LightAccents).getValue(accent)
    return if (dark) KeyboardColors(true, Color(0xFF16181A), Color(0xFF2D3033), Color(0xFFF4F5F7), Color(0xFF222528),
        Color(0xFFABB1B8), Color(0xFF0E0F11), Color(0xFF24272A), Color(0xFF090A0B),
        Color(tone.accent), Color(tone.onAccent), Color(tone.tint), Color(tone.onTint))
    else KeyboardColors(false, Color.White, Color(0xFFF1F3F5), Color(0xFF1A1C1E), Color(0xFFE2E6EA),
        Color(0xFF5B6269), Color.White, Color(0xFFF3F5F7), Color(0xFFD5DADF),
        Color(tone.accent), Color(tone.onAccent), Color(tone.tint), Color(tone.onTint))
}

internal val LocalKeyboardColors = staticCompositionLocalOf { keyboardColors(Accent.EMBER, false) }

@Composable internal fun KeyboardTheme(content: @Composable () -> Unit) {
    val choices = KeyboardSettings.choices
    val dark = when (choices.look) { Look.PHONE -> isSystemInDarkTheme(); Look.LIGHT -> false; Look.DARK -> true }
    val c = keyboardColors(choices.accent, dark)
    val scheme = if (dark) darkColorScheme(
        primary = c.accent, onPrimary = c.onAccent, primaryContainer = c.tint, onPrimaryContainer = c.onTint,
        secondary = c.accent, onSecondary = c.onAccent, secondaryContainer = c.tint, onSecondaryContainer = c.onTint,
        background = c.page, onBackground = c.onKey, surface = c.page, onSurface = c.onKey,
        surfaceVariant = c.raised, onSurfaceVariant = c.soft, outline = c.soft, outlineVariant = c.special)
    else lightColorScheme(
        primary = c.accent, onPrimary = c.onAccent, primaryContainer = c.tint, onPrimaryContainer = c.onTint,
        secondary = c.accent, onSecondary = c.onAccent, secondaryContainer = c.tint, onSecondaryContainer = c.onTint,
        background = c.page, onBackground = c.onKey, surface = c.page, onSurface = c.onKey,
        surfaceVariant = c.raised, onSurfaceVariant = c.soft, outline = c.soft, outlineVariant = c.special)
    CompositionLocalProvider(LocalKeyboardColors provides c) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = Shapes(extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(26.dp), extraLarge = RoundedCornerShape(36.dp)),
            content = content,
        )
    }
}
