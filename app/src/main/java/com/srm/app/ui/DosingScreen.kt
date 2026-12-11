package com.srm.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.Screen
import com.srm.app.machine.StageStatus

@Composable
fun DosingScreen(vm: AppViewModel) {
    val ui by vm.runner.ui.collectAsState()
    val st by vm.ble.state.collectAsState()
    val (mixP, mixRunning) = mixProgress(ui.stages)
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(mixRunning && !ui.paused) {
        if (mixRunning && !ui.paused) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                phase += (now - last) / 1e9f
                last = now
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Дозирование", "${ui.recipeName.ifEmpty { vm.selected.name }} · 100 г")

        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Cup(ui.stages.filter { !it.isMix }.map { it.color to it.done }, mixP, phase, mixRunning)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val cur = ui.stages.firstOrNull { it.status == StageStatus.ACTIVE }
                    if (cur != null) {
                        Text(cur.title, color = SrmColors.Text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        if (cur.isMix) Text(if (cur.target >= 60f) "${cur.done.toInt()} / ${cur.target.toInt()} с" else "${fmt1(cur.done)} / ${fmt1(cur.target)} с", color = SrmColors.Accent, fontSize = 15.sp)
                        else Text("${fmt1(cur.done)} / ${fmt1(cur.target)} г", color = SrmColors.Accent, fontSize = 15.sp)
                    } else if (ui.finished) {
                        Text("Готово", color = SrmColors.Ok, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    if (cur?.isMix == true && st.mixerRpm > 0) Text("Мешалка  ${st.mixerRpm} об/мин", color = SrmColors.Accent, fontSize = 13.sp)
                    Text("Вакуум  ${fmt1(st.vacuumKpa)} кПа", color = SrmColors.Muted, fontSize = 13.sp)
                    Text("Общий вес  ${fmtG(st.weightG)}", color = SrmColors.Muted, fontSize = 13.sp)
                }
            }
        }

        GlassCard {
            ui.stages.forEach { s ->
                Row(Modifier.height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(
                        if (s.status == StageStatus.PENDING) s.color.copy(alpha = 0.35f) else s.color))
                    Text(s.title, color = if (s.status == StageStatus.PENDING) SrmColors.Muted else SrmColors.Text,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 10.dp).weight(1f))
                    Text(
                        when {
                            s.isMix && s.status == StageStatus.PENDING -> if (s.target >= 60f) "${(s.target / 60f).toInt()} мин" else "${fmt1(s.target)} с"
                            s.isMix -> if (s.target >= 60f) "${s.done.toInt()} / ${s.target.toInt()} с" else "${fmt1(s.done)} / ${fmt1(s.target)} с"
                            s.status == StageStatus.PENDING -> "цель ${fmtG(s.target)}"
                            else -> "${fmt1(s.done)} / ${fmtG(s.target)}"
                        },
                        color = if (s.status == StageStatus.DONE) SrmColors.Ok else SrmColors.Text, fontSize = 13.sp,
                    )
                }
            }
        }

        ui.error?.let { Text(it, color = SrmColors.Danger, fontSize = 14.sp, fontWeight = FontWeight.Bold) }

        if (ui.active) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { if (ui.paused) vm.runner.resume() else vm.runner.pause() },
                    modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(16.dp),
                ) { Text(if (ui.paused) "Продолжить" else "Пауза", color = SrmColors.Text, fontWeight = FontWeight.Bold) }
                Button(
                    onClick = { vm.emergencyStop() },
                    modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(SrmColors.Danger, Color.White),
                ) { Text("Стоп", fontWeight = FontWeight.ExtraBold) }
            }
        } else {
            PrimaryButton(if (ui.finished) "На главную" else "К партии") {
                vm.runner.reset()
                vm.go(if (ui.finished) Screen.Home else Screen.Batch)
            }
        }
    }
}

/** Прогресс перемешивания 0…1 для анимации цвета: одно перемешивание = 0…1; два (с компонентом C) = 0…0,75 и 0,75…1. */
private fun mixProgress(stages: List<com.srm.app.machine.StageUi>): Pair<Float, Boolean> {
    val mixes = stages.filter { it.isMix && it.title.startsWith("Перемешивание") }
    var p = 0f
    var running = false
    mixes.forEachIndexed { i, st ->
        val lo = if (mixes.size == 1 || i == 0) 0f else 0.75f
        val hi = if (mixes.size == 1) 1f else if (i == 0) 0.75f else 1f
        val f = when (st.status) {
            StageStatus.DONE -> 1f
            StageStatus.ACTIVE -> (st.done / st.target.coerceAtLeast(1f)).coerceIn(0f, 1f)
            else -> 0f
        }
        if (st.status != StageStatus.PENDING) p = lo + (hi - lo) * f
        if (st.status == StageStatus.ACTIVE) running = true
    }
    return p to running
}

private val MixOrange = Color(0xFFFF8F33)

