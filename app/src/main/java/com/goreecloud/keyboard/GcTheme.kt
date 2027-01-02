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

/** Colors of the drawings approved on December 27, 2026. The same names are used for both looks. */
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
    return if (dark) KeyboardColors(true, Color(0xFF191716), Color(0xFF322E2C), Color(0xFFF7F4F1), Color(0xFF262221),
        Color(0xFFB5ACA6), Color(0xFF0F0E0D), Color(0xFF282422), Color(0xFF0A0909),
        Color(tone.accent), Color(tone.onAccent), Color(tone.tint), Color(tone.onTint))
    else KeyboardColors(false, Color(0xFFEFEDEB), Color.White, Color(0xFF1F1C1A), Color(0xFFDEDAD6),
        Color(0xFF69615C), Color.White, Color(0xFFF1EEEC), Color(0xFFCBC5C0),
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
