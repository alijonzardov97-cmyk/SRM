package com.srm.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

enum class ArtKind { SCALE_EMPTY, SCALE_WEIGHT, GAUGE, CUP, MIXER }

/** Простые иллюстрации шагов мастера, нарисованные Canvas в сетке 110×86. */
@Composable
fun WizardArt(kind: ArtKind, color: Color = Color(0xFF5AA9FF), level: Float = 0.35f, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 110.dp, height = 86.dp)) {
        val k = size.width / 110f
        when (kind) {
            ArtKind.SCALE_EMPTY -> scale(k, false)
            ArtKind.SCALE_WEIGHT -> scale(k, true)
            ArtKind.GAUGE -> gauge(k)
            ArtKind.CUP -> cup(k, color, level)
            ArtKind.MIXER -> mixer(k)
        }
    }
}

private fun DrawScope.rr(k: Float, x: Float, y: Float, w: Float, h: Float, r: Float, c: Color) {
    drawRoundRect(c, Offset(x * k, y * k), Size(w * k, h * k), CornerRadius(r * k))
}

private fun DrawScope.scale(k: Float, weight: Boolean) {
    rr(k, 10f, 52f, 90f, 22f, 8f, Color(0xFF4A5367))
    rr(k, 22f, 44f, 66f, 9f, 4f, Color(0xFF6B758C))
    if (weight) {
        rr(k, 40f, 22f, 30f, 22f, 4f, Color(0xFFF2F4F8).copy(alpha = 0.92f))
        rr(k, 50f, 16f, 10f, 7f, 3f, Color(0xFFF2F4F8).copy(alpha = 0.92f))
        // риски на гире
        drawLine(Color(0xFF2B3240), Offset(46f * k, 33f * k), Offset(64f * k, 33f * k), 2f * k, StrokeCap.Round)
    }
}

private fun DrawScope.gauge(k: Float) {
    val c = Offset(55f * k, 46f * k)
    val r = 32f * k
    drawCircle(Color(0xFFF2F4F8), r, c, style = Stroke(3f * k))
    for (i in 0..8) {
        val a = Math.toRadians(-210.0 + i * 30.0)
        val from = Offset(c.x + (r - 4f * k) * cos(a).toFloat(), c.y + (r - 4f * k) * sin(a).toFloat())
        val to = Offset(c.x + (r - 10f * k) * cos(a).toFloat(), c.y + (r - 10f * k) * sin(a).toFloat())
        drawLine(Color(0xFFA9B3C6), from, to, 2f * k, StrokeCap.Round)
    }
    // стрелка вверх: ноль в середине шкалы
    drawLine(Color(0xFF7BE0B0), c, Offset(c.x, c.y - 22f * k), 3f * k, StrokeCap.Round)
    drawCircle(Color(0xFFF2F4F8), 4f * k, c)
}

private fun DrawScope.cup(k: Float, color: Color, level: Float) {
    val p = Path().apply {
        moveTo(32f * k, 12f * k); lineTo(78f * k, 12f * k); lineTo(73f * k, 68f * k)
        quadraticBezierTo(72f * k, 76f * k, 64f * k, 76f * k); lineTo(46f * k, 76f * k)
        quadraticBezierTo(38f * k, 76f * k, 37f * k, 68f * k); close()
    }
    val top = (76f - level.coerceIn(0f, 1f) * 62f) * k
    clipPath(p) { drawRect(color.copy(alpha = 0.85f), Offset(0f, top), Size(size.width, size.height - top)) }
    drawPath(p, Color(0xFFF2F4F8), style = Stroke(3f * k, join = StrokeJoin.Round))
}

private fun DrawScope.mixer(k: Float) {
    // чёрная рамка с двумя окнами и стрелка вращения против часовой
    val frame = Path().apply {
        fillType = PathFillType.EvenOdd
        addRoundRect(RoundRect(Rect(Offset(36f * k, 10f * k), Size(38f * k, 60f * k)), CornerRadius(6f * k)))
        addRoundRect(RoundRect(Rect(Offset(42f * k, 17f * k), Size(11f * k, 46f * k)), CornerRadius(3f * k)))
        addRoundRect(RoundRect(Rect(Offset(57f * k, 17f * k), Size(11f * k, 46f * k)), CornerRadius(3f * k)))
    }
    drawPath(frame, Color(0xFF0E1018))
    drawPath(frame, Color(0xFF8D96AA), style = Stroke(1.5f * k))
    val c = Offset(55f * k, 40f * k)
    val rad = 40f * k
    drawArc(
        Color(0xFF8793FF), startAngle = 200f, sweepAngle = -250f, useCenter = false,
        topLeft = Offset(c.x - rad, c.y - rad + 4f * k), size = Size(rad * 2f, rad * 2f), style = Stroke(3f * k, cap = StrokeCap.Round),
    )
    // наконечник стрелки в конце дуги
    val a = Math.toRadians(200.0 - 250.0)
    val tip = Offset(c.x + rad * cos(a).toFloat(), c.y + 4f * k + rad * sin(a).toFloat())
    drawLine(Color(0xFF8793FF), tip, Offset(tip.x + 8f * k, tip.y - 2f * k), 3f * k, StrokeCap.Round)
    drawLine(Color(0xFF8793FF), tip, Offset(tip.x + 1f * k, tip.y - 9f * k), 3f * k, StrokeCap.Round)
}
