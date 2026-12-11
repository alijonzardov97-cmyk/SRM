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

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Дозирование", "${ui.recipeName.ifEmpty { vm.selected.name }} · 100 г")

        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Cup(ui.stages.filter { !it.isMix }.map { it.color to it.done })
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

@Composable
private fun Cup(layers: List<Pair<Color, Float>>) {
    Canvas(Modifier.size(width = 110.dp, height = 140.dp)) {
        val w = size.width
        val h = size.height
        val topL = w * 0.09f; val topR = w * 0.91f; val botL = w * 0.2f; val botR = w * 0.8f
        val top = h * 0.08f; val bottom = h * 0.96f
        val cup = Path().apply {
            moveTo(topL, top); lineTo(topR, top); lineTo(botR, bottom); lineTo(botL, bottom); close()
        }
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
        }
        drawPath(cup, Color.White.copy(alpha = 0.55f), style = Stroke(width = 3f))
    }
}
