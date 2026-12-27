package com.goreecloud.keyboard.surface

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.goreecloud.keyboard.swipe.SwipePoint
import kotlin.math.hypot

/** Keyboard's own ribbon: thin where the swipe began and full at the finger, drawn as one shape so that it never looks beaded. */
internal fun DrawScope.drawTrail(points: List<SwipePoint>, dx: Float, dy: Float, color: Color, strength: Float, width: Float) {
    if (points.size < 2 || strength <= 0f) return
    var line = ArrayList<Offset>(points.size)
    points.forEach { point ->
        val at = Offset(point.x + dx, point.y + dy)
        val last = line.lastOrNull()
        if (last == null || hypot(at.x - last.x, at.y - last.y) > width / 3) line.add(at)
    }
    line.add(Offset(points.last().x + dx, points.last().y + dy))
    repeat(2) {
        line = ArrayList(line.indices.map { i ->
            if (i == 0 || i == line.lastIndex) line[i]
            else Offset((line[i - 1].x + 2 * line[i].x + line[i + 1].x) / 4, (line[i - 1].y + 2 * line[i].y + line[i + 1].y) / 4)
        })
    }
    drawPath(ribbon(line, width * 2.2f), color, alpha = .18f * strength)
    drawPath(ribbon(line, width), color, alpha = .82f * strength)
}

private fun ribbon(line: List<Offset>, width: Float): Path {
    val path = Path()
    val end = line.lastIndex.coerceAtLeast(1)
    fun half(i: Int) = width / 2 * (.12f + .88f * i / end)
    line.forEachIndexed { i, at ->
        val radius = half(i)
        path.addOval(Rect(at, radius))
        if (i == 0) return@forEachIndexed
        val from = line[i - 1]
        val length = hypot(at.x - from.x, at.y - from.y)
        if (length < .01f) return@forEachIndexed
        // The same turning direction as the ovals, so that overlaps add up instead of cutting holes.
        val nx = -(at.y - from.y) / length
        val ny = (at.x - from.x) / length
        val before = half(i - 1)
        path.moveTo(from.x + nx * before, from.y + ny * before)
        path.lineTo(from.x - nx * before, from.y - ny * before)
        path.lineTo(at.x - nx * radius, at.y - ny * radius)
        path.lineTo(at.x + nx * radius, at.y + ny * radius)
        path.close()
    }
    return path
}
