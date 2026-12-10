package com.srm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.Screen
import com.srm.app.ble.LinkState
import com.srm.app.data.CALIBRATED_NODES
import com.srm.app.data.componentName

@Composable
fun HomeScreen(vm: AppViewModel, onConnect: () -> Unit) {
    val link by vm.ble.link.collectAsState()
    val st by vm.ble.state.collectAsState()
    val inv by vm.inventory.collectAsState()
    val settings by vm.settings.collectAsState()
    val ready = link == LinkState.READY

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("SRM") {
            if (ready) Chip("Подключено", true)
            else TextButton(onClick = onConnect) {
                Text(if (link == LinkState.IDLE) "Найти плату" else "Поиск…", color = SrmColors.Accent, fontWeight = FontWeight.Bold)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassCard(Modifier.weight(1f)) {
                Text("Вакуум, кПа", color = SrmColors.Muted, fontSize = 13.sp)
                Text(if (ready) fmt1(st.vacuumKpa) else "—", color = SrmColors.Text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    when { !ready -> "нет данных"; st.vacuumKpa > -1f -> "атмосфера"; else -> "разрежение" },
                    color = if (ready && st.vacuumKpa <= -1f) SrmColors.Ok else SrmColors.Muted, fontSize = 12.sp,
                )
            }
            GlassCard(Modifier.weight(1f)) {
                Text("Вес стакана", color = SrmColors.Muted, fontSize = 13.sp)
                Text(if (ready) fmt1(st.weightG) else "—", color = SrmColors.Text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text("г", color = SrmColors.Muted, fontSize = 12.sp)
            }
        }
        GlassCard {
            Text("Уровни", color = SrmColors.Muted, fontSize = 13.sp)
            CALIBRATED_NODES.forEach { n ->
                val frac = ((inv[n] ?: 0f) / settings.capacity(n)).coerceIn(0f, 1f)
                Row(Modifier.height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(componentName(n).substringBefore(" ("), color = SrmColors.Text, fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 10.dp).weight(1f))
                    Box(Modifier.weight(1.2f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(SrmColors.Text.copy(alpha = 0.12f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(frac).clip(RoundedCornerShape(4.dp)).background(levelColor(n)))
                    }
                    Text("${(frac * 100).toInt()} %", color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 10.dp))
                    TextButton(onClick = { vm.refill(n) }) { Text("Заправил", color = SrmColors.Accent, fontSize = 12.sp) }
                }
            }
            Text("Остаток считается по выданным граммам, датчиков уровня нет.", color = SrmColors.Muted, fontSize = 11.sp)
        }
        PrimaryButton("Новая партия") { vm.go(Screen.Batch) }
        TextButton(onClick = { vm.go(Screen.Dev) }, modifier = Modifier.fillMaxWidth()) {
            Text("Разработчик и обновления", color = SrmColors.Muted, fontSize = 13.sp)
        }
    }
}

fun levelColor(n: com.srm.app.ble.Node) = when (n) {
    com.srm.app.ble.Node.PUMP_A -> SrmColors.PumpA
    com.srm.app.ble.Node.PUMP_B -> androidx.compose.ui.graphics.Color(0xFF4FD1B5)
    com.srm.app.ble.Node.PUMP_C -> SrmColors.PumpC
    else -> androidx.compose.ui.graphics.Color(0xFFE9E2D0)
}
