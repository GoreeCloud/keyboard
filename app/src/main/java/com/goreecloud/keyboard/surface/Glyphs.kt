package com.goreecloud.keyboard.surface

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Line glyphs of the approved drawings, on a 24 by 24 grid. [solid] parts are filled. */
internal enum class Glyph(val lines: String, val solid: String = "") {
    EMOJI("M12 3A9 9 0 1 1 11.99 3ZM8.5 14.5C10.3 16.9 13.7 16.9 15.5 14.5M9 9.5V9.51M15 9.5V9.51"),
    SAVED("M8 4.5H16A3 3 0 0 1 19 7.5V17.5A3 3 0 0 1 16 20.5H8A3 3 0 0 1 5 17.5V7.5A3 3 0 0 1 8 4.5ZM9 3H15V6.5H9ZM9 11.5H15M9 15.5H13"),
    HAND("M5.5 6H18.5A3 3 0 0 1 21.5 9V15A3 3 0 0 1 18.5 18H5.5A3 3 0 0 1 2.5 15V9A3 3 0 0 1 5.5 6ZM8.5 10L6.5 12L8.5 14",
        "M13.5 9H17A1.5 1.5 0 0 1 18.5 10.5V13.5A1.5 1.5 0 0 1 17 15H13.5A1.5 1.5 0 0 1 12 13.5V10.5A1.5 1.5 0 0 1 13.5 9Z"),
    SETTINGS("M4 7H12.8M17.2 7H20M4 17H6.8M11.2 17H20M15 4.8A2.2 2.2 0 1 1 14.99 4.8ZM9 14.8A2.2 2.2 0 1 1 8.99 14.8Z"),
    DELETE("M9 5H19A2 2 0 0 1 21 7V17A2 2 0 0 1 19 19H9L3 12ZM12 9.5L17 14.5M17 9.5L12 14.5"),
    SHIFT("M12 4L19 12H15V19H9V12H5Z"),
    SHIFT_ON("M12 4L19 12H15V19H9V12H5Z", "M12 4L19 12H15V19H9V12H5Z"),
    CAPS("M12 3L19 11H15V16H9V11H5ZM9 20H15", "M12 3L19 11H15V16H9V11H5Z"),
    NEXT_LINE("M19 6V11A3 3 0 0 1 16 14H5M9 10L5 14L9 18"),
    GO("M5 12H18M12.5 6L18.5 12L12.5 18"),
    BACK("M19 12H6M11.5 6L5.5 12L11.5 18"),
    SEND("M4 12L20 4.5L14.5 20L11 13.5ZM11 13.5L20 4.5"),
    DONE("M5 12.5L10 17.5L19.5 7"),
    LOCK("M7.5 11H16.5A2.5 2.5 0 0 1 19 13.5V17.5A2.5 2.5 0 0 1 16.5 20H7.5A2.5 2.5 0 0 1 5 17.5V13.5A2.5 2.5 0 0 1 7.5 11ZM8 11V8A4 4 0 0 1 16 8V11"),
    BOARD("M6 6H18A3 3 0 0 1 21 9V15A3 3 0 0 1 18 18H6A3 3 0 0 1 3 15V9A3 3 0 0 1 6 6ZM7 10V10.01M11 10V10.01M15 10V10.01M8 14H16"),
    SWIPE("M3 15C6 6 8 6 10 12S14 18 17 9S20 6 21 5"),
    SHIELD("M12 3L19 6V11C19 16 16 19 12 21C8 19 5 16 5 11V6Z"),
    HELP("M12 3A9 9 0 1 1 11.99 3ZM9.5 9.5C9.8 6.5 14.5 6.9 14.5 9.7C14.5 11.7 12 11.7 12 13.7M12 17V17.01"),
    LABS("M9 3H15M10 3V9L5 18A2 2 0 0 0 7 21H17A2 2 0 0 0 19 18L14 9V3M8 15H16"),
    LOOK("M12 3A9 9 0 1 0 12 21C14 21 13 19 13 18S14 16 16 16H18C20 16 21 14 21 12C21 7 17 3 12 3ZM8 9V9.01M12 7V7.01M16 9V9.01"),
    AI("M12 4L13.8 9.2L19 11L13.8 12.8L12 18L10.2 12.8L5 11L10.2 9.2ZM19 17V21M17 19H21"),
    SEARCH("M11 5A6 6 0 1 1 10.99 5ZM16 16L20 20"),
    OPEN("M9 5L16 12L9 19"),
    OPEN_SMALL("M9.5 6L15.5 12L9.5 18"),
    CARET_LEFT("M14.5 6L8.5 12L14.5 18"),
    CARET_UP("M6 14.5L12 8.5L18 14.5"),
    CARET_DOWN("M6 9.5L12 15.5L18 9.5"),
    LINE_START("M5.5 6V18M18.5 12H9.5M13 7.5L8.5 12L13 16.5"),
    LINE_END("M18.5 6V18M5.5 12H14.5M11 7.5L15.5 12L11 16.5"),
    WORD_LEFT("M12 6L6 12L12 18M18.5 6L12.5 12L18.5 18"),
    WORD_RIGHT("M12 6L18 12L12 18M5.5 6L11.5 12L5.5 18"),
    UNDO("M8.5 5L4 9.5L8.5 14M4.5 9.5H14.5A5 5 0 0 1 14.5 19.5H10"),
    CURSOR("M12 5V19M9.5 3.5Q12 3.5 12 5Q12 3.5 14.5 3.5M9.5 20.5Q12 20.5 12 19Q12 20.5 14.5 20.5M6.5 8.5L3 12L6.5 15.5M17.5 8.5L21 12L17.5 15.5"),
    COPY("M10 8H17A2 2 0 0 1 19 10V18A2 2 0 0 1 17 20H10A2 2 0 0 1 8 18V10A2 2 0 0 1 10 8ZM5 15V6A2 2 0 0 1 7 4H14"),
    PIN("M9 4H15L14.5 10L17 13H7L9.5 10ZM12 13V20"),
    UNPIN("M9 4H15L14.5 10L17 13H7L9.5 10ZM12 13V20", "M9 4H15L14.5 10L17 13H7L9.5 10Z"),
    EDIT("M5 19L6 15L15.5 5.5A2 2 0 0 1 18.5 8.5L9 18ZM13.5 7.5L16.5 10.5"),
    COLOR("M12 6A6 6 0 1 1 11.99 6Z", "M12 6A6 6 0 1 1 11.99 6Z"),
    UP("M12 19V6M6.5 11.5L12 6L17.5 11.5"),
    DOWN("M12 5V18M6.5 12.5L12 18L17.5 12.5"),
    REMOVE("M5 7H19M10 4H14M7 7L8 19A2 2 0 0 0 10 20H14A2 2 0 0 0 16 19L17 7M10.5 11V16M13.5 11V16"),
    GLOBE("M12 3A9 9 0 1 1 11.99 3ZM3.5 12H20.5M12 3C8 8 8 16 12 21C16 16 16 8 12 3Z"),
}

@Composable internal fun Glyph(glyph: Glyph, color: Color, modifier: Modifier = Modifier, size: Dp = 23.dp) {
    val lines = remember(glyph) { PathParser().parsePathString(glyph.lines).toPath() }
    val solid = remember(glyph) { glyph.solid.takeIf { it.isNotEmpty() }?.let { PathParser().parsePathString(it).toPath() } }
    Canvas(modifier.size(size)) {
        val factor = this.size.width / 24f
        scale(factor, factor, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            solid?.let { drawPath(it, color) }
            drawPath(lines, color, style = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