@Composable
private fun Cup(layers: List<Pair<Color, Float>>, mixP: Float, phase: Float, blade: Boolean) {
    Canvas(Modifier.size(width = 110.dp, height = 140.dp)) {
        val w = size.width
        val h = size.height
        val topL = w * 0.09f; val topR = w * 0.91f; val botL = w * 0.2f; val botR = w * 0.8f
        val top = h * 0.08f; val bottom = h * 0.96f
        val cup = Path().apply {
            moveTo(topL, top); lineTo(topR, top); lineTo(botR, bottom); lineTo(botL, bottom); close()
        }
        val fillFrac = layers.sumOf { it.second.toDouble() }.toFloat().div(100f).coerceIn(0f, 1f)
        val fillTop = bottom - (bottom - top) * fillFrac
        clipPath(cup) {
            drawRect(Color.White.copy(alpha = 0.06f), Offset(0f, top), Size(w, bottom - top))
            var y = bottom
            layers.forEach { (c, g) ->
                val lh = (bottom - top) * (g / 100f).coerceIn(0f, 1f)
                if (lh > 0f) {
                    drawRect(c, Offset(0f, y - lh), Size(w, lh))
                    y -= lh
                }
            }
            if (mixP > 0f && fillFrac > 0f) {
                clipRect(top = fillTop) {
                    val cx = w / 2f
                    val cy = (fillTop + bottom) / 2f
                    val halfH = (bottom - fillTop) / 2f
                    val palette = (layers.map { it.first }.ifEmpty { listOf(Color.White) }) + Color.White
                    // «дымка»: большие размытые облака дрейфуют и по мере перемешивания сливаются в оранжевый
                    for (i in 0 until 5) {
                        val c = Offset(
                            cx + w * 0.26f * sin(phase * (0.5f + 0.13f * i) + i * 2f) * (1f - 0.8f * mixP),
                            cy + halfH * 0.9f * sin(phase * (0.37f + 0.11f * i) + i * 3f) * (1f - 0.8f * mixP),
                        )
                        val q = (mixP * 1.2f - 0.05f * i).coerceIn(0f, 1f)
                        val col = lerp(palette[i % palette.size], MixOrange, q * q * (3f - 2f * q))
                        val rad = w * (0.35f + 0.23f * mixP)
                        drawCircle(
                            brush = Brush.radialGradient(listOf(col.copy(alpha = 0.85f), col.copy(alpha = 0f)), center = c, radius = rad),
                            radius = rad, center = c,
                        )
                    }
                    val u = ((mixP - 0.7f) / 0.3f).coerceIn(0f, 1f)
                    if (u > 0f) drawRect(MixOrange.copy(alpha = u * u * (3f - 2f * u)), Offset(0f, fillTop), Size(w, bottom - fillTop))
                }
            }
        }
        if (blade) {
            val cx = w / 2f
            val k = abs(cos(phase * 3f))
            val y1 = bottom - (bottom - top) * 0.04f
            val y0 = y1 - (bottom - top) * 0.67f
            // полуширина рамки следует форме стакана: сверху шире, у дна уже
            fun f(y: Float): Float {
                val t = ((y - top) / (bottom - top)).coerceIn(0f, 1f)
                val cupHalf = (topR - topL) / 2f * (1f - t) + (botR - botL) / 2f * t
                return (0.66f * cupHalf * k).coerceAtLeast(w * 0.015f)
            }
            val stemW = w * 0.053f
            val black = Color(0xFF0B0B0B)
            val edge = Color.White.copy(alpha = 0.6f)
            drawRect(black, Offset(cx - stemW, 0f), Size(stemW * 2f, y0 + 6f))
            drawRect(edge, Offset(cx - stemW, 0f), Size(stemW * 2f, y0 + 6f), style = Stroke(width = 2f))
            val plate = Path().apply {
                fillType = PathFillType.EvenOdd
                roundPoly(listOf(Offset(cx - f(y0), y0), Offset(cx + f(y0), y0), Offset(cx + f(y1), y1), Offset(cx - f(y1), y1)), minOf(w * 0.05f, f(y0)))
                val wy0 = y0 + (y1 - y0) * 0.09f
                val wy1 = y1 - (y1 - y0) * 0.09f
                fun win(u0: Float, u1: Float) = roundPoly(
                    listOf(Offset(cx + f(wy0) * u0, wy0), Offset(cx + f(wy0) * u1, wy0), Offset(cx + f(wy1) * u1, wy1), Offset(cx + f(wy1) * u0, wy1)),
                    minOf(w * 0.03f, f(wy0) * (u1 - u0) / 2f),
                )
                win(-0.8f, -0.12f)
                win(0.1f, 0.8f)
            }
            drawPath(plate, black)
            drawPath(plate, edge, style = Stroke(width = 2f))
        }
        drawPath(cup, Color.White.copy(alpha = 0.55f), style = Stroke(width = 3f))
    }
}

/** Многоугольник со скруглёнными углами радиуса r. */
private fun Path.roundPoly(pts: List<Offset>, r: Float) {
    val n = pts.size
    for (i in 0 until n) {
        val p = pts[i]; val prev = pts[(i + n - 1) % n]; val next = pts[(i + 1) % n]
        val dp = prev - p; val dn = next - p
        val lp = sqrt(dp.x * dp.x + dp.y * dp.y).coerceAtLeast(0.001f)
        val ln = sqrt(dn.x * dn.x + dn.y * dn.y).coerceAtLeast(0.001f)
        val rr = minOf(r, lp / 2f, ln / 2f)
        val a = Offset(p.x + dp.x / lp * rr, p.y + dp.y / lp * rr)
        val b = Offset(p.x + dn.x / ln * rr, p.y + dn.y / ln * rr)
        if (i == 0) moveTo(a.x, a.y) else lineTo(a.x, a.y)
        quadraticBezierTo(p.x, p.y, b.x, b.y)
    }
    close()
}
