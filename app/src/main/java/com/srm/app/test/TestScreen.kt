package com.srm.app.test

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import com.srm.app.ble.LinkState
import com.srm.app.ble.Node
import com.srm.app.ui.SrmColors

private enum class Kind { SPEED_BIDIR, SPEED, LIFT, SWITCH }

private data class NodeUi(val node: Node, val title: String, val color: Color, val kind: Kind)

private val NODES = listOf(
    NodeUi(Node.PUMP_A, "N1 · насос A", SrmColors.PumpA, Kind.SPEED_BIDIR),
    NodeUi(Node.PUMP_B, "N2 · насос B", SrmColors.PumpB, Kind.SPEED_BIDIR),
    NodeUi(Node.PUMP_C, "N3 · насос C", SrmColors.PumpC, Kind.SPEED_BIDIR),
    NodeUi(Node.AUGER, "N4 · шнек", SrmColors.Auger, Kind.SPEED_BIDIR),
    NodeUi(Node.LIFT, "N5 · подъём мешалки", SrmColors.Lift, Kind.LIFT),
    NodeUi(Node.MIXER, "JGB37 · мешалка", SrmColors.Mixer, Kind.SPEED),
    NodeUi(Node.VIBRO, "Вибромотор", SrmColors.Vibro, Kind.SPEED),
    NodeUi(Node.LED, "Светодиод", SrmColors.Led, Kind.SPEED),
    NodeUi(Node.VALVE, "Клапан", SrmColors.Valve, Kind.SWITCH),
)

@Composable
fun TestScreen(vm: com.srm.app.AppViewModel, onConnect: () -> Unit) {
    val m = vm.machine
    val link by vm.ble.link.collectAsState()
    val state by vm.ble.state.collectAsState()
    val active by m.active.collectAsState()
    val speed by m.speed.collectAsState()
    val name by vm.ble.deviceName.collectAsState()
    val ready = link == LinkState.READY

    Column(Modifier.fillMaxSize().background(SrmColors.Bg).padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Проверка узлов", color = SrmColors.Text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    when (link) {
                        LinkState.IDLE -> "Нет связи"
                        LinkState.SCANNING -> "Поиск платы…"
                        LinkState.CONNECTING -> "Подключение…"
                        LinkState.READY -> "Подключено: ${name ?: "SRM"}"
                    },
                    color = if (ready) SrmColors.Ok else SrmColors.Muted, fontSize = 13.sp,
                )
            }
            if (link == LinkState.IDLE) {
                Button(onClick = onConnect, colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink)) {
                    Text("Найти")
                }
            } else {
                OutlinedButton(onClick = { vm.ble.disconnect() }) { Text("Отключить", color = SrmColors.Muted) }
            }
        }

        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Card {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Sensor("OPT1 верх", if (state.opt1Top) "да" else "—", state.opt1Top)
                        Sensor("OPT2 низ", if (state.opt2Bottom) "да" else "—", state.opt2Bottom)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Sensor("Вакуум", "%.1f кПа".format(state.vacuumKpa), false)
                        Sensor("Вес", "%.1f г".format(state.weightG), false)
                        Sensor("Питание", "%.1f В".format(state.supplyV), false)
                    }
                }
            }
            items(NODES, key = { it.node.id }) { n ->
                NodeCard(
                    ui = n,
                    enabled = ready,
                    value = active[n.node],
                    speed = speed[n.node] ?: 60,
                    onSpeed = { m.setSpeed(n.node, it) },
                    onToggle = { dir -> m.toggle(n.node, dir) },
                )
            }
        }

        Button(
            onClick = { vm.emergencyStop() },
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(SrmColors.Danger, Color.White),
        ) { Text("СТОП ВСЁ", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold) }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SrmColors.Card).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun Sensor(label: String, value: String, on: Boolean) {
    Column {
        Text(label, color = SrmColors.Muted, fontSize = 12.sp)
        Text(value, color = if (on) SrmColors.Ok else SrmColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun NodeCard(
    ui: NodeUi, enabled: Boolean, value: Int?, speed: Int,
    onSpeed: (Int) -> Unit, onToggle: (Int) -> Unit,
) {
    val on = value != null
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(if (on) ui.color else ui.color.copy(alpha = 0.35f)))
            Text(
                ui.title, color = SrmColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 10.dp).weight(1f),
            )
            if (on && ui.kind != Kind.SWITCH) {
                Text(if (ui.kind == Kind.LIFT) (if (value!! > 0) "вверх" else "вниз") else "$value %",
                    color = ui.color, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (ui.kind == Kind.SPEED || ui.kind == Kind.SPEED_BIDIR) {
            Slider(
                value = speed.toFloat(), onValueChange = { onSpeed(it.toInt()) }, valueRange = 10f..100f,
                enabled = enabled,
                colors = SliderDefaults.colors(thumbColor = ui.color, activeTrackColor = ui.color),
            )
        }
        val btn = ButtonDefaults.buttonColors(ui.color, SrmColors.Ink)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (ui.kind) {
                Kind.SPEED_BIDIR -> {
                    NodeBtn("◀ назад", enabled, on && value!! < 0, btn, Modifier.weight(1f)) { onToggle(-1) }
                    NodeBtn("вперёд ▶", enabled, on && value!! > 0, btn, Modifier.weight(1f)) { onToggle(1) }
                }
                Kind.LIFT -> {
                    NodeBtn("▼ вниз", enabled, on && value!! < 0, btn, Modifier.weight(1f)) { onToggle(-1) }
                    NodeBtn("▲ вверх", enabled, on && value!! > 0, btn, Modifier.weight(1f)) { onToggle(1) }
                }
                Kind.SPEED, Kind.SWITCH -> {
                    val label = if (ui.kind == Kind.SWITCH) (if (on) "Закрыть" else "Открыть") else (if (on) "Стоп" else "Пуск")
                    NodeBtn(label, enabled, on, btn, Modifier.weight(1f)) { onToggle(1) }
                }
            }
        }
    }
}

@Composable
private fun NodeBtn(
    text: String, enabled: Boolean, active: Boolean,
    colors: androidx.compose.material3.ButtonColors, modifier: Modifier, onClick: () -> Unit,
) {
    if (active) {
        Button(onClick, modifier, enabled, colors = colors) { Text("Стоп", fontWeight = FontWeight.Bold) }
    } else {
        OutlinedButton(onClick, modifier, enabled) { Text(text, color = SrmColors.Text) }
    }
}
