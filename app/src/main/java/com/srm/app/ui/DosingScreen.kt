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
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.floor
import kotlin.math.max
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
    val (mixP, _) = mixProgress(ui.stages)
    val cur = ui.stages.firstOrNull { it.status == StageStatus.ACTIVE }
    val frac = cur?.let { (it.done / it.target.coerceAtLeast(0.001f)).coerceIn(0f, 1f) } ?: 0f
    val vent = st.valveOpen || (ui.finished && st.vacuumKpa < -3f)
    val unscrewDone = !ui.finished && ui.stages.lastOrNull()?.let { it.title.startsWith("Отвинч") && it.status == StageStatus.DONE } == true
    val scene = when {
        vent -> Scene.VENT
        ui.finished -> Scene.DONE
        cur == null -> if (unscrewDone) Scene.UNSCREW else Scene.IDLE
        cur.title.startsWith("Перемешивание") -> Scene.MIX
        cur.title.startsWith("Стекание") -> Scene.DRIP
        cur.title.startsWith("Отвинч") -> Scene.UNSCREW
        cur.isMix -> Scene.MIX
        cur.color == AugerColor -> Scene.POWDER
        else -> Scene.LIQUID
    }
    val sceneP = when (scene) {
        Scene.MIX -> mixP
        Scene.UNSCREW -> if (cur == null) 1f else ((cur.done) / 5f).coerceIn(0f, 1f)
        else -> frac
    }
    val vac = (-st.vacuumKpa / 60f).coerceIn(0f, 1f)
    var phase by remember { mutableFloatStateOf(0f) }
    var dripPh by remember { mutableFloatStateOf(0f) }
    val fracNow by rememberUpdatedState(frac)
    LaunchedEffect(ui.paused) {
        if (!ui.paused) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1e9f).coerceAtMost(0.1f)
                phase += dt
                dripPh += dt / (0.7f + 2.6f * fracNow)
                last = now
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Дозирование", "${ui.recipeName.ifEmpty { vm.selected.name }} · 100 г")

        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SceneCanvas(scene, sceneP, ui.stages.filter { !it.isMix }.map { it.color to it.done }, cur?.color ?: Color.White, phase, dripPh, vac, st.valveOpen)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
private val AugerColor = Color(0xFFE9E2D0)
private val PowderDark = Color(0xFFCFC6AD)
private val OkGreen = Color(0xFF7BE0B0)
private val Ink = Color(0xFF0B0B0B)

private enum class Scene { IDLE, LIQUID, POWDER, MIX, DRIP, UNSCREW, DONE, VENT }

private const val CW = 170f
private const val CH = 190f
private const val C_TOP = 14f
private const val C_BOT = 176f
private const val C_X = 85f

