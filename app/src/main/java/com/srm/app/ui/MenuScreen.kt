package com.srm.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings as SettingsIcon
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.Screen
import com.srm.app.ble.LinkState
import com.srm.app.data.Settings
import com.srm.app.update.FwState
import com.srm.app.update.UpdateState


private data class MenuItem(val screen: Screen, val title: String, val icon: ImageVector, val sub: String, val warn: Boolean = false)

/** Меню: калибровка, проверка узлов, прошивка, параметры процесса, о приложении. */
@Composable
fun MenuScreen(vm: AppViewModel) {
    val calib by vm.calib.collectAsState()
    val marks by vm.marks.collectAsState()
    val st by vm.ble.state.collectAsState()
    val link by vm.ble.link.collectAsState()
    val s by vm.settings.collectAsState()
    val log by vm.eventLog.items.collectAsState()
    val missing = calibMissing(calib, marks)
    val items = listOf(
        MenuItem(Screen.Calib, "Калибровка", Icons.Filled.Build,
            if (missing.isEmpty()) "Всё выполнено" else "Не выполнено: " + missing.joinToString(", "), warn = missing.isNotEmpty()),
        MenuItem(Screen.Test, "Проверка узлов", Icons.Filled.Refresh, "Насосы, шнек, мешалка, клапан, датчики"),
        MenuItem(Screen.Journal, "Журнал событий", Icons.Filled.Warning,
            if (log.isEmpty()) "Записей нет" else "Ошибок: ${log.count { it.kind == com.srm.app.data.LogKind.ERROR }} · всего ${log.size}"),
        MenuItem(Screen.Firmware, "Прошивка", Icons.Filled.SettingsIcon,
            if (link != LinkState.READY) "Нет связи с прибором" else if (st.fwVersion > 0) "Версия платы ${st.fwVersion}" else "Версия платы неизвестна"),
        MenuItem(Screen.Process, "Параметры процесса", Icons.Filled.Edit,
            "Перемешивание ${s.mixSeconds / 60} мин · стекание ${s.dripSeconds / 60} мин"),
        MenuItem(Screen.About, "О приложении", Icons.Filled.Info, "${vm.updater.currentName} · Zardov A.N"),
    )
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenTitle("Меню", "Калибровка, проверка узлов и настройки")
        items.forEach { m ->
            GlassCard(Modifier.clickable { vm.go(m.screen) }, padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(SrmColors.Accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(m.icon, contentDescription = null, tint = SrmColors.Accent) }
                    Column(Modifier.weight(1f)) {
                        Text(m.title, color = SrmColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(m.sub, color = if (m.warn) SrmColors.PumpC else SrmColors.Muted, fontSize = 12.sp)
                    }
                    if (m.warn) Box(Modifier.size(9.dp).clip(CircleShape).background(SrmColors.Danger))
                    Icon(Icons.Filled.KeyboardArrowRight, contentDescription = null, tint = SrmColors.Muted)
                }
            }
        }
    }
}

@Composable
fun FirmwareScreen(vm: AppViewModel) {
    val st by vm.ble.state.collectAsState()
    val demo by vm.ble.demo.collectAsState()
    val fwState by vm.fw.state.collectAsState()
    val link by vm.ble.link.collectAsState()
    val batch by vm.runner.ui.collectAsState()
    val alarm by vm.alarm.collectAsState()
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Прошивка", onBack = { vm.back() })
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

    }
}

