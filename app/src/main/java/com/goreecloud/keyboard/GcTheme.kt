package com.goreecloud.keyboard

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

// Native mapping of GC UI neutral candidate tokens. Source revision and license in NOTICE.
private val Light = lightColorScheme(
    primary = Color(0xFF303030), onPrimary = Color.White,
    primaryContainer = Color(0xFFE1E1E1), onPrimaryContainer = Color(0xFF202020),
    background = Color(0xFFF7F7F7), onBackground = Color(0xFF202020),
    surface = Color.White, onSurface = Color(0xFF202020),
    surfaceVariant = Color(0xFFEEEEEE), onSurfaceVariant = Color(0xFF525252),
    outline = Color(0xFF707070), outlineVariant = Color(0xFFD2D2D2)
)
private val Dark = darkColorScheme(
    primary = Color(0xFFE0E0E0), onPrimary = Color(0xFF202020),
    primaryContainer = Color(0xFF404040), onPrimaryContainer = Color(0xFFF4F4F4),
    background = Color(0xFF121212), onBackground = Color(0xFFF4F4F4),
    surface = Color(0xFF1C1C1C), onSurface = Color(0xFFF4F4F4),
    surfaceVariant = Color(0xFF292929), onSurfaceVariant = Color(0xFFD5D5D5),
    outline = Color(0xFFA8A8A8), outlineVariant = Color(0xFF595959)
)
@Composable internal fun KeyboardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        shapes = Shapes(extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(26.dp), extraLarge = RoundedCornerShape(36.dp)),
        content = content
    )
}
