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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import com.goreecloud.keyboard.settings.Accent
import com.goreecloud.keyboard.settings.KeyShape
import com.goreecloud.keyboard.settings.KeyboardSettings
import com.goreecloud.keyboard.settings.Style

/** Colors of the drawings approved on January 2, 2027. The app's pages and the keyboard use the same names. */
@Immutable internal data class KeyboardColors(
    val dark: Boolean,
    val board: Color, val key: Color, val onKey: Color, val special: Color, val soft: Color,
    val page: Color, val raised: Color, val line: Color,
    val accent: Color, val onAccent: Color, val tint: Color, val onTint: Color,
    val shape: KeyShape = KeyShape.SOFT,
)

/** One color in both lights: the color itself, what stands on it, its pale shade and what stands on that. */
private class Tone(val accent: Long, val tint: Long, val onTint: Long, val night: Long, val onNight: Long, val nightTint: Long, val onNightTint: Long)

private fun tone(accent: Accent): Tone = when (accent) {
    Accent.LAGOON -> Tone(0xFF0A6577, 0xFFCFE8EE, 0xFF064552, 0xFF7CD6E8, 0xFF02292F, 0xFF164650, 0xFFC8F0F8)
    Accent.EMBER -> Tone(0xFFB93C14, 0xFFFBDCCF, 0xFF7C2509, 0xFFFF9A78, 0xFF3A1204, 0xFF552A1B, 0xFFFFD9CB)
    Accent.IRIS -> Tone(0xFF5445BD, 0xFFE2DDFB, 0xFF382C93, 0xFFB9B0FF, 0xFF1C1356, 0xFF3A3273, 0xFFE6E2FF)
    Accent.MOSS -> Tone(0xFF3F6827, 0xFFDCEDCF, 0xFF2A4A17, 0xFFA9D68A, 0xFF142A06, 0xFF304D20, 0xFFDCF3CC)
    Accent.SKY -> Tone(0xFF1663C7, 0xFFD9E8FC, 0xFF0D4288, 0xFF9CC6FF, 0xFF04234D, 0xFF1C3D69, 0xFFD8E8FF)
    Accent.ROSE -> Tone(0xFFB8285A, 0xFFFBDDE7, 0xFF7F1439, 0xFFFF9FBF, 0xFF45061D, 0xFF5E2039, 0xFFFFDBE6)
    Accent.HONEY -> Tone(0xFF8A5A00, 0xFFFDEECD, 0xFF5E3C00, 0xFFF5C667, 0xFF332100, 0xFF4C3A13, 0xFFFFE9BC)
    Accent.PLUM -> Tone(0xFF84308F, 0xFFF3DEF6, 0xFF5A1B63, 0xFFE3A4EC, 0xFF35093B, 0xFF4F2756, 0xFFF8DDFB)
    Accent.MINT -> Tone(0xFF0B6B4F, 0xFFD2F0E4, 0xFF064833, 0xFF7FDCBB, 0xFF022B1E, 0xFF164A39, 0xFFC9F5E4)
    Accent.CORAL -> Tone(0xFFC2354A, 0xFFFDE0E3, 0xFF861F30, 0xFFFFA3AC, 0xFF460914, 0xFF60262F, 0xFFFFDDE0)
    Accent.NAVY -> Tone(0xFF27386F, 0xFFDDE3F5, 0xFF1A2750, 0xFFAEBDF2, 0xFF0D1738, 0xFF2B3862, 0xFFDEE5FF)
    Accent.GRAPHITE -> Tone(0xFF3B4248, 0xFFE2E6EA, 0xFF24292D, 0xFFC3CBD2, 0xFF17191C, 0xFF3A4046, 0xFFE8ECEF)
}

/** The app's own pages: white or dark, whatever the keyboard wears. */
internal fun pageColors(accent: Accent, dark: Boolean): KeyboardColors {
    val t = tone(accent)
    return if (dark) KeyboardColors(true, Color(0xFF16181A), Color(0xFF2D3033), Color(0xFFF4F5F7), Color(0xFF222528),
        Color(0xFFABB1B8), Color(0xFF0E0F11), Color(0xFF24272A), Color(0xFF34383C),
        Color(t.night), Color(t.onNight), Color(t.nightTint), Color(t.onNightTint))
    else KeyboardColors(false, Color.White, Color(0xFFF1F3F5), Color(0xFF1A1C1E), Color(0xFFE2E6EA),
        Color(0xFF5B6269), Color.White, Color(0xFFF3F5F7), Color(0xFFD5DADF),
        Color(t.accent), Color.White, Color(t.tint), Color(t.onTint))
}

/** What the keyboard itself wears. */
internal fun boardColors(accent: Accent, style: Style, shape: KeyShape = KeyShape.SOFT): KeyboardColors {
    val t = tone(accent)
    val light = pageColors(accent, false)
    val dark = pageColors(accent, true)
    val colors = when (style) {
        Style.WHITE -> light
        Style.MIST -> light.copy(board = Color(0xFFECEFF2), key = Color.White, special = Color(0xFFD9DEE3), line = Color(0xFFCBD1D7))
        Style.TINTED -> light.copy(board = Color(t.tint), key = Color.White, soft = Color(t.onTint),
            special = Color.White.copy(alpha = .5f).compositeOver(Color(t.tint)), line = Color(t.accent).copy(alpha = .18f).compositeOver(Color(t.tint)),
            tint = Color(t.accent).copy(alpha = .2f).compositeOver(Color(t.tint)))
        Style.COLOR -> {
            val board = Color(t.accent)
            KeyboardColors(true, board, Color.White.copy(alpha = .07f).compositeOver(board), Color.White, Color.Black.copy(alpha = .16f).compositeOver(board),
                Color.White.copy(alpha = .97f).compositeOver(board), dark.page, dark.raised, Color.White.copy(alpha = .22f).compositeOver(board),
                Color.White, Color(t.onTint), Color.White, Color(t.onTint))
        }
        Style.NIGHT -> dark
        Style.BLACK -> dark.copy(board = Color.Black, key = Color(0xFF1C1E20), special = Color(0xFF111314), line = Color(0xFF2A2D30))
    }
    return colors.copy(shape = shape)
}

internal val LocalKeyboardColors = staticCompositionLocalOf { pageColors(Accent.LAGOON, false) }

/** [board] is true for the keyboard and false for the app's pages. */
@Composable internal fun KeyboardTheme(board: Boolean = false, content: @Composable () -> Unit) {
    val choices = KeyboardSettings.choices
    val style = if (choices.nightWithPhone && isSystemInDarkTheme() && !choices.style.dark) Style.NIGHT else choices.style
    val c = if (board) boardColors(choices.accent, style, choices.shape) else pageColors(choices.accent, style.dark)
    val scheme = if (c.dark) darkColorScheme(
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
