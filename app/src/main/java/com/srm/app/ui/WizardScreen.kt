package com.srm.app.ui


import com.srm.app.S
import com.srm.app.R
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
    WStep(S(R.string.s384), Kind.TARE),
    WStep(S(R.string.s385), Kind.SCALE),
    WStep(S(R.string.s386), Kind.VAC),
    WStep(S(R.string.s210), Kind.NODE, Node.AUGER),
    WStep(S(R.string.s039), Kind.NODE, Node.PUMP_A),
    WStep(S(R.string.s040), Kind.NODE, Node.PUMP_B),
    WStep(S(R.string.s041), Kind.NODE, Node.PUMP_C),
    WStep(S(R.string.s387), Kind.FG),
)

private const val SUMMARY = 8
private const val START = -1

private fun rateText(v: Float) = String.format(Locale.getDefault(), "%.2f", v)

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
    val fgStage by vm.fgCalStage.collectAsState()

    val canStart = link == LinkState.READY && busyReason == null
    var idx by remember { mutableIntStateOf(START) }
    val done = remember { mutableStateListOf(false, false, false, false, false, false, false, false) }
    var acted by remember { mutableStateOf(false) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var prevRate by remember { mutableStateOf<Float?>(null) }
    var revs by remember { mutableStateOf("") }
    LaunchedEffect(fgStage) { if (fgStage == 2 && revs.isEmpty()) revs = "20" }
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
        START -> S(R.string.s388)
        SUMMARY -> S(R.string.s094)
        else -> S(R.string.s389, idx + 1)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        ScreenTitle(S(R.string.s390), subtitle = subtitle, onBack = { vm.back() })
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
                    Text(S(R.string.s391), color = SrmColors.Muted, fontSize = 13.sp)
                    Text(S(R.string.s392), color = SrmColors.Text, fontSize = 14.sp)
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
                            Text(if (ok) S(R.string.s393) else S(R.string.s394), color = if (ok) SrmColors.Ok else SrmColors.Muted, fontSize = 11.sp)
                        }
                    }
                }
                if (link != LinkState.READY) Text(S(R.string.s059), color = SrmColors.Danger, fontSize = 13.sp)
                busyReason?.let { Text(S(R.string.s134, it), color = SrmColors.Danger, fontSize = 13.sp) }
            } else if (idx == SUMMARY) {
                GlassCard {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.CheckCircle, null, tint = SrmColors.Ok, modifier = Modifier.size(64.dp))
                        Text(S(R.string.s395), color = SrmColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text(S(R.string.s396, (0..7).count { persisted(it) }), color = SrmColors.Muted, fontSize = 13.sp)
                    }
                }
                GlassCard(padding = 10.dp) {
                    val rows = listOf(Node.AUGER to S(R.string.s210), Node.PUMP_A to S(R.string.s039), Node.PUMP_B to S(R.string.s040), Node.PUMP_C to S(R.string.s041))
                        .map { (n, name) -> name to (calib[n]?.let { rateText(it.gramsPerSec) + S(R.string.s397) } ?: S(R.string.s398)) } +
                        listOf(
                            S(R.string.s399) to if (marks["scale"] != null) S(R.string.s400) else S(R.string.s398),
                            S(R.string.s386) to if (marks["vac"] != null) S(R.string.s400) else S(R.string.s398),
                            "FG" to if (st.fgPpr > 0f && marks["fg"] != null) S(R.string.s401, fmt1(st.fgPpr)) else if (marks["fg"] != null) S(R.string.s400) else S(R.string.s398),
                        )
                    rows.forEachIndexed { i, (a, b) ->
                        if (i > 0) RowDivider()
                        Row(Modifier.fillMaxWidth().heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(a, color = SrmColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(b, color = if (b == S(R.string.s398)) SrmColors.PumpC else SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Text(S(R.string.s402), color = SrmColors.Muted, fontSize = 12.sp)
            } else if (step != null) {
                StepBody(
                    step, acted, startedAt, prevRate, calib, marks, cui.node, cui.secondsLeft, cui.message, st.weightG, st.vacuumKpa, fgText,
                    revs, { revs = it.replace(',', '.') }, canStart, !demo && !alarm,
                    stable = stable, knownG = knownG, onKnownG = { knownG = it.filter { c -> c.isDigit() } },
                    onStartFg = { vm.fgCalStart() }, fgStage = fgStage, onStopFg = { vm.fgCalCancel() }, onJogFg = { vm.fgCalJog() },
                )
            }
        }

        // нижние кнопки
        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when {
                idx == START -> {
                    val first = (0..7).firstOrNull { !persisted(it) }
                    PrimaryButton(if (first == null) S(R.string.s403) else S(R.string.s404, first + 1), enabled = canStart) {
                        for (i in 0..7) done[i] = if (first == null) false else persisted(i)
                        goTo(first ?: 0)
                    }
                    if (first != null && (0..7).any { persisted(it) }) {
                        TextButton(onClick = { for (i in 0..7) done[i] = false; goTo(0) }, modifier = Modifier.fillMaxWidth(), enabled = canStart) {
                            Text(S(R.string.s405), color = SrmColors.Accent)
                        }
                    }
                }
                idx == SUMMARY -> PrimaryButton(S(R.string.s094)) { vm.back() }
                step != null -> {
                    val nextTitle = if (idx < 7) S(R.string.s406, WSTEPS[idx + 1].title) else S(R.string.s407)
                    when (step.kind) {
                        Kind.TARE -> if (!acted) PrimaryButton(S(R.string.s151), enabled = canStart) { vm.tareScale(); acted = true }
                        else PrimaryButton(nextTitle) { next() }
                        Kind.SCALE -> if (!acted) PrimaryButton(S(R.string.s408), enabled = canStart && (knownG.toIntOrNull() ?: 0) > 0) { vm.calibrateScale(knownG.toIntOrNull() ?: 100); acted = true }
                        else PrimaryButton(nextTitle) { next() }
                        Kind.VAC -> if (!acted) PrimaryButton(S(R.string.s157), enabled = canStart) { vm.zeroVacuum(); acted = true }
                        else PrimaryButton(nextTitle) { next() }
                        Kind.NODE -> {
                            val node = step.node!!
                            val running = cui.node == node
                            val result = !running && acted && (calib[node]?.at ?: 0L) >= startedAt
                            when {
                                running -> OutlinedButton(onClick = { vm.calibrator.cancel() }, modifier = Modifier.fillMaxWidth().height(54.dp)) {
                                    Text(S(R.string.s148), color = SrmColors.Text, fontSize = 16.sp)
                                }
                                result -> {
                                    PrimaryButton(nextTitle) { next() }
                                    TextButton(onClick = { acted = false }, modifier = Modifier.fillMaxWidth()) { Text(S(R.string.s409), color = SrmColors.Accent) }
                                }
                                acted -> PrimaryButton(S(R.string.s410), enabled = canStart) { acted = false }
                                else -> PrimaryButton(S(R.string.s411), enabled = canStart) {
                                    prevRate = calib[node]?.gramsPerSec
                                    startedAt = System.currentTimeMillis()
                                    acted = true
                                    vm.calibrator.start(node)
                                }
                            }
                        }
                        Kind.FG -> {
                            val fgDone = (marks["fg"] ?: 0L) >= startedAt && startedAt > 0L
                            if (fgDone) PrimaryButton(S(R.string.s407)) { next() }
                            else PrimaryButton(S(R.string.s496), enabled = canStart && !demo && !alarm && fgStage == 2 && (revs.toIntOrNull() ?: 0) > 0) {
                                vm.fgCalApply(revs.toIntOrNull() ?: 0)
                            }
                        }
                    }
                    if (!(step.kind == Kind.NODE && cui.node == step.node)) {
                        TextButton(onClick = { goTo(if (idx < 7) idx + 1 else SUMMARY) }, modifier = Modifier.fillMaxWidth()) {
                            Text(S(R.string.s412), color = SrmColors.Accent)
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
    fgStage: Int = 0, onStopFg: () -> Unit = {}, onJogFg: () -> Unit = {},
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
                    Text(S(R.string.s413), color = SrmColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(S(R.string.s414, fmtG(weight)), true)
                        Chip(if (stable) S(R.string.s415) else S(R.string.s416), stable)
                    }
                    if (acted) DoneLine(S(R.string.s417))
                }
                Kind.SCALE -> {
                    Text(S(R.string.s418), color = SrmColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(S(R.string.s414, fmtG(weight)), true)
                        Chip(if (stable) S(R.string.s415) else S(R.string.s416), stable)
                    }
                    OutlinedTextField(
                        knownG, onKnownG, label = { Text(S(R.string.s419)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = { Text(S(R.string.s420), fontSize = 11.sp) },
                    )
                    if (acted) DoneLine(S(R.string.s421))
                }
                Kind.VAC -> {
                    Text(S(R.string.s422), color = SrmColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                    Chip(S(R.string.s423, fmt1(vacuum)), true)
                    if (acted) DoneLine(S(R.string.s424))
                }
                Kind.NODE -> {
                    val node = step.node!!
                    val running = runningNode == node
                    val entry = calib[node]
                    val result = !running && acted && (entry?.at ?: 0L) >= startedAt
                    if (running) {
                        Text(S(R.string.s425), color = SrmColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                        Text(S(R.string.s145, secondsLeft), color = SrmColors.Text, fontSize = 44.sp, fontWeight = FontWeight.SemiBold)
                        LinearProgressIndicator(
                            progress = { 1f - secondsLeft.toFloat() / Calibrator.RUN_SECONDS },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = SrmColors.Accent, trackColor = Color.White.copy(alpha = 0.10f),
                        )
                        Chip(S(R.string.s414, fmtG(weight)), false)
                    } else if (result && entry != null) {
                        Icon(Icons.Filled.CheckCircle, null, tint = SrmColors.Ok, modifier = Modifier.size(56.dp))
                        Text(S(R.string.s426, rateText(entry.gramsPerSec)), color = SrmColors.Text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
                        Text(S(R.string.s427, fmt1(entry.gramsPerSec * Calibrator.RUN_SECONDS), Calibrator.RUN_SECONDS) +
                            (prevRate?.let { S(R.string.s428, rateText(it)) } ?: ""), color = SrmColors.Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                        if (prevRate != null && prevRate > 0f) {
                            val pct = (entry.gramsPerSec - prevRate) / prevRate * 100f
                            if (abs(pct) <= 10f) Text(S(R.string.s429, fmt1(abs(pct))), color = SrmColors.Ok, fontSize = 13.sp, textAlign = TextAlign.Center)
                            else Text(S(R.string.s430, fmt1(abs(pct))), color = SrmColors.PumpC, fontSize = 13.sp, textAlign = TextAlign.Center)
                        }
                    } else if (acted) {
                        Text(message ?: S(R.string.s431), color = SrmColors.Danger, fontSize = 14.sp, textAlign = TextAlign.Center)
                    } else {
                        Text(S(R.string.s432, Calibrator.RUN_SECONDS),
                            color = SrmColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                        if (entry != null) Chip(S(R.string.s433, rateText(entry.gramsPerSec)), true)
                    }
                }
                Kind.FG -> {
                    val fgDone = (marks["fg"] ?: 0L) >= startedAt && startedAt > 0L
                    Text(S(R.string.s434),
                        color = SrmColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
                    when (fgStage) {
                        0 -> OutlinedButton(onClick = onStartFg, enabled = canStart && fgAllowed) { Text(S(R.string.s493), color = SrmColors.Text) }
                        1 -> OutlinedButton(onClick = onStopFg) { Text(S(R.string.s148), color = SrmColors.Text) }
                        else -> OutlinedButton(onClick = onJogFg, enabled = fgStage == 2) { Text(S(R.string.s494), color = SrmColors.Text) }
                    }
                    if (fgStage >= 2) OutlinedTextField(
                        revs, onRevs, label = { Text(S(R.string.s165)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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
