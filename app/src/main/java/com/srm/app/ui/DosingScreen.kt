package com.srm.app.ui


import com.srm.app.S
import com.srm.app.R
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
import kotlin.math.exp
import kotlin.math.round
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.drawscope.translate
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
    val shownW by vm.shownWeight.collectAsState()
    val cur = ui.stages.firstOrNull { it.status == StageStatus.ACTIVE }
    val frac = cur?.let { (it.done / it.target.coerceAtLeast(0.001f)).coerceIn(0f, 1f) } ?: 0f
    val unscrewDone = !ui.finished && ui.stages.lastOrNull()?.let { it.title.startsWith(S(R.string.s186)) && it.status == StageStatus.DONE } == true
    val scene = when {
        ui.finished -> Scene.DONE
        cur == null -> if (unscrewDone) Scene.UNSCREW else Scene.IDLE
        cur.title.startsWith(S(R.string.s187)) -> Scene.DRIP
        cur.title.startsWith(S(R.string.s186)) -> Scene.UNSCREW
        cur.isMix -> Scene.MIX
        cur.color == AugerColor -> Scene.POWDER
        else -> Scene.LIQUID
    }
    val doseStages = ui.stages.filter { !it.isMix }
    val layers = doseStages.map { it.color to it.done }
    val mixes = ui.stages.filter { it.isMix && it.title.startsWith(S(R.string.s048)) }
    fun mixFrac(i: Int): Float {
        val m = mixes.getOrNull(i) ?: return 0f
        return when (m.status) {
            StageStatus.DONE -> 1f
            StageStatus.ACTIVE -> (m.done / m.target.coerceAtLeast(1f)).coerceIn(0f, 1f)
            else -> 0f
        }
    }
    val targets by rememberUpdatedState(
        SceneTargets(
            scene = scene,
            grams = layers.sumOf { it.second.toDouble() }.toFloat(),
            m1 = mixFrac(0), m2 = mixFrac(1),
            u = if (scene == Scene.UNSCREW || scene == Scene.DONE) (if (cur == null) 1f else (cur.done / 5f).coerceIn(0f, 1f)) else 0f,
            feedColor = cur?.color ?: Color.White,
            frac = frac,
        )
    )
    val anim = remember { SceneAnim() }
    LaunchedEffect(ui.paused) {
        if (!ui.paused) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                anim.step(targets, ((now - last) / 1e9f).coerceAtMost(0.1f))
                last = now
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle(S(R.string.s188), S(R.string.s189, ui.recipeName.ifEmpty { vm.selected.name }))

        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SceneCanvas(anim, targets, layers)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (cur != null) {
                        Text(cur.title, color = SrmColors.Text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        if (cur.isMix) Text(if (cur.target >= 60f) S(R.string.s190, cur.done.toInt(), cur.target.toInt()) else S(R.string.s190, fmt1(cur.done), fmt1(cur.target)), color = SrmColors.Accent, fontSize = 15.sp)
                        else Text(S(R.string.s191, fmt1(cur.done), fmt1(cur.target)), color = SrmColors.Accent, fontSize = 15.sp)
                    } else if (ui.finished) {
                        Text(S(R.string.s094), color = SrmColors.Ok, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    if (cur?.isMix == true && st.mixerRpm > 0) Text(S(R.string.s192, st.mixerRpm), color = SrmColors.Accent, fontSize = 13.sp)
                    Text(S(R.string.s193, fmt1(st.vacuumKpa)), color = SrmColors.Muted, fontSize = 13.sp)
                    Text(S(R.string.s194, fmtG(shownW)), color = SrmColors.Muted, fontSize = 13.sp)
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
                            s.isMix && s.status == StageStatus.PENDING -> if (s.target >= 60f) S(R.string.s004, (s.target / 60f).toInt()) else S(R.string.s145, fmt1(s.target))
                            s.isMix -> if (s.target >= 60f) S(R.string.s190, s.done.toInt(), s.target.toInt()) else S(R.string.s190, fmt1(s.done), fmt1(s.target))
                            s.status == StageStatus.PENDING -> S(R.string.s195, fmtG(s.target))
                            else -> "${fmt1(s.done)} / ${fmtG(s.target)}"
                        },
                        color = if (s.status == StageStatus.DONE) SrmColors.Ok else SrmColors.Text, fontSize = 13.sp,
                    )
                }
            }
        }

        ui.error?.let { Text(it, color = SrmColors.Danger, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        if (ui.paused) ui.note?.let { Text(it, color = SrmColors.Danger, fontSize = 14.sp, fontWeight = FontWeight.Bold) }

        if (ui.active) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { if (ui.paused) vm.runner.resume() else vm.runner.pause() },
                    modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(16.dp),
                ) { Text(if (ui.paused) S(R.string.s196) else S(R.string.s197), color = SrmColors.Text, fontWeight = FontWeight.Bold) }
                Button(
                    onClick = { vm.emergencyStop() },
                    modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(SrmColors.Danger, Color.White),
                ) { Text(S(R.string.s109), fontWeight = FontWeight.ExtraBold) }
            }
        } else {
            PrimaryButton(if (ui.finished) S(R.string.s198) else S(R.string.s199)) {
                vm.runner.reset()
                vm.go(if (ui.finished) Screen.Home else Screen.Batch)
            }
        }
    }
}

