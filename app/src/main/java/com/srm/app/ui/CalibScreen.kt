package com.srm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.srm.app.data.CalibEntry
import androidx.compose.foundation.layout.Row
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

/** Что ещё не откалибровано: насосы и бункер по данным приложения, весы, вакуум и FG по отметкам (плата значения хранит, но не сообщает). */
fun calibMissing(calib: Map<Node, CalibEntry>, marks: Map<String, Long>): List<String> = buildList {
    val pumps = CALIBRATED_NODES.filter { calib[it] == null }
    if (pumps.isNotEmpty()) add(pumps.joinToString("/") { when (it) { Node.PUMP_A -> "A"; Node.PUMP_B -> "B"; Node.PUMP_C -> "C"; else -> "бункер" } })
    if (marks["tare"] == null || marks["scale"] == null) add("весы")
    if (marks["vac"] == null) add("вакуум")
    if (marks["fg"] == null) add("FG")
}

private fun markText(t: Long?): String = if (t == null) "не выполнялось на этом телефоне" else "выполнено ${dateText(t)}"

@Composable
fun CalibScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val calib by vm.calib.collectAsState()
    val marks by vm.marks.collectAsState()
    val cui by vm.calibrator.ui.collectAsState()
    val link by vm.ble.link.collectAsState()
    val st by vm.ble.state.collectAsState()
    val s by vm.settings.collectAsState()
    val demo by vm.ble.demo.collectAsState()
    val busyReason by vm.busy.collectAsState()
    val alarm by vm.alarm.collectAsState()
    val batch by vm.runner.ui.collectAsState()
    val ready = link == LinkState.READY && busyReason == null
    val busy = cui.node != null
    var backupMsg by remember { mutableStateOf<String?>(null) }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) backupMsg = try {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(vm.exportBackup().toByteArray(Charsets.UTF_8)) }
            "Копия сохранена"
        } catch (e: Exception) { "Не удалось сохранить: ${e.message}" }
    }
    val loader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) backupMsg = try {
            val text = ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            when (val n = vm.importBackup(text)) {
                -2 -> "Сейчас идёт работа прибора: восстановите копию позже"
                -1 -> "Это не файл копии SRM"
                else -> "Восстановлено: калибровок насосов $n, рецепты и параметры"
            }
        } catch (e: Exception) { "Не удалось прочитать: ${e.message}" }
    }

    var extraOpen by remember { mutableStateOf(false) }
    val missing = calibMissing(calib, marks)
    val total = CALIBRATED_NODES.size + 4
    val done = CALIBRATED_NODES.count { calib[it] != null } + listOf("tare", "scale", "vac", "fg").count { marks[it] != null }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Калибровка", subtitle = "Сделано $done из $total", onBack = { vm.back() })
        androidx.compose.material3.LinearProgressIndicator(
            progress = { done.toFloat() / total },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = SrmColors.Ok, trackColor = Color.White.copy(alpha = 0.10f),
        )
        PrimaryButton("Пройти мастер калибровки", enabled = busyReason == null) { vm.go(com.srm.app.Screen.Wizard) }
        busyReason?.takeIf { !busy }?.let { Text("$it: калибровка недоступна", color = SrmColors.Danger, fontSize = 13.sp) }
        if (link != LinkState.READY) Text("Нет связи с платой: калибровать нельзя", color = SrmColors.Muted, fontSize = 13.sp)

        val pumpsMissing = CALIBRATED_NODES.count { calib[it] == null }
        SectionCard(
            "Подача",
            hint = "Пустой стакан на весах. Узел работает ${com.srm.app.machine.Calibrator.RUN_SECONDS} с, приложение считает г/с. Каждый компонент отдельно: вязкость разная.",
            chip = { if (pumpsMissing > 0) StatusChip("$pumpsMissing не сделано", false) else StatusChip("Готово", true) },
        ) {
            CALIBRATED_NODES.forEachIndexed { i, n ->
                val e = calib[n]
                val title = when (n) {
                    Node.PUMP_A -> "Насос 1 · Компонент A"
                    Node.PUMP_B -> "Насос 2 · Компонент B"
                    Node.PUMP_C -> "Насос 3 · Компонент C"
                    else -> "Бункер (порошок)"
                }
                val sub = if (e == null) "не откалиброван" else
                    "${String.format(Locale.forLanguageTag("ru"), "%.2f", e.gramsPerSec)} г/с · ${dateText(e.at)}"
                if (i > 0) RowDivider()
                CalibLine(title, sub, if (busy && cui.node == n) "${cui.secondsLeft} с" else if (e == null) "Калибровать" else "Заново",
                    ready && !busy, e == null) { vm.calibrator.start(n) }
            }
            if (busy) OutlinedButton(onClick = { vm.calibrator.cancel() }) { Text("Отмена", color = SrmColors.Danger) }
            cui.message?.let { Text(it, color = SrmColors.Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }

        val scaleMissing = listOf("tare", "scale").count { marks[it] == null }
        SectionCard("Весы", chip = { if (scaleMissing > 0) StatusChip("$scaleMissing не сделано", false) else StatusChip("Готово", true) }) {
            CalibLine("Ноль весов (тара)", "Сейчас ${fmtG(st.weightG)} · ${markText(marks["tare"])}", "Тарировать", ready && !busy, marks["tare"] == null) { vm.tareScale() }
            RowDivider()
            CalibLine("Масштаб, гиря 100 г", "Положите гирю · ${markText(marks["scale"])}", "100 г", ready && !busy, marks["scale"] == null) { vm.calibrateScale(100) }
        }

        val vmMissing = listOf("vac", "fg").count { marks[it] == null }
        SectionCard("Вакуум и мешалка", chip = { if (vmMissing > 0) StatusChip("$vmMissing не сделано", false) else StatusChip("Готово", true) }) {
            CalibLine("Ноль датчика вакуума", "Сейчас ${fmt1(st.vacuumKpa)} кПа · ${markText(marks["vac"])}", "Обнулить", ready && !busy, marks["vac"] == null) { vm.zeroVacuum() }
            RowDivider()
            val cal by vm.fgCal.collectAsState()
            var revs by remember { mutableStateOf("") }
            val fgReady = link == LinkState.READY && !demo && busyReason == null && !alarm
            Text("Калибровка FG и угол мешалки (вращение только внизу)", color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (link != LinkState.READY || st.fgPpr <= 0f) "Нет данных платы (нужна новая прошивка)"
                else "Угол ${fmt1(st.mixerAngleDeg)}° · ${if (st.zeroValid) "ноль задан" else "ноль не задан"} · ${fmt1(st.fgPpr)} имп/об · ${markText(marks["fg"])}",
                color = SrmColors.Muted, fontSize = 12.sp,
            )
            Text("Ноль задаётся на приборе: кнопка «вниз», установить мешалку как нужно, кнопка «вверх».", color = SrmColors.Muted, fontSize = 12.sp)
            if (cal.isNotEmpty()) Text(cal, color = SrmColors.Text, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { vm.fgCalStart() }, enabled = fgReady) { Text("Старт 10 с", color = SrmColors.Text) }
                androidx.compose.material3.OutlinedTextField(
                    revs, { revs = it.replace(',', '.') }, label = { Text("Оборотов") }, singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                )
                Button(onClick = { vm.fgCalApply(revs.toFloatOrNull() ?: 0f) }, enabled = fgReady,
                    colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink)) { Text("Применить", fontWeight = FontWeight.Bold) }
            }
            RowDivider()
            CalibLine("Парковка мешалки", "Проверка внизу, нужен ноль", "Проверить", fgReady && st.zeroValid, false) { vm.parkTest() }
            Stepper("Скорость парковки, %", s.parkSpeed, 5, 5..40) { v -> vm.updateSettings { it.copy(parkSpeed = v) } }
        }

        GlassCard(padding = 12.dp) {
            Row(Modifier.fillMaxWidth().clickable { extraOpen = !extraOpen }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Дополнительно", color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Резервная копия и восстановление", color = SrmColors.Muted, fontSize = 12.sp)
                }
                androidx.compose.material3.Icon(
                    if (extraOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    null, tint = SrmColors.Muted,
                )
            }
            if (extraOpen) {
                RowDivider()
                Text(
                    "Калибровки насосов и бункера хранятся только в этом телефоне. Сохраните копию, чтобы при смене телефона не калибровать заново. В копию входят рецепты и параметры.",
                    color = SrmColors.Muted, fontSize = 12.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { saver.launch("srm-backup.json") }) { Text("Сохранить копию", color = SrmColors.Text) }
                    OutlinedButton(onClick = { loader.launch(arrayOf("*/*")) }, enabled = busyReason == null) { Text("Восстановить", color = SrmColors.Text) }
                }
                backupMsg?.let { Text(it, color = SrmColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        if (missing.isEmpty()) Text("Всё откалибровано. Весы, вакуум и FG плата хранит сама, насосы и бункер хранятся в приложении.", color = SrmColors.Ok, fontSize = 12.sp)
    }
}

@Composable
private fun CalibLine(title: String, sub: String, action: String, enabled: Boolean, primary: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = SrmColors.Muted, fontSize = 12.sp)
        }
        if (primary) Button(onClick = onClick, enabled = enabled, colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink)) {
            Text(action, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        } else OutlinedButton(onClick = onClick, enabled = enabled) { Text(action, color = SrmColors.Text, fontSize = 13.sp) }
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
