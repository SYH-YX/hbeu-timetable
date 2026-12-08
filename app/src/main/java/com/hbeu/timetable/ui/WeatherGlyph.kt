/**
 * 湖工课表 · 湖北工程学院课程表
 * 作者：史宇浩
 * 该文件职责：手画的小天气图标（不用 emoji，跟界面同一套线条风格）。
 */
package com.hbeu.timetable.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hbeu.timetable.sync.Weather

@Composable
fun WeatherGlyph(kind: Weather.Kind, tint: Color, size: Dp = 13.dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val k = s / 24f
        val sw = 1.7f * k
        when (kind) {
            Weather.Kind.SUN -> sun(tint, sw, k, Offset(12f * k, 12f * k), 4.6f * k)
            Weather.Kind.CLOUD_SUN -> {
                sun(tint, sw * 0.9f, k, Offset(15.5f * k, 8.5f * k), 3.4f * k)
                cloud(tint, sw, k, Offset(2f * k, 8f * k))
            }
            Weather.Kind.CLOUD -> cloud(tint, sw, k, Offset(2f * k, 6f * k))
            Weather.Kind.RAIN -> {
                cloud(tint, sw, k, Offset(2f * k, 4f * k))
                rain(tint, sw * 0.9f, k, 3)
            }
            Weather.Kind.SNOW -> {
                cloud(tint, sw, k, Offset(2f * k, 4f * k))
                dots(tint, k, 3)
            }
            Weather.Kind.THUNDER -> {
                cloud(tint, sw, k, Offset(2f * k, 4f * k))
                bolt(tint, k)
            }
            Weather.Kind.FOG -> {
                for (i in 0..2) {
                    drawLine(
                        tint,
                        Offset(3f * k, (8f + i * 4f) * k),
                        Offset((21f - i * 2f) * k, (8f + i * 4f) * k),
                        strokeWidth = sw,
                        cap = StrokeCap.Round
                    )
                }
            }
            Weather.Kind.NONE -> Unit
        }
    }
}

private fun DrawScope.sun(c: Color, sw: Float, k: Float, center: Offset, r: Float) {
    drawCircle(c, radius = r, center = center, style = Stroke(sw))
    for (i in 0 until 8) {
        val a = Math.toRadians(i * 45.0)
        val sx = (Math.cos(a) * (r + 1.2f * k)).toFloat() + center.x
        val sy = (Math.sin(a) * (r + 1.2f * k)).toFloat() + center.y
        val ex = (Math.cos(a) * (r + 3.2f * k)).toFloat() + center.x
        val ey = (Math.sin(a) * (r + 3.2f * k)).toFloat() + center.y
        drawLine(c, Offset(sx, sy), Offset(ex, ey), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

private fun DrawScope.cloud(c: Color, sw: Float, k: Float, topLeft: Offset) {
    val x = topLeft.x
    val y = topLeft.y
    val p = Path().apply {
        moveTo(x + 5f * k, y + 13f * k)
        cubicTo(x + 1.5f * k, y + 13f * k, x + 1.2f * k, y + 8.6f * k, x + 4.4f * k, y + 8.2f * k)
        cubicTo(x + 4.8f * k, y + 4.2f * k, x + 10.4f * k, y + 3.2f * k, x + 11.9f * k, y + 6.9f * k)
        cubicTo(x + 15.4f * k, y + 6.2f * k, x + 17.4f * k, y + 8.6f * k, x + 16.4f * k, y + 10.8f * k)
        cubicTo(x + 18.6f * k, y + 11.2f * k, x + 18.4f * k, y + 13f * k, x + 16.2f * k, y + 13f * k)
        close()
    }
    drawPath(p, color = c, style = Stroke(sw, cap = StrokeCap.Round))
}

private fun DrawScope.rain(c: Color, sw: Float, k: Float, n: Int) {
    for (i in 0 until n) {
        val x = (6.5f + i * 4.2f) * k
        drawLine(c, Offset(x, 16.5f * k), Offset(x - 1.2f * k, 21f * k), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

private fun DrawScope.dots(c: Color, k: Float, n: Int) {
    for (i in 0 until n) {
        val x = (6.5f + i * 4.2f) * k
        drawCircle(c, radius = 1.1f * k, center = Offset(x, 18.4f * k))
    }
}

private fun DrawScope.bolt(c: Color, k: Float) {
    val p = Path().apply {
        moveTo(11.4f * k, 15f * k)
        lineTo(14.2f * k, 15f * k)
        lineTo(11.8f * k, 18.6f * k)
        lineTo(15.4f * k, 18.6f * k)
        lineTo(10.4f * k, 23f * k)
        lineTo(11.6f * k, 19.6f * k)
        lineTo(9f * k, 19.6f * k)
        close()
    }
    drawPath(p, color = c)
}

/** 给拖影占位用的空尺寸，避免误用 */
private val Zero = Size(0f, 0f)