@Composable
fun ProcessScreen(vm: AppViewModel) {
    val s by vm.settings.collectAsState()
    fun upd(f: (Settings) -> Settings) = vm.updateSettings(f)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Параметры процесса", subtitle = "По этапам партии", onBack = { vm.back() })
        SectionCard("1 · Перемешивание") {
            IntParam("Первое перемешивание", "Основа, A и B в стакане", s.mixSeconds, 10, 10..3600, ::mmss) { v -> upd { it.copy(mixSeconds = v) } }
            RowDivider()
            IntParam("Малые обороты при спуске", "Скорость, пока мешалка внизу", s.descentSpeed, 5, 5..60, { "$it %" }) { v -> upd { it.copy(descentSpeed = v) } }
            RowDivider()
            IntParam("Время на малых оборотах", "Потом включаются рабочие", s.startSeconds, 1, 0..60, { "$it с" }) { v -> upd { it.copy(startSeconds = v) } }
            RowDivider()
            IntParam("Рабочие обороты", "Скорость мешалки при смешивании", s.mixSpeed, 5, 10..100, { "$it %" }) { v -> upd { it.copy(mixSpeed = v) } }
        }
        SectionCard("2 · Компонент C", chip = { Text("только если C в рецепте", color = SrmColors.Muted, fontSize = 11.sp) }) {
            IntParam("Стекание остатков", "Мешалка наверху", s.dripSeconds, 10, 0..3600, ::mmss) { v -> upd { it.copy(dripSeconds = v) } }
            RowDivider()
            IntParam("Второе перемешивание", "После добавления C", s.mix2Seconds, 10, 10..3600, ::mmss) { v -> upd { it.copy(mix2Seconds = v) } }
        }
        SectionCard("3 · Откачка из трубки", hint = "После дозировки насос крутится назад, и жидкость из трубки уходит в ёмкость, а не капает в стакан. 0 отключает откачку.") {
            IntParam("Насос A", "", s.retractA, 5, 0..100, { fmt1(it / 10f) + " с" }) { v -> upd { it.copy(retractA = v) } }
            RowDivider()
            IntParam("Насос B", "", s.retractB, 5, 0..100, { fmt1(it / 10f) + " с" }) { v -> upd { it.copy(retractB = v) } }
            RowDivider()
            IntParam("Насос C", "", s.retractC, 5, 0..100, { fmt1(it / 10f) + " с" }) { v -> upd { it.copy(retractC = v) } }
        }
        SectionCard("4 · Отвинчивание мешалки") {
            IntParam("Обороты", "Считает плата по FG", s.unscrewTurns10, 1, 3..60, { fmt1(it / 10f) }) { v -> upd { it.copy(unscrewTurns10 = v) } }
            RowDivider()
            IntParam("Скорость", "", s.unscrewSpeed, 5, 10..60, { "$it %" }) { v -> upd { it.copy(unscrewSpeed = v) } }
            RowDivider()
            IntParam("Лимит времени", "Если FG молчит", s.unscrewMs, 500, 1000..10000, { fmt1(it / 1000f) + " с" }) { v -> upd { it.copy(unscrewMs = v) } }
        }
        SectionCard("5 · Дозирование") {
            IntParam("Скорость у цели", "Замедление перед нужным весом", s.slowPercent, 5, 10..100, { "$it %" }) { v -> upd { it.copy(slowPercent = v) } }
            RowDivider()
            IntParam("Таймаут «нет подачи»", "Через сколько секунд без прироста веса авария", s.stallSeconds, 1, 2..30, { "$it с" }) { v -> upd { it.copy(stallSeconds = v) } }
        }
        SectionCard("Ёмкости и звук", hint = "Уровня в железе нет, остаток считает приложение от этой ёмкости.") {
            IntParam("Ёмкость A", "", s.capA.toInt(), 50, 50..5000, { "$it г" }) { v -> upd { it.copy(capA = v.toFloat()) } }
            RowDivider()
            IntParam("Ёмкость B", "", s.capB.toInt(), 50, 50..5000, { "$it г" }) { v -> upd { it.copy(capB = v.toFloat()) } }
            RowDivider()
            IntParam("Ёмкость C", "", s.capC.toInt(), 50, 50..5000, { "$it г" }) { v -> upd { it.copy(capC = v.toFloat()) } }
            RowDivider()
            IntParam("Ёмкость бункера", "", s.capBase.toInt(), 100, 100..10000, { "$it г" }) { v -> upd { it.copy(capBase = v.toFloat()) } }
            RowDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Звуки", color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Старт, конец, авария", color = SrmColors.Muted, fontSize = 12.sp)
                }
                androidx.compose.material3.Switch(checked = s.sound, onCheckedChange = { v -> upd { it.copy(sound = v) } })
            }
        }
        TextButton(onClick = { upd { Settings() } }, modifier = Modifier.fillMaxWidth()) { Text("Вернуть всё по умолчанию", color = SrmColors.Accent) }
    }
}

@Composable
fun AboutScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val up by vm.updater.state.collectAsState()
    val st by vm.ble.state.collectAsState()
    val demo by vm.ble.demo.collectAsState()
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("О приложении", onBack = { vm.back() })
        GlassCard {
            Column(Modifier.padding(vertical = 4.dp)) {
                Text("SRM", color = SrmColors.Text, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                Text("смеситель керамических красок", color = SrmColors.Muted, fontSize = 14.sp)
            }
            RowDivider()
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Версия", color = SrmColors.Muted, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Text(vm.updater.currentName, color = SrmColors.Text, fontSize = 16.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, letterSpacing = 1.sp)
            }
            RowDivider()
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Разработчик", color = SrmColors.Muted, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Text("Zardov A.N", color = SrmColors.Text, fontSize = 16.sp)
            }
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

    }
}

/** Значение в десятых долях секунды, показывается как «2,0». */
@Composable
internal fun TenthsStepper(label: String, tenths: Int, step: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = SrmColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { onChange((tenths - step).coerceIn(range)) }) { Text("−", color = SrmColors.Text) }
        Text(fmt1(tenths / 10f), color = SrmColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp))
        OutlinedButton(onClick = { onChange((tenths + step).coerceIn(range)) }) { Text("+", color = SrmColors.Text) }
    }
}

@Composable
internal fun Stepper(label: String, value: Int, step: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = SrmColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { onChange((value - step).coerceIn(range)) }) { Text("−", color = SrmColors.Text) }
        Text("$value", color = SrmColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp))
        OutlinedButton(onClick = { onChange((value + step).coerceIn(range)) }) { Text("+", color = SrmColors.Text) }
    }
}
