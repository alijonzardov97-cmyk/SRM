package com.srm.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.data.Settings
import com.srm.app.update.GITHUB_REPO
import com.srm.app.update.FwState
import com.srm.app.update.UpdateState
import com.srm.app.ble.LinkState

@Composable
fun DevScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsState()
    val up by vm.updater.state.collectAsState()
    val st by vm.ble.state.collectAsState()
    val demo by vm.ble.demo.collectAsState()
    val fwState by vm.fw.state.collectAsState()
    val link by vm.ble.link.collectAsState()
    val batch by vm.runner.ui.collectAsState()
    val alarm by vm.alarm.collectAsState()
    val repoUrl = "https://github.com/$GITHUB_REPO"

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Разработчик")

        GlassCard {
            Text("О разработчике", color = SrmColors.Muted, fontSize = 13.sp)
            Text("TELEMETRY SYSTEMS", color = SrmColors.Text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text("SRM · смеситель керамических красок", color = SrmColors.Muted, fontSize = 13.sp)
            TextButton(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(repoUrl))) }) {
                Text("github.com/$GITHUB_REPO", color = SrmColors.Accent, fontSize = 14.sp)
            }
            Text("Версия приложения ${vm.updater.currentName} (сборка ${vm.updater.currentCode})", color = SrmColors.Text, fontSize = 13.sp)
            Text("Протокол платы: 1" + (if (st.supplyV > 0f) " · питание ${fmt1(st.supplyV)} В" else "") + (if (st.mixerRpm > 0) " · мешалка ${st.mixerRpm} об/мин" else ""), color = SrmColors.Text, fontSize = 13.sp)
        }

        GlassCard {
            Text("Демо-режим", color = SrmColors.Muted, fontSize = 13.sp)
            Text(
                if (demo) "Включён: виртуальная плата отвечает на команды" else "Проверка программы без прибора",
                color = if (demo) SrmColors.Ok else SrmColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Виртуальная плата имитирует связь, весы, концевики подъёма и вакуум. Насосы 0,8 г/с, шнек 2 г/с, подъём мешалки 3 с. " +
                    "Чтобы не ждать, уменьшите время перемешивания в настройках ниже.",
                color = SrmColors.Muted, fontSize = 12.sp,
            )
            Button(
                onClick = { if (demo) vm.ble.stopDemo() else vm.ble.startDemo() },
                colors = ButtonDefaults.buttonColors(if (demo) SrmColors.Danger else SrmColors.Accent, if (demo) androidx.compose.ui.graphics.Color.White else SrmColors.Ink),
            ) { Text(if (demo) "Выключить демо" else "Включить демо", fontWeight = FontWeight.Bold) }
        }

        GlassCard {
            Text("Обновление", color = SrmColors.Muted, fontSize = 13.sp)
            Text(
                when (val u = up) {
                    UpdateState.Idle -> "Нажмите «Проверить»"
                    UpdateState.Checking -> "Проверяю GitHub…"
                    UpdateState.UpToDate -> "Установлена последняя версия"
                    is UpdateState.Available -> "Доступна версия ${u.info.versionName}"
                    is UpdateState.Downloading -> "Скачивание ${u.percent} %"
                    is UpdateState.Failed -> u.message
                    UpdateState.NeedInstallPermission -> "Разрешите установку из этого приложения и нажмите «Обновить» ещё раз"
                },
                color = SrmColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.checkForUpdates() }, enabled = up !is UpdateState.Checking && up !is UpdateState.Downloading) {
                    Text("Проверить", color = SrmColors.Text)
                }
                (up as? UpdateState.Available)?.let { a ->
                    Button(onClick = { vm.installUpdate(a.info) }, colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink)) {
                        Text("Обновить", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        GlassCard {
            val cal by vm.fgCal.collectAsState()
            var revs by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
            val ready = link == LinkState.READY && !demo && !batch.active && !alarm
            Text("Мешалка: угол и калибровка FG", color = SrmColors.Muted, fontSize = 13.sp)
            Text(
                if (link != LinkState.READY || st.fgPpr <= 0f) "Нет данных платы (нужна новая прошивка)"
                else "Угол ${fmt1(st.mixerAngleDeg)}° · ${if (st.zeroValid) "ноль задан" else "ноль не задан"} · ${fmt1(st.fgPpr)} имп/об",
                color = SrmColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            )
            Text("Ноль задаётся на приборе: кнопка «вниз», установить мешалку как нужно, кнопка «вверх».",
                color = SrmColors.Muted, fontSize = 12.sp)
            if (cal.isNotEmpty()) Text(cal, color = SrmColors.Text, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { vm.fgCalStart() }, enabled = ready) { Text("Старт 10 с", color = SrmColors.Text) }
                androidx.compose.material3.OutlinedTextField(
                    revs, { revs = it.replace(',', '.') }, label = { Text("Оборотов") }, singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                )
                Button(onClick = { vm.fgCalApply(revs.toFloatOrNull() ?: 0f) }, enabled = ready,
                    colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink)) { Text("Применить", fontWeight = FontWeight.Bold) }
            }
            OutlinedButton(onClick = { vm.parkTest() }, enabled = ready && st.zeroValid) { Text("Проверить парковку", color = SrmColors.Text) }
            Stepper("Скорость парковки, %", s.parkSpeed, 5, 5..40) { v -> vm.updateSettings { it.copy(parkSpeed = v) } }
        }

        GlassCard {
            Text("Прошивка прибора", color = SrmColors.Muted, fontSize = 13.sp)
            Text(
                when {
                    demo -> "В демо-режиме недоступно"
                    link != LinkState.READY -> "Подключитесь к прибору"
                    !vm.ble.otaSupported -> "Прошивка платы не умеет обновляться по воздуху: один раз прошейте по USB"
                    st.fwVersion == 0 -> "На плате прошивка без номера версии"
                    else -> "Версия прошивки платы: ${st.fwVersion}"
                },
                color = SrmColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(
                when (val f = fwState) {
                    FwState.Idle -> "Нажмите «Проверить»"
                    FwState.Checking -> "Проверяю GitHub…"
                    FwState.UpToDate -> "Установлена последняя прошивка"
                    is FwState.Available -> "Доступна прошивка ${f.info.version}"
                    is FwState.Downloading -> "Скачивание ${f.percent} %"
                    is FwState.Uploading -> "Передача на плату ${f.percent} %. Не выключайте прибор и не закрывайте приложение"
                    FwState.Finishing -> "Проверка контрольной суммы и переключение…"
                    FwState.Done -> "Готово: плата перезагружается, подключитесь к ней снова"
                    is FwState.Failed -> f.message
                },
                color = if (fwState is FwState.Failed) SrmColors.Danger else SrmColors.Text, fontSize = 14.sp,
            )
            val busy = fwState is FwState.Downloading || fwState is FwState.Uploading || fwState is FwState.Finishing
            val canInstall = link == LinkState.READY && vm.ble.otaSupported && !demo && !batch.active && !alarm
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.checkFirmware() }, enabled = !busy && fwState !is FwState.Checking) {
                    Text("Проверить", color = SrmColors.Text)
                }
                (fwState as? FwState.Available)?.let { a ->
                    Button(
                        onClick = { vm.installFirmware(a.info) }, enabled = canInstall,
                        colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink),
                    ) { Text("Обновить", fontWeight = FontWeight.Bold) }
                }
                if (busy) OutlinedButton(onClick = { vm.cancelFirmware() }) { Text("Отмена", color = SrmColors.Danger) }
            }
        }

        GlassCard {
            Text("Настройки калибровок и дозирования", color = SrmColors.Muted, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Звуки (старт, конец, авария)", color = SrmColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(checked = s.sound, onCheckedChange = { v -> vm.updateSettings { it.copy(sound = v) } })
            }
            Stepper("Ёмкость A, г", s.capA.toInt(), 50, 50..5000) { v -> vm.updateSettings { it.copy(capA = v.toFloat()) } }
            Stepper("Ёмкость B, г", s.capB.toInt(), 50, 50..5000) { v -> vm.updateSettings { it.copy(capB = v.toFloat()) } }
            Stepper("Ёмкость C, г", s.capC.toInt(), 50, 50..5000) { v -> vm.updateSettings { it.copy(capC = v.toFloat()) } }
            Stepper("Ёмкость бункера, г", s.capBase.toInt(), 100, 100..10000) { v -> vm.updateSettings { it.copy(capBase = v.toFloat()) } }
            Stepper("Перемешивание 1, с", s.mixSeconds, 10, 10..3600) { v -> vm.updateSettings { it.copy(mixSeconds = v) } }
            Stepper("Стекание остатков (мешалка наверху), с", s.dripSeconds, 10, 0..3600) { v -> vm.updateSettings { it.copy(dripSeconds = v) } }
            Stepper("Перемешивание 2 (после C), с", s.mix2Seconds, 10, 10..3600) { v -> vm.updateSettings { it.copy(mix2Seconds = v) } }
            Stepper("Отвинчивание мешалки, 0,1 оборота", s.unscrewTurns10, 1, 3..60) { v -> vm.updateSettings { it.copy(unscrewTurns10 = v) } }
            Stepper("Лимит времени отвинчивания, мс", s.unscrewMs, 500, 1000..10000) { v -> vm.updateSettings { it.copy(unscrewMs = v) } }
            Stepper("Скорость отвинчивания, %", s.unscrewSpeed, 5, 10..60) { v -> vm.updateSettings { it.copy(unscrewSpeed = v) } }
            Stepper("Скорость мешалки в начале перемешивания, %", s.descentSpeed, 5, 5..60) { v -> vm.updateSettings { it.copy(descentSpeed = v) } }
            Stepper("Время на малых оборотах внизу, с", s.startSeconds, 1, 0..60) { v -> vm.updateSettings { it.copy(startSeconds = v) } }
            Stepper("Скорость мешалки, %", s.mixSpeed, 5, 10..100) { v -> vm.updateSettings { it.copy(mixSpeed = v) } }
            Stepper("Скорость у цели, %", s.slowPercent, 5, 10..100) { v -> vm.updateSettings { it.copy(slowPercent = v) } }
            Stepper("Таймаут «нет подачи», с", s.stallSeconds, 1, 2..30) { v -> vm.updateSettings { it.copy(stallSeconds = v) } }
            TextButton(onClick = { vm.updateSettings { Settings() } }) { Text("Сбросить по умолчанию", color = SrmColors.Accent) }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, step: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = SrmColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { onChange((value - step).coerceIn(range)) }) { Text("−", color = SrmColors.Text) }
        Text("$value", color = SrmColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp))
        OutlinedButton(onClick = { onChange((value + step).coerceIn(range)) }) { Text("+", color = SrmColors.Text) }
    }
}
