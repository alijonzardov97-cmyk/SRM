package com.srm.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.R
import com.srm.app.Screen
import com.srm.app.ble.LinkState
import com.srm.app.ble.Node
import com.srm.app.data.CALIBRATED_NODES

private val GREEN = Color(0xFF7BE0B0)

@Composable
fun HomeScreen(vm: AppViewModel, onConnect: () -> Unit) {
    val link by vm.ble.link.collectAsState()
    val st by vm.ble.state.collectAsState()
    val inv by vm.inventory.collectAsState()
    val settings by vm.settings.collectAsState()
    val ready = link == LinkState.READY
    val demo by vm.ble.demo.collectAsState()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(400.dp)) {
            Image(
                painterResource(R.drawable.hero_machine), contentDescription = "Установка SRM",
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        // мягкая маска по краям, как в макете
                        drawRect(
                            Brush.radialGradient(
                                0.58f to Color.Black, 1f to Color.Transparent,
                                center = Offset(size.width * 0.5f, size.height * 0.46f),
                                radius = size.width * 0.78f,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
                contentScale = ContentScale.Crop,
            )
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("SRM", color = SrmColors.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
                if (ready) {
                    Row(
                        Modifier.clip(CircleShape).background(Color(0xE61F3B34)).padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(GREEN))
                        Text(if (demo) "Демо-режим" else "Подключено", color = GREEN, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    TextButton(onClick = onConnect) {
                        Text(if (link == LinkState.IDLE) "Найти плату" else "Поиск…", color = SrmColors.Accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassCard(Modifier.weight(1f), padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        VacuumRing(if (ready) st.vacuumKpa else null)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Вакуум, кПа", color = SrmColors.Muted, fontSize = 13.sp)
                            Text(
                                when { !ready -> "нет данных"; st.vacuumKpa > -1f -> "атмосфера"; else -> "в норме" },
                                color = if (ready && st.vacuumKpa <= -1f) GREEN else SrmColors.Muted,
                                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                GlassCard(Modifier.weight(1f), padding = 12.dp) {
                    Text("Вес стакана", color = SrmColors.Muted, fontSize = 13.sp)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(if (ready) fmt1(st.weightG) else "—", color = SrmColors.Text, fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
                        Text(" г", color = SrmColors.Muted, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 5.dp))
                    }
                }
            }
            GlassCard(padding = 12.dp) {
                Row(Modifier.fillMaxWidth()) {
                    listOf(Node.PUMP_A to "Компонент A", Node.PUMP_B to "Компонент B", Node.PUMP_C to "Компонент C", Node.AUGER to "Основа")
                        .forEach { (n, name) ->
                            val frac = ((inv[n] ?: 0f) / settings.capacity(n)).coerceIn(0f, 1f)
                            Vial(Modifier.weight(1f), name, levelColor(n), frac) { vm.refill(n) }
                        }
                }
            }
            PrimaryButton("Новая партия") { vm.go(Screen.Batch) }
            OutlinedButton(onClick = { vm.go(Screen.Service) }, modifier = Modifier.fillMaxWidth()) {
                Text("Промывка и очистка", color = SrmColors.Text, fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = { vm.go(Screen.Dev) }, modifier = Modifier.fillMaxWidth()) {
                Text("Разработчик и обновления", color = SrmColors.Muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Vial(modifier: Modifier, name: String, color: Color, frac: Float, onRefill: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.width(38.dp).height(60.dp).clip(RoundedCornerShape(12.dp))
                .border(1.5.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(12.dp)).padding(2.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(frac).clip(RoundedCornerShape(9.dp)).background(color))
        }
        Text(name, color = SrmColors.Muted, fontSize = 12.sp, lineHeight = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text("${(frac * 100).toInt()} %", color = SrmColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        TextButton(onClick = onRefill, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            modifier = Modifier.height(24.dp)) { Text("Заправил", color = SrmColors.Accent, fontSize = 11.sp) }
    }
}


@Composable
private fun VacuumRing(kpa: Float?) {
    val measurer = rememberTextMeasurer()
    val frac = if (kpa == null) 0f else (-kpa / 100f).coerceIn(0f, 1f)
    val label = if (kpa == null) "—" else String.format(java.util.Locale.forLanguageTag("ru"), "%.0f", kpa).replace("-", "−")
    Canvas(Modifier.size(76.dp)) {
        val stroke = 7.dp.toPx()
        val r = 30.dp.toPx()
        val topLeft = Offset(size.width / 2 - r, size.height / 2 - r)
        drawCircle(Color.White.copy(alpha = 0.12f), radius = r, style = Stroke(stroke))
        drawArc(GREEN, -90f, 360f * frac, false, topLeft, Size(r * 2, r * 2), style = Stroke(stroke, cap = StrokeCap.Round))
        val style = TextStyle(color = SrmColors.Text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, fontFamily = Inter)
        val m = measurer.measure(label, style)
        drawText(m, topLeft = Offset(size.width / 2 - m.size.width / 2f, size.height / 2 - m.size.height / 2f))
    }
}

fun levelColor(n: Node) = when (n) {
    Node.PUMP_A -> SrmColors.PumpA
    Node.PUMP_B -> Color(0xFF4FD1B5)
    Node.PUMP_C -> SrmColors.PumpC
    else -> Color(0xFFE9E2D0)
}