private fun sm(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
private fun cupHalf(y: Float): Float = 69f - 20f * ((y - C_TOP) / (C_BOT - C_TOP)).coerceIn(0f, 1f)
private fun hash(i: Int): Float { val x = sin(i * 127.1f + 311.7f) * 43758.5453f; return x - floor(x) }
private fun cupPathW() = Path().apply { moveTo(16f, C_TOP); lineTo(154f, C_TOP); lineTo(134f, C_BOT); lineTo(36f, C_BOT); close() }

/** Рисует слои компонентов, возвращает y верхней границы. */
private fun DrawScope.drawLayers(layers: List<Pair<Color, Float>>): Float {
    var y = C_BOT
    layers.forEach { (c, g) ->
        val lh = (C_BOT - C_TOP) * (g / 100f).coerceIn(0f, 1f)
        if (lh > 0f) { drawRect(c, Offset(0f, y - lh), Size(CW, lh)); y -= lh }
    }
    return y
}

/** Чёрная плоская мешалка с двумя окнами; ширина по форме стакана, k = |cos угла|. */
private fun DrawScope.drawPlate(k: Float, y0: Float, y1: Float) {
    fun f(y: Float) = max(0.66f * cupHalf(y) * k, 2.5f)
    val edge = Color.White.copy(alpha = 0.6f)
    val path = Path().apply {
        fillType = PathFillType.EvenOdd
        roundPoly(listOf(Offset(C_X - f(y0), y0), Offset(C_X + f(y0), y0), Offset(C_X + f(y1), y1), Offset(C_X - f(y1), y1)), minOf(9f, f(y0)))
        val wy0 = y0 + 10f
        val wy1 = y1 - 10f
        fun win(u0: Float, u1: Float) = roundPoly(
            listOf(Offset(C_X + f(wy0) * u0, wy0), Offset(C_X + f(wy0) * u1, wy0), Offset(C_X + f(wy1) * u1, wy1), Offset(C_X + f(wy1) * u0, wy1)),
            minOf(5f, f(wy0) * (u1 - u0) / 2f),
        )
        win(-0.8f, -0.12f)
        win(0.1f, 0.8f)
    }
    drawPath(path, Ink)
    drawPath(path, edge, style = Stroke(width = 1.2f))
}

private fun DrawScope.drawStem(yEnd: Float) {
    drawRect(Ink, Offset(C_X - 4.5f, 0f), Size(9f, yEnd))
    drawRect(Color.White.copy(alpha = 0.6f), Offset(C_X - 4.5f, 0f), Size(9f, yEnd), style = Stroke(width = 1.2f))
}

@Composable
private fun SceneCanvas(
    scene: Scene, p: Float, layers: List<Pair<Color, Float>>, color: Color,
    phase: Float, dripPh: Float, vac: Float, valve: Boolean,
) {
    Canvas(Modifier.size(width = 110.dp, height = 140.dp)) {
        scale(size.width / CW, size.height / CH, Offset.Zero) {
            val cup = cupPathW()
            val h0 = C_BOT - C_TOP
            val sumFrac = (layers.sumOf { it.second.toDouble() }.toFloat() / 100f).coerceIn(0f, 1f)
            var topY = C_BOT
            clipPath(cup) {
                drawRect(Color.White.copy(alpha = 0.06f), Offset(0f, C_TOP), Size(CW, h0))
                when (scene) {
                    Scene.IDLE -> drawLayers(layers)
                    Scene.LIQUID -> {
                        topY = drawLayers(layers)
                        val sx = C_X + 1.5f * sin(phase * 9f)
                        drawRect(color, Offset(sx - 2.2f, 0f), Size(4.4f, topY))
                        drawOval(color.copy(alpha = 0.6f), Offset(sx - 6f - 3f * sin(phase * 10f), topY - 2f), Size(12f + 6f * sin(phase * 10f), 4f))
                        val a = (phase * 2.2f) % 1f
                        drawOval(color.copy(alpha = 0.7f * (1f - a)), Offset(sx - 6f - 20f * a, topY - 1.5f - 4f * a), Size(12f + 40f * a, 3f + 8f * a), style = Stroke(width = 1.4f))
                    }
                    Scene.POWDER -> {
                        topY = drawLayers(layers)
                        val pk = 22f * (1f - sm(p * 1.1f))
                        val mound = Path().apply { moveTo(0f, topY + 2f); lineTo(C_X - 4f, topY - pk); lineTo(C_X + 4f, topY - pk); lineTo(CW, topY + 2f); close() }
                        drawPath(mound, AugerColor)
                        for (i in 0 until 26) {
                            val t = (phase * 1.5f + i / 26f) % 1f
                            val py = 22f + (topY - pk - 22f).coerceAtLeast(0f) * t
                            val px = C_X + (hash(i) - 0.5f) * (8f + 16f * t)
                            drawRect(if (i % 3 != 0) AugerColor else PowderDark, Offset(px, py), Size(2.4f, 2.4f))
                        }
                    }
                    Scene.MIX -> {
                        topY = drawLayers(layers)
                        if (p > 0f && sumFrac > 0f) {
                            clipRect(top = topY) {
                                val cy = (topY + C_BOT) / 2f
                                val halfH = (C_BOT - topY) / 2f
                                val palette = (layers.map { it.first }.ifEmpty { listOf(Color.White) }) + Color.White
                                for (i in 0 until 5) {
                                    val c = Offset(
                                        C_X + 44f * sin(phase * (0.5f + 0.13f * i) + i * 2f) * (1f - 0.8f * p),
                                        cy + halfH * 0.9f * sin(phase * (0.37f + 0.11f * i) + i * 3f) * (1f - 0.8f * p),
                                    )
                                    val q = (p * 1.2f - 0.05f * i).coerceIn(0f, 1f)
                                    val col = lerp(palette[i % palette.size], MixOrange, sm(q))
                                    val rad = 59f + 39f * p
                                    drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.85f), col.copy(alpha = 0f)), center = c, radius = rad), radius = rad, center = c)
                                }
                                val u = sm((p - 0.65f) / 0.35f)
                                if (u > 0f) drawRect(MixOrange.copy(alpha = u), Offset(0f, topY), Size(CW, C_BOT - topY))
                            }
                        }
                    }
                    Scene.DRIP -> {
                        val surf = (C_BOT - h0 * sumFrac.coerceAtLeast(0.35f)).coerceAtLeast(96f)
                        drawRect(MixOrange, Offset(0f, surf), Size(CW, C_BOT - surf))
                    }
                    Scene.UNSCREW -> {
                        val surf = C_BOT - h0 * sumFrac.coerceAtLeast(0.4f)
                        drawRect(MixOrange, Offset(0f, surf), Size(CW, C_BOT - surf))
                    }
                    Scene.DONE -> {
                        drawRect(MixOrange, Offset(0f, C_TOP + 6f), Size(CW, h0))
                        val s = (phase % 6f) / 6f
                        val bx = -60f + 260f * ((s - 0.1f) / 0.5f).coerceIn(0f, 1f)
                        val shine = Path().apply { moveTo(bx, C_TOP); lineTo(bx + 22f, C_TOP); lineTo(bx - 18f, C_BOT); lineTo(bx - 40f, C_BOT); close() }
                        drawPath(shine, Color.White.copy(alpha = 0.25f))
                    }
                    Scene.VENT -> {
                        drawRect(MixOrange, Offset(0f, C_BOT - 0.55f * h0), Size(CW, 0.55f * h0))
                    }
                }
            }

            // детали поверх стакана
            when (scene) {
                Scene.LIQUID -> {
                    drawRect(Ink, Offset(C_X - 7f, 0f), Size(14f, 5f))
                }
                Scene.POWDER -> {
                    drawRect(Ink, Offset(C_X - 11f, 0f), Size(22f, 24f))
                    drawRect(Color.White.copy(alpha = 0.6f), Offset(C_X - 11f, 0f), Size(22f, 24f), style = Stroke(width = 1.2f))
                    clipRect(left = C_X - 10f, top = 0f, right = C_X + 10f, bottom = 24f) {
                        for (k in 0 until 5) {
                            val yy = (phase * 18f + k * 5f) % 25f
                            drawLine(Color.White.copy(alpha = 0.75f), Offset(C_X - 10f, yy + 3f), Offset(C_X + 10f, yy - 3f), strokeWidth = 1.5f)
                        }
                    }
                }
                Scene.MIX -> {
                    val k = abs(cos(phase * 3f))
                    val y1 = C_BOT - 6f
                    val y0 = y1 - 108f
                    drawStem(y0 + 6f)
                    drawPlate(k, y0, y1)
                }
                Scene.DRIP -> {
                    val surf = (C_BOT - h0 * sumFrac.coerceAtLeast(0.35f)).coerceAtLeast(96f)
                    val y1 = 66f
                    drawStem(6f)
                    drawPlate(1f, -44f, y1)
                    val xs = floatArrayOf(-0.62f, -0.22f, 0.28f, 0.66f)
                    val f1 = max(0.66f * cupHalf(y1), 2.5f)
                    for (j in 0 until 4) {
                        val s = (dripPh + j * 0.25f) % 1f
                        val x = C_X + f1 * xs[j]
                        if (s < 0.3f) {
                            val r = 1f + 3f * sm(s / 0.3f)
                            drawOval(MixOrange, Offset(x - r * 0.8f, y1 + r * 0.8f - r * 1.1f), Size(r * 1.6f, r * 2.2f))
                        } else if (s < 0.55f) {
                            val u = (s - 0.3f) / 0.25f
                            val y = y1 + 4f + (surf - y1 - 8f) * u * u
                            drawOval(MixOrange, Offset(x - 2.6f, y - 3.6f), Size(5.2f, 7.2f))
                        } else {
                            val a = (s - 0.55f) / 0.45f
                            drawOval(Color.White.copy(alpha = 0.7f * (1f - a)), Offset(x - 4f - 22f * a, surf + 2f - 1.5f - 5f * a), Size(8f + 44f * a, 3f + 10f * a), style = Stroke(width = 1.4f))
                        }
                    }
                }
                Scene.UNSCREW -> {
                    val u = p
                    val rot = sm(minOf(1f, u / 0.55f))
                    val a = -rot * 4f * PI.toFloat()
                    val lift = sm((u - 0.62f) / 0.3f) * 150f
                    val y1 = C_BOT - 4f
                    val y0 = y1 - 100f
                    drawPlate(abs(cos(a)), y0, y1)
                    val hubTop = y0 - 8f
                    drawRect(Ink, Offset(C_X - 7f, hubTop), Size(14f, 10f))
                    drawRect(Color.White.copy(alpha = 0.6f), Offset(C_X - 7f, hubTop), Size(14f, 10f), style = Stroke(width = 1.2f))
                    val sb = hubTop + 2f - lift
                    drawRect(Color(0xFF8A8F99), Offset(C_X - 4.5f, -10f), Size(9f, sb + 10f))
                    for (k in 0 until 4) drawLine(Color.White.copy(alpha = 0.7f), Offset(C_X - 4.5f, sb - 3f - k * 4f), Offset(C_X + 4.5f, sb - k * 4f), strokeWidth = 1f)
                    if (u < 0.55f) {
                        val a0 = 198f + a * 0.4f * 180f / PI.toFloat()
                        drawArc(Color.White.copy(alpha = 0.85f), a0, 69f, false, Offset(C_X - 26f, 0f), Size(52f, 52f), style = Stroke(width = 2f))
                    }
                }
                Scene.DONE -> {
                    val s = (phase % 6f) / 6f
                    val g = 0.5f + 0.5f * sin(phase * 3f)
                    drawPath(cup, Color(0xFFFFC878).copy(alpha = 0.25f + 0.35f * g), style = Stroke(width = 6f))
                    val cp = sm((s - 0.15f) / 0.25f)
                    drawCircle(Ink.copy(alpha = 0.55f), radius = 26f * cp, center = Offset(C_X, 92f))
                    val len = ((s - 0.25f) / 0.2f).coerceIn(0f, 1f) * 2f
                    if (len > 0f) {
                        val p0 = Offset(C_X - 11f, 92f); val p1 = Offset(C_X - 3f, 101f); val p2 = Offset(C_X + 12f, 83f)
                        val ck = Path().apply {
                            moveTo(p0.x, p0.y)
                            val a1 = minOf(1f, len)
                            lineTo(p0.x + (p1.x - p0.x) * a1, p0.y + (p1.y - p0.y) * a1)
                            if (len > 1f) { val a2 = len - 1f; lineTo(p1.x + (p2.x - p1.x) * a2, p1.y + (p2.y - p1.y) * a2) }
                        }
                        drawPath(ck, OkGreen, style = Stroke(width = 5f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                    }
                    clipPath(cup) {
                        for (i in 0 until 7) {
                            val a = ((s - 0.3f - i * 0.05f) / 0.3f).coerceIn(0f, 1f)
                            if (a > 0f && a < 1f) drawCircle(Color.White.copy(alpha = 1f - a), radius = 2.5f, center = Offset(30f + hash(i + 3) * 110f, 150f - a * 90f))
                        }
                    }
                }
                Scene.VENT -> {
                    val hw = 76f
                    val dh = 52f * (1f - 0.12f * vac)
                    val dome = Path().apply { arcTo(Rect(C_X - hw, C_TOP - dh, C_X + hw, C_TOP + dh), 180f, 180f, true); close() }
                    drawPath(dome, Color(0xFF8CBEFF).copy(alpha = 0.14f))
                    drawPath(dome, Color(0xFF8CBEFF).copy(alpha = 0.8f), style = Stroke(width = 1.6f))
                    val gray = Color.White.copy(alpha = 0.55f)
                    val top = C_TOP - dh
                    drawLine(gray, Offset(C_X + 30f, top + 8f), Offset(C_X + 30f, 3f), strokeWidth = 2f)
                    drawLine(gray, Offset(C_X + 30f, 3f), Offset(CW - 4f, 3f), strokeWidth = 2f)
                    drawLine(gray, Offset(C_X - 35f, top + 4f), Offset(C_X - 35f, 3f), strokeWidth = 2f)
                    drawLine(gray, Offset(4f, 3f), Offset(C_X - 35f, 3f), strokeWidth = 2f)
                    drawRect(if (valve) OkGreen else gray, Offset(C_X - 40f, top + 4f), Size(10f, 8f))
                    if (!valve && vac > 0.05f) {
                        for (i in 0 until 5) {
                            val t = (phase * 1.2f + i / 5f) % 1f
                            val o = if (t < 0.4f) Offset(C_X + 30f, top + 8f - (top + 5f) * (t / 0.4f)) else Offset(C_X + 30f + (CW - 4f - C_X - 30f) * ((t - 0.4f) / 0.6f), 3f)
                            drawCircle(Color.White.copy(alpha = 0.8f), 2f, o)
                        }
                    }
                    if (valve) {
                        for (i in 0 until 5) {
                            val t = (phase * 1.2f + i / 5f) % 1f
                            val o = if (t < 0.6f) Offset(4f + (C_X - 39f) * (t / 0.6f), 3f) else Offset(C_X - 35f, 3f + (top + 5f) * ((t - 0.6f) / 0.4f))
                            drawCircle(OkGreen, 2f, o)
                        }
                    }
                }
                else -> {}
            }
            drawPath(cup, Color.White.copy(alpha = 0.55f), style = Stroke(width = 2f))
        }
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
