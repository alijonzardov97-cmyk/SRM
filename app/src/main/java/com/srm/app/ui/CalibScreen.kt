package com.srm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.ble.LinkState
import com.srm.app.ble.Node
import com.srm.app.data.CALIBRATED_NODES
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CalibScreen(vm: AppViewModel) {
    val calib by vm.calib.collectAsState()
    val cui by vm.calibrator.ui.collectAsState()
    val link by vm.ble.link.collectAsState()
    val st by vm.ble.state.collectAsState()
    val ready = link == LinkState.READY
    val busy = cui.node != null

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Калибровка")
        Text(
            "Поставь пустой стакан на весы. Узел работает ${com.srm.app.machine.Calibrator.RUN_SECONDS} секунд, приложение считает скорость в граммах в секунду. " +
                "Для каждого компонента калибруй отдельно: вязкость разная. Порошок из бункера калибруется так же.",
            color = SrmColors.Muted, fontSize = 13.sp,
        )
        CALIBRATED_NODES.forEach { n ->
            val e = calib[n]
            val title = when (n) {
                Node.PUMP_A -> "Насос 1 · Компонент A"
                Node.PUMP_B -> "Насос 2 · Компонент B"
                Node.PUMP_C -> "Насос 3 · Компонент C"
                else -> "Бункер (порошок)"
            }
            val sub = if (e == null) "не откалиброван" else
                "${String.format(Locale.forLanguageTag("ru"), "%.2f", e.gramsPerSec)} г/с · ${dateText(e.at)}"
            CalibRow(title, sub, if (busy && cui.node == n) "${cui.secondsLeft} с" else "Калибр.", ready && !busy) { vm.calibrator.start(n) }
        }
        CalibRow("Весы", "Сейчас ${fmtG(st.weightG)} · эталон 100 г", "Тарировать", ready && !busy) { vm.tareScale() }
        CalibRow("Весы · эталон", "Положи 100 г и нажми", "100 г", ready && !busy) { vm.calibrateScale(100) }
        CalibRow("Датчик вакуума", "Сейчас ${fmt1(st.vacuumKpa)} кПа · точка атмосферы", "Обнулить", ready && !busy) { vm.zeroVacuum() }

        if (busy) {
            OutlinedButton(onClick = { vm.calibrator.cancel() }) { Text("Отмена", color = SrmColors.Danger) }
        }
        cui.message?.let { Text(it, color = SrmColors.Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        if (!ready) Text("Нет связи с платой", color = SrmColors.Muted, fontSize = 13.sp)
    }
}

@Composable
private fun CalibRow(title: String, sub: String, action: String, enabled: Boolean, onClick: () -> Unit) {
    GlassCard {
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = SrmColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(sub, color = SrmColors.Muted, fontSize = 12.sp)
            }
            Button(onClick = onClick, enabled = enabled, colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink)) {
                Text(action, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun dateText(ms: Long): String {
    val days = ((System.currentTimeMillis() - ms) / 86_400_000L).toInt()
    return when (days) {
        0 -> "сегодня"
        1 -> "вчера"
        else -> SimpleDateFormat("d MMM", Locale.forLanguageTag("ru")).format(Date(ms))
    }
}
