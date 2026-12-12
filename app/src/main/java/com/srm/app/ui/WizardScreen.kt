package com.srm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.ble.LinkState
import com.srm.app.ble.Node
import com.srm.app.machine.Calibrator
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

private enum class Kind { TARE, SCALE, VAC, NODE, FG }

private class WStep(val title: String, val kind: Kind, val node: Node? = null)

private val WSTEPS = listOf(
    WStep("Тара весов", Kind.TARE),
    WStep("Гиря 100 г", Kind.SCALE),
    WStep("Ноль вакуума", Kind.VAC),
    WStep("Основа", Kind.NODE, Node.AUGER),
    WStep("Компонент A", Kind.NODE, Node.PUMP_A),
    WStep("Компонент B", Kind.NODE, Node.PUMP_B),
    WStep("Компонент C", Kind.NODE, Node.PUMP_C),
    WStep("Мешалка FG", Kind.FG),
)

private const val SUMMARY = 8
private const val START = -1

private fun rateText(v: Float) = String.format(Locale.forLanguageTag("ru"), "%.2f", v)

/** Мастер калибровки: по одному действию на экран, прогресс, результат со сравнением с прошлым разом и итог. */
@Composable
fun WizardScreen(vm: AppViewModel) {
    val calib by vm.calib.collectAsState()
    val marks by vm.marks.collectAsState()
    val cui by vm.calibrator.ui.collectAsState()
    val link by vm.ble.link.collectAsState()
    val st by vm.ble.state.collectAsState()
    val demo by vm.ble.demo.collectAsState()
    val alarm by vm.alarm.collectAsState()
    val busyReason by vm.busy.collectAsState()
    val fgText by vm.fgCal.collectAsState()

    val canStart = link == LinkState.READY && busyReason == null
    var idx by remember { mutableIntStateOf(START) }
    val done = remember { mutableStateListOf(false, false, false, false, false, false, false, false) }
    var acted by remember { mutableStateOf(false) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var prevRate by remember { mutableStateOf<Float?>(null) }
    var revs by remember { mutableStateOf("") }
    var knownG by remember { mutableStateOf("100") }
    // вес считается стабильным, если не менялся больше чем на 0,2 г в течение 1,5 с
    var refW by remember { mutableFloatStateOf(0f) }
    var stableMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(st.weightG) { if (abs(st.weightG - refW) > 0.2f) refW = st.weightG }
    LaunchedEffect(refW) {
        stableMs = 0L
        while (true) { delay(200); stableMs += 200 }
    }
    val stable = stableMs >= 1500L

    LaunchedEffect(Unit) { vm.calibrator.clearMessage() }
    DisposableEffect(Unit) {
        onDispose { if (vm.calibrator.ui.value.node != null) vm.calibrator.cancel() }
    }

    fun persisted(i: Int): Boolean {
        val s = WSTEPS[i]
        return when (s.kind) {
            Kind.TARE -> marks["tare"] != null
            Kind.SCALE -> marks["scale"] != null
            Kind.VAC -> marks["vac"] != null
            Kind.NODE -> calib[s.node!!] != null
            Kind.FG -> marks["fg"] != null
        }
    }

    fun goTo(i: Int) {
        idx = i
        acted = false
        startedAt = System.currentTimeMillis()
        revs = ""
        vm.calibrator.clearMessage()
    }

    fun next() {
        if (idx in 0..7) done[idx] = true
        goTo(if (idx < 7) idx + 1 else SUMMARY)
    }

    val step = if (idx in 0..7) WSTEPS[idx] else null
    val subtitle = when (idx) {
        START -> "8 шагов · около 5 минут"
        SUMMARY -> "Готово"
        else -> "Шаг ${idx + 1} из 8"
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        ScreenTitle("Мастер калибровки", subtitle = subtitle, onBack = { vm.back() })
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0..7) {
                val c = when {
                    done[i] -> SrmColors.Ok
                    i == idx -> SrmColors.Accent
                    else -> Color.White.copy(alpha = 0.12f)
                }
                Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(c))
            }
        }

        // тело шага прокручивается, кнопки остаются внизу
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (idx == START) {
                GlassCard {
                    Text("Перед началом", color = SrmColors.Muted, fontSize = 13.sp)
                    Text("Пустой стакан на весах, колпак снят, трубки в ёмкостях, мешалка внизу для шага FG.", color = SrmColors.Text, fontSize = 14.sp)
                }
                GlassCard(padding = 10.dp) {
                    WSTEPS.forEachIndexed { i, s ->
                        if (i > 0) RowDivider()
                        val ok = persisted(i)
                        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(22.dp).clip(CircleShape).background(if (ok) SrmColors.Ok else Color.White.copy(alpha = 0.10f)),
                                contentAlignment = Alignment.Center,
                            ) { Text(if (ok) "✓" else "${i + 1}", color = if (ok) SrmColors.Ink else SrmColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                            Text(s.title, color = SrmColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(start = 10.dp))
                            Text(if (ok) "сделано" else "нужно", color = if (ok) SrmColors.Ok else SrmColors.Muted, fontSize = 11.sp)
                        }
                    }
                }
                if (link != LinkState.READY) Text("Нет связи с платой", color = SrmColors.Danger, fontSize = 13.sp)
                busyReason?.let { Text("$it: калибровка недоступна", color = SrmColors.Danger, fontSize = 13.sp) }
            } else if (idx == SUMMARY) {
                GlassCard {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.CheckCircle, null, tint = SrmColors.Ok, modifier = Modifier.size(64.dp))
                        Text("Калибровка пройдена", color = SrmColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text("Сделано ${(0..7).count { persisted(it) }} из 8", color = SrmColors.Muted, fontSize = 13.sp)
                    }
                }
                GlassCard(padding = 10.dp) {
                    val rows = listOf(Node.AUGER to "Основа", Node.PUMP_A to "Компонент A", Node.PUMP_B to "Компонент B", Node.PUMP_C to "Компонент C")
                        .map { (n, name) -> name to (calib[n]?.let { rateText(it.gramsPerSec) + " г/с" } ?: "не сделано") } +
                        listOf(
                            "Масштаб весов" to if (marks["scale"] != null) "выполнен" else "не сделано",
                            "Ноль вакуума" to if (marks["vac"] != null) "выполнен" else "не сделано",
                            "FG" to if (st.fgPpr > 0f && marks["fg"] != null) "${fmt1(st.fgPpr)} имп/об" else if (marks["fg"] != null) "выполнен" else "не сделано",
                        )
                    rows.forEachIndexed { i, (a, b) ->
                        if (i > 0) RowDivider()
                        Row(Modifier.fillMaxWidth().heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(a, color = SrmColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(b, color = if (b == "не сделано") SrmColors.PumpC else SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Text("Советуем сохранить резервную копию: Меню → Калибровка → Дополнительно.", color = SrmColors.Muted, fontSize = 12.sp)
            } else if (step != null) {
                StepBody(
                    step, acted, startedAt, prevRate, calib, marks, cui.node, cui.secondsLeft, cui.message, st.weightG, st.vacuumKpa, fgText,
                    revs, { revs = it.replace(',', '.') }, canStart, !demo && !alarm,
                    stable = stable, knownG = knownG, onKnownG = { knownG = it.filter { c -> c.isDigit() } },
                    onStartFg = { vm.fgCalStart() },
                )
            }
        }

        // нижние кнопки
        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when {
                idx == START -> {
                    val first = (0..7).firstOrNull { !persisted(it) }
                    PrimaryButton(if (first == null) "Пройти заново" else "Начать с шага ${first + 1}", enabled = canStart) {
                        for (i in 0..7) done[i] = if (first == null) false else persisted(i)
                        goTo(first ?: 0)
                    }
                    if (first != null && (0..7).any { persisted(it) }) {
                        TextButton(onClick = { for (i in 0..7) done[i] = false; goTo(0) }, modifier = Modifier.fillMaxWidth(), enabled = canStart) {
                            Text("Пройти все заново", color = SrmColors.Accent)
                        }
                    }
                }
                idx == SUMMARY -> PrimaryButton("Готово") { vm.back() }
                step != null -> {
                    val nextTitle = if (idx < 7) "Дальше: ${WSTEPS[idx + 1].title}" else "К итогу"
                    when (step.kind) {
                        Kind.TARE -> if (!acted) PrimaryButton("Тарировать", enabled = canStart) { vm.tareScale(); acted = true }
                        else PrimaryButton(nextTitle) { next() }
                        Kind.SCALE -> if (!acted) PrimaryButton("Применить масштаб", enabled = canStart && (knownG.toIntOrNull() ?: 0) > 0) { vm.calibrateScale(knownG.toIntOrNull() ?: 100); acted = true }
                        else PrimaryButton(nextTitle) { next() }
                        Kind.VAC -> if (!acted) PrimaryButton("Обнулить", enabled = canStart) { vm.zeroVacuum(); acted = true }
                        else PrimaryButton(nextTitle) { next() }
                        Kind.NODE -> {
                            val node = step.node!!
                            val running = cui.node == node
                            val result = !running && acted && (calib[node]?.at ?: 0L) >= startedAt
                            when {
                                running -> OutlinedButton(onClick = { vm.calibrator.cancel() }, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                                    Text("Отмена", color = SrmColors.Text, fontSize = 16.sp)
                                }
                                result -> {
                                    PrimaryButton(nextTitle) { next() }
                                    TextButton(onClick = { acted = false }, modifier = Modifier.fillMaxWidth()) { Text("Повторить этот шаг", color = SrmColors.Accent) }
                                }
                                acted -> PrimaryButton("Повторить", enabled = canStart) { acted = false }
                                else -> PrimaryButton("Начать", enabled = canStart) {
                                    prevRate = calib[node]?.gramsPerSec
                                    startedAt = System.currentTimeMillis()
                                    acted = true
                                    vm.calibrator.start(node)
                                }
                            }
                        }
                        Kind.FG -> {
                            val fgDone = (marks["fg"] ?: 0L) >= startedAt && startedAt > 0L
                            if (fgDone) PrimaryButton("К итогу") { next() }
                            else PrimaryButton("Применить", enabled = canStart && !demo && !alarm && (revs.toFloatOrNull() ?: 0f) > 0f) {
                                vm.fgCalApply(revs.toFloatOrNull() ?: 0f)
                            }
                        }
                    }
                    if (!(step.kind == Kind.NODE && cui.node == step.node)) {
                        TextButton(onClick = { goTo(if (idx < 7) idx + 1 else SUMMARY) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Пропустить шаг", color = SrmColors.Accent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepBody(
    step: WStep, acted: Boolean, startedAt: Long, prevRate: Float?,
    calib: Map<Node, com.srm.app.data.CalibEntry>, marks: Map<String, Long>,
    runningNode: Node?, secondsLeft: Int, message: String?, weight: Float, vacuum: Float, fgText: String,
    revs: String, onRevs: (String) -> Unit, canStart: Boolean, fgAllowed: Boolean,
    stable: Boolean, knownG: String, onKnownG: (String) -> Unit, onStartFg: () -> Unit,
) {
    val nodeResult = step.kind == Kind.NODE && runningNode != step.node && acted && (calib[step.node!!]?.at ?: 0L) >= startedAt
    GlassCard {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!nodeResult) {
                when (step.kind) {
                    Kind.TARE -> WizardArt(ArtKind.SCALE_EMPTY)
                    Kind.SCALE -> WizardArt(ArtKind.SCALE_WEIGHT)
                    Kind.VAC -> WizardArt(ArtKind.GAUGE)
                    Kind.FG -> WizardArt(ArtKind.MIXER)
                    Kind.NODE -> {
                        val running = runningNode == step.node
                        val lvl = if (running) 0.12f + 0.8f * (1f - secondsLeft.toFloat() / Calibrator.RUN_SECONDS) else 0.3f
                        WizardArt(ArtKind.CUP, color = levelColor(step.node!!), level = lvl)
                    }
                }
            }
            Text(step.title, color = SrmColors.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            when (step.kind) {
                Kind.TARE -> {
                    Text("Уберите всё с платформы весов: платформа должна быть пустой.", color = SrmColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Вес ${fmtG(weight)}", true)
                        Chip(if (stable) "Стабильно" else "Меняется", stable)
                    }
                    if (acted) DoneLine("Тара задана")
                }
                Kind.SCALE -> {
                    Text("Поставьте гирю в центр платформы (после тары) и дождитесь, когда показание перестанет меняться.", color = SrmColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("Вес ${fmtG(weight)}", true)
                        Chip(if (stable) "Стабильно" else "Меняется", stable)
                    }
                    OutlinedTextField(
                        knownG, onKnownG, label = { Text("Масса груза, г") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = { Text("Нет гири 100 г: возьмите любой известный груз и введите его массу", fontSize = 11.sp) },
                    )
                    if (acted) DoneLine("Масштаб задан")
                }
                Kind.VAC -> {
                    Text("Снимите колпак или откройте клапан: датчик должен быть при атмосферном давлении.", color = SrmColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                    Chip("Сейчас ${fmt1(vacuum)} кПа", true)
                    if (acted) DoneLine("Ноль вакуума задан")
                }
                Kind.NODE -> {
                    val node = step.node!!
                    val running = runningNode == node
                    val entry = calib[node]
                    val result = !running && acted && (entry?.at ?: 0L) >= startedAt
                    if (running) {
                        Text("Узел работает. Не трогайте стакан.", color = SrmColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                        Text("$secondsLeft с", color = SrmColors.Text, fontSize = 44.sp, fontWeight = FontWeight.SemiBold)
                        LinearProgressIndicator(
                            progress = { 1f - secondsLeft.toFloat() / Calibrator.RUN_SECONDS },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = SrmColors.Accent, trackColor = Color.White.copy(alpha = 0.10f),
                        )
                        Chip("Вес ${fmtG(weight)}", false)
                    } else if (result && entry != null) {
                        Icon(Icons.Filled.CheckCircle, null, tint = SrmColors.Ok, modifier = Modifier.size(56.dp))
                        Text("${rateText(entry.gramsPerSec)} г/с", color = SrmColors.Text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
                        Text("≈ ${fmt1(entry.gramsPerSec * Calibrator.RUN_SECONDS)} г за ${Calibrator.RUN_SECONDS} с" +
                            (prevRate?.let { " · прошлый раз ${rateText(it)} г/с" } ?: ""), color = SrmColors.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                        if (prevRate != null && prevRate > 0f) {
                            val pct = (entry.gramsPerSec - prevRate) / prevRate * 100f
                            if (abs(pct) <= 10f) Text("Отличие от прошлой калибровки ${fmt1(abs(pct))} %, это нормально", color = SrmColors.Ok, fontSize = 13.sp, textAlign = TextAlign.Center)
                            else Text("Отличие ${fmt1(abs(pct))} %: проверьте, нет ли воздуха в трубке и хватает ли жидкости в ёмкости", color = SrmColors.PumpC, fontSize = 13.sp, textAlign = TextAlign.Center)
                        }
                    } else if (acted) {
                        Text(message ?: "Калибровка не завершена", color = SrmColors.Danger, fontSize = 14.sp, textAlign = TextAlign.Center)
                    } else {
                        Text("Пустой стакан на весах, трубка этого узла в ёмкости. Узел работает ${Calibrator.RUN_SECONDS} с, приложение считает граммы в секунду.",
                            color = SrmColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                        if (entry != null) Chip("Сейчас ${rateText(entry.gramsPerSec)} г/с", true)
                    }
                }
                Kind.FG -> {
                    val fgDone = (marks["fg"] ?: 0L) >= startedAt && startedAt > 0L
                    Text("Мешалка вращается 10 с только внизу. Опустите её кнопкой «вниз» на приборе, нажмите «Старт», посчитайте обороты выходного вала и введите число. Шаг можно пропустить: плата хранит прошлое значение.",
                        color = SrmColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                    OutlinedButton(onClick = onStartFg, enabled = canStart && fgAllowed) { Text("Старт 10 с", color = SrmColors.Text) }
                    OutlinedTextField(
                        revs, onRevs, label = { Text("Оборотов") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    if (fgText.isNotEmpty()) Text(fgText, color = if (fgDone) SrmColors.Ok else SrmColors.Text, fontSize = 13.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun DoneLine(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Filled.CheckCircle, null, tint = SrmColors.Ok, modifier = Modifier.size(20.dp))
        Text(text, color = SrmColors.Ok, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}