private val MixOrange = Color(0xFFFF8F33)
private val AugerColor = Color(0xFFE9E2D0)
private val CColor = Color(0xFFFFA95C)
private val PowderDark = Color(0xFFCFC6AD)
private val OkGreen = Color(0xFF7BE0B0)
private val Ink = Color(0xFF0B0B0B)
private val ShaftGray = Color(0xFF8A8F99)

/** Длительность анимации отвинчивания, с: вращение, затем подъём; не зависит от реального времени платы. */
private const val UNSCREW_ANIM_S = 6f

private enum class Scene { IDLE, LIQUID, POWDER, MIX, DRIP, UNSCREW, DONE }

private data class SceneTargets(
    val scene: Scene, val grams: Float, val m1: Float, val m2: Float,
    val u: Float, val feedColor: Color, val frac: Float,
)

private const val CW = 170f
private const val CH = 270f
private const val C_OY = 80f
private const val C_TOP = 14f
private const val C_BOT = 176f
private const val C_X = 85f
private const val FILL = 0.8f
private const val PLATE_H = 108f
private const val PLATE_TOP_HALF = 41.6f
private const val PLATE_BOT_HALF = 32.9f

private fun sm(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
private fun hash(i: Int): Float { val x = sin(i * 127.1f + 311.7f) * 43758.5453f; return x - floor(x) }
private fun approach(cur: Float, target: Float, dt: Float, rate: Float): Float = cur + (target - cur) * (1f - exp(-rate * dt))
private fun moveToward(cur: Float, target: Float, step: Float): Float =
    if (abs(target - cur) <= step) target else if (target > cur) cur + step else cur - step
private fun cupPathW() = Path().apply { moveTo(16f, C_TOP); lineTo(154f, C_TOP); lineTo(134f, C_BOT); lineTo(36f, C_BOT); close() }

/** Плавно меняющееся состояние единой сцены: всё догоняет цель, поэтому смена этапа не даёт скачков. */
private class SceneAnim {
    var phase by mutableFloatStateOf(0f)
    var level by mutableFloatStateOf(0f)
    var low by mutableFloatStateOf(0f)
    var angle by mutableFloatStateOf(0f)
    var spin by mutableFloatStateOf(0f)
    var hz1 by mutableFloatStateOf(0f)
    var hz2 by mutableFloatStateOf(0f)
    var feed by mutableFloatStateOf(0f)
    var feedPowder by mutableStateOf(false)
    var feedColor by mutableStateOf(Color.White)
    var drops by mutableFloatStateOf(0f)
    var dripPh by mutableFloatStateOf(0f)
    var unRot by mutableFloatStateOf(0f)
    var lift by mutableFloatStateOf(0f)
    var doneT by mutableFloatStateOf(0f)
    private var unT = 0f // собственный таймер отвинчивания, не зависит от скорости платы
    private var wantLow = false

    fun step(t: SceneTargets, dt: Float) {
        phase += dt * 0.5f
        val s = dt * 0.5f // замедление: всё идёт вдвое медленнее
        level = approach(level, t.grams, dt, 4f)
        when (t.scene) {
            Scene.MIX, Scene.UNSCREW, Scene.DONE -> wantLow = true
            Scene.LIQUID, Scene.POWDER, Scene.DRIP -> wantLow = false
            Scene.IDLE -> {}
        }
        low = moveToward(low, if (wantLow) 1f else 0f, dt / 2.6f)
        val spinT = if (t.scene == Scene.MIX && low > 0.98f) 1f else 0f
        spin = approach(spin, spinT, dt, 2f)
        angle += s * 3f * spin
        if (spinT == 0f && spin < 0.08f) {
            val target = round(angle / PI.toFloat()) * PI.toFloat()
            angle = approach(angle, target, dt, 5f)
        }
        hz1 = approach(hz1, t.m1, dt, 3f)
        hz2 = approach(hz2, t.m2, dt, 3f)
        val feedOn = t.scene == Scene.LIQUID || t.scene == Scene.POWDER
        if (feedOn) { feedPowder = t.scene == Scene.POWDER; feedColor = t.feedColor }
        feed = approach(feed, if (feedOn) 1f else 0f, dt, 5f)
        drops = approach(drops, if (t.scene == Scene.DRIP && low < 0.02f) 1f else 0f, dt, 3f)
        dripPh += s / (0.7f + 2.6f * (if (t.scene == Scene.DRIP) t.frac else 0f))
        val unscrewing = t.scene == Scene.UNSCREW || t.scene == Scene.DONE
        unT = if (unscrewing) unT + dt else 0f
        val u = (unT / UNSCREW_ANIM_S).coerceIn(0f, 1f)
        unRot = approach(unRot, if (unscrewing) sm(minOf(1f, u / 0.55f)) else 0f, dt, 6f)
        lift = approach(lift, if (unscrewing) sm((u - 0.62f) / 0.3f) * 170f else 0f, dt, 6f)
        doneT = if (t.scene == Scene.DONE) doneT + s else 0f
    }
}

/** Чёрная плоская мешалка с двумя окнами: форма постоянная, меняется только ширина при вращении (k = |cos угла|). */
private fun DrawScope.drawPlate(k: Float, y1: Float) {
    val y0 = y1 - PLATE_H
    fun f(y: Float) = max(k * (PLATE_TOP_HALF + (PLATE_BOT_HALF - PLATE_TOP_HALF) * (y - y0) / PLATE_H), 2.5f)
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

private class Seg(val c: Color, val y0: Float, val y1: Float, val isC: Boolean)

private fun DrawScope.hazeBlobs(phase: Float, hz: Float, yTop: Float, yBot: Float, palette: List<Color>) {
    if (hz <= 0.01f || yBot - yTop < 2f) return
    val al = sm(hz * 10f) * (1f - sm((hz - 0.85f) / 0.12f))
    if (al <= 0.01f) return
    val cy = (yTop + yBot) / 2f
    val halfH = (yBot - yTop) / 2f
    val pal = palette.ifEmpty { listOf(Color.White) } + Color.White
    clipRect(left = 0f, top = yTop, right = CW, bottom = yBot) {
        for (i in 0 until 5) {
            val c = Offset(
                C_X + 44f * sin(phase * (0.5f + 0.13f * i) + i * 2f) * (1f - 0.8f * hz),
                cy + halfH * 0.9f * sin(phase * (0.37f + 0.11f * i) + i * 3f) * (1f - 0.8f * hz),
            )
            val col = lerp(pal[i % pal.size], MixOrange, sm(hz * 1.3f - 0.05f * i))
            val rad = 59f + 39f * hz
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.85f * al), col.copy(alpha = 0f)), center = c, radius = rad), radius = rad, center = c)
        }
    }
}

@Composable
private fun SceneCanvas(a: SceneAnim, t: SceneTargets, layers: List<Pair<Color, Float>>) {
    Canvas(Modifier.size(width = 110.dp, height = 175.dp)) {
        scale(size.width / CW, size.height / CH, Offset.Zero) {
            translate(top = C_OY) { drawCupScene(a, t, layers) }
        }
    }
}

private fun DrawScope.drawCupScene(a: SceneAnim, t: SceneTargets, layers: List<Pair<Color, Float>>) {
    val cup = cupPathW()
    val h0 = C_BOT - C_TOP
    val ratio = if (t.grams > 0.01f) (a.level / t.grams).coerceIn(0f, 1.5f) else 1f
    fun yOf(g: Float) = C_BOT - h0 * FILL * (g / 100f)
    val segs = ArrayList<Seg>()
    var cum = 0f
    layers.forEach { (c, g) ->
        val gg = g * ratio
        if (gg > 0f) { segs += Seg(c, yOf(cum + gg), yOf(cum), c == CColor); cum += gg }
    }
    val topY = yOf(cum)
    val cSeg = segs.firstOrNull { it.isC }
    val g1Top = cSeg?.y1 ?: topY
    val sx = C_X + 44f

    clipPath(cup) {
        drawRect(Color.White.copy(alpha = 0.06f), Offset(0f, C_TOP), Size(CW, h0))
        segs.forEach { s ->
            val hz = if (s.isC) a.hz2 else a.hz1
            drawRect(lerp(s.c, MixOrange, sm((hz - 0.5f) / 0.4f)), Offset(0f, s.y0), Size(CW, s.y1 - s.y0 + 0.5f))
        }
        hazeBlobs(a.phase, a.hz1, g1Top, C_BOT, segs.filter { !it.isC }.map { it.c })
        if (cSeg != null) hazeBlobs(a.phase, a.hz2, cSeg.y0, cSeg.y1, listOf(CColor))

        if (a.feed > 0.01f) {
            val al = a.feed
            if (a.feedPowder) {
                val pk = 22f * (1f - sm(t.frac * 1.1f))
                val mound = Path().apply { moveTo(0f, topY + 2f); lineTo(sx - 4f, topY - pk); lineTo(sx + 4f, topY - pk); lineTo(CW, topY + 2f); close() }
                drawPath(mound, AugerColor.copy(alpha = al))
                for (i in 0 until 22) {
                    val tt = (a.phase * 1.5f + i / 22f) % 1f
                    val py = 22f + (topY - pk - 22f).coerceAtLeast(0f) * tt
                    val px = sx + (hash(i) - 0.5f) * (8f + 14f * tt)
                    drawRect((if (i % 3 != 0) AugerColor else PowderDark).copy(alpha = al), Offset(px, py), Size(2.4f, 2.4f))
                }
            } else {
                val col = a.feedColor
                val x = sx + 1.5f * sin(a.phase * 9f)
                drawRect(col.copy(alpha = al), Offset(x - 2.2f, 6f), Size(4.4f, (topY - 6f).coerceAtLeast(0f)))
                drawOval(col.copy(alpha = 0.6f * al), Offset(x - 6f - 3f * sin(a.phase * 10f), topY - 2f), Size(12f + 6f * sin(a.phase * 10f), 4f))
                val r = (a.phase * 2.2f) % 1f
                drawOval(col.copy(alpha = 0.7f * (1f - r) * al), Offset(x - 6f - 20f * r, topY - 1.5f - 4f * r), Size(12f + 40f * r, 3f + 8f * r), style = Stroke(width = 1.4f))
            }
        }
        if (t.scene == Scene.DONE && a.doneT > 0f) {
            val s = (a.doneT % 6f) / 6f
            val bx = -60f + 260f * ((s - 0.1f) / 0.5f).coerceIn(0f, 1f)
            val shine = Path().apply { moveTo(bx, C_TOP); lineTo(bx + 22f, C_TOP); lineTo(bx - 18f, C_BOT); lineTo(bx - 40f, C_BOT); close() }
            clipRect(left = 0f, top = topY, right = CW, bottom = C_BOT) { drawPath(shine, Color.White.copy(alpha = 0.25f)) }
        }
    }

    // насадки подачи
    if (a.feed > 0.01f) {
        val al = a.feed
        if (a.feedPowder) {
            drawRect(Ink.copy(alpha = al), Offset(sx - 11f, -14f), Size(22f, 24f))
            drawRect(Color.White.copy(alpha = 0.6f * al), Offset(sx - 11f, -14f), Size(22f, 24f), style = Stroke(width = 1.2f))
            clipRect(left = sx - 10f, top = -14f, right = sx + 10f, bottom = 10f) {
                for (k in 0 until 5) {
                    val yy = -14f + (a.phase * 18f + k * 5f) % 25f
                    drawLine(Color.White.copy(alpha = 0.75f * al), Offset(sx - 10f, yy + 3f), Offset(sx + 10f, yy - 3f), strokeWidth = 1.5f)
                }
            }
        } else {
            drawRect(Ink.copy(alpha = al), Offset(sx - 7f, -6f), Size(14f, 12f))
        }
    }

    // мешалка: один размер, плавный подъём и спуск
    val up = 6f
    val dn = C_BOT - 6f
    val y1 = up + (dn - up) * sm(a.low)
    val y0 = y1 - PLATE_H
    val ang = a.angle - a.unRot * 4f * PI.toFloat()
    val stemBottom = y0 - 8f - a.lift + 2f
    if (a.lift < 168f) {
        drawRect(ShaftGray, Offset(C_X - 4.5f, -C_OY - 10f), Size(9f, stemBottom + C_OY + 10f))
        for (k in 0 until 4) drawLine(Color.White.copy(alpha = 0.7f), Offset(C_X - 4.5f, stemBottom - 3f - k * 4f), Offset(C_X + 4.5f, stemBottom - k * 4f), strokeWidth = 1f)
    }
    drawPlate(abs(cos(ang)), y1)
    drawRect(Ink, Offset(C_X - 7f, y0 - 8f), Size(14f, 10f))
    drawRect(Color.White.copy(alpha = 0.6f), Offset(C_X - 7f, y0 - 8f), Size(14f, 10f), style = Stroke(width = 1.2f))

    // капли стекания
    if (a.drops > 0.01f) {
        val sf = maxOf(topY, y1 + 14f)
        val xs = floatArrayOf(-0.62f, -0.22f, 0.28f, 0.66f)
        for (j in 0 until 4) {
            val s = (a.dripPh + j * 0.25f) % 1f
            val x = C_X + PLATE_BOT_HALF * xs[j]
            val col = MixOrange.copy(alpha = a.drops)
            if (s < 0.3f) {
                val r = 1f + 3f * sm(s / 0.3f)
                drawOval(col, Offset(x - r * 0.8f, y1 + r * 0.8f - r * 1.1f), Size(r * 1.6f, r * 2.2f))
            } else if (s < 0.55f) {
                val u = (s - 0.3f) / 0.25f
                val y = y1 + 4f + (sf - y1 - 8f) * u * u
                drawOval(col, Offset(x - 2.6f, y - 3.6f), Size(5.2f, 7.2f))
            } else {
                val r = (s - 0.55f) / 0.45f
                drawOval(Color.White.copy(alpha = 0.7f * (1f - r) * a.drops), Offset(x - 4f - 22f * r, sf + 2f - 1.5f - 5f * r), Size(8f + 44f * r, 3f + 10f * r), style = Stroke(width = 1.4f))
            }
        }
    }

    drawPath(cup, Color.White.copy(alpha = 0.55f), style = Stroke(width = 2f))

    if (t.scene == Scene.DONE && a.doneT > 0f) {
        val fade = sm(a.doneT / 0.6f)
        val g = 0.5f + 0.5f * sin(a.phase * 3f)
        drawPath(cup, Color(0xFFFFC878).copy(alpha = (0.25f + 0.35f * g) * fade), style = Stroke(width = 6f))
        val cp = sm((a.doneT - 0.5f) / 1.2f)
        drawCircle(Ink.copy(alpha = 0.55f), radius = 26f * cp, center = Offset(C_X, 125f))
        val len = ((a.doneT - 1.2f) / 1.2f).coerceIn(0f, 1f) * 2f
        if (len > 0f) {
            val p0 = Offset(C_X - 11f, 125f); val p1 = Offset(C_X - 3f, 134f); val p2 = Offset(C_X + 12f, 116f)
            val ck = Path().apply {
                moveTo(p0.x, p0.y)
                val a1 = minOf(1f, len)
                lineTo(p0.x + (p1.x - p0.x) * a1, p0.y + (p1.y - p0.y) * a1)
                if (len > 1f) { val a2 = len - 1f; lineTo(p1.x + (p2.x - p1.x) * a2, p1.y + (p2.y - p1.y) * a2) }
            }
            drawPath(ck, OkGreen, style = Stroke(width = 5f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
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
