package com.srm.app.ui


import com.srm.app.S
import com.srm.app.R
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
import androidx.compose.material3.TextButton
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
    if (pumps.isNotEmpty()) add(pumps.joinToString("/") { when (it) { Node.PUMP_A -> "A"; Node.PUMP_B -> "B"; Node.PUMP_C -> "C"; else -> S(R.string.s122) } })
    if (marks["tare"] == null || marks["scale"] == null) add(S(R.string.s099))
    if (marks["vac"] == null) add(S(R.string.s103))
    if (marks["fg"] == null) add("FG")
}

private fun markText(t: Long?): String = if (t == null) S(R.string.s123) else S(R.string.s124, dateText(t))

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
            S(R.string.s125)
        } catch (e: Exception) { S(R.string.s126, e.message ?: "") }
    }
    val loader = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) backupMsg = try {
            val text = ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            when (val n = vm.importBackup(text)) {
                -2 -> S(R.string.s127)
                -1 -> S(R.string.s128)
                else -> S(R.string.s129, n)
            }
        } catch (e: Exception) { S(R.string.s130, e.message ?: "") }
    }

    var extraOpen by remember { mutableStateOf(false) }
    val missing = calibMissing(calib, marks)
    val total = CALIBRATED_NODES.size + 4
    val done = CALIBRATED_NODES.count { calib[it] != null } + listOf("tare", "scale", "vac", "fg").count { marks[it] != null }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle(S(R.string.s131), subtitle = S(R.string.s132, done, total), onBack = { vm.back() })
        androidx.compose.material3.LinearProgressIndicator(
            progress = { done.toFloat() / total },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = SrmColors.Ok, trackColor = Color.White.copy(alpha = 0.10f),
        )
        PrimaryButton(S(R.string.s133), enabled = busyReason == null) { vm.go(com.srm.app.Screen.Wizard) }
        busyReason?.takeIf { !busy }?.let { Text(S(R.string.s134, it), color = SrmColors.Danger, fontSize = 13.sp) }
        if (link != LinkState.READY) Text(S(R.string.s135), color = SrmColors.Muted, fontSize = 13.sp)

        val pumpsMissing = CALIBRATED_NODES.count { calib[it] == null }
        SectionCard(
            S(R.string.s136),
            hint = S(R.string.s137, com.srm.app.machine.Calibrator.RUN_SECONDS),
            chip = { if (pumpsMissing > 0) StatusChip(S(R.string.s138, pumpsMissing), false) else StatusChip(S(R.string.s094), true) },
        ) {
            CALIBRATED_NODES.forEachIndexed { i, n ->
                val e = calib[n]
                val title = when (n) {
                    Node.PUMP_A -> S(R.string.s139)
                    Node.PUMP_B -> S(R.string.s140)
                    Node.PUMP_C -> S(R.string.s141)
                    else -> S(R.string.s142)
                }
                val sub = if (e == null) S(R.string.s143) else
                    S(R.string.s144, String.format(Locale.getDefault(), "%.2f", e.gramsPerSec), dateText(e.at))
                if (i > 0) RowDivider()
                CalibLine(title, sub, if (busy && cui.node == n) S(R.string.s145, cui.secondsLeft) else if (e == null) S(R.string.s146) else S(R.string.s147),
                    ready && !busy, e == null) { vm.calibrator.start(n) }
            }
            if (busy) OutlinedButton(onClick = { vm.calibrator.cancel() }) { Text(S(R.string.s148), color = SrmColors.Danger) }
            cui.message?.let { Text(it, color = SrmColors.Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }

        val scaleMissing = listOf("tare", "scale").count { marks[it] == null }
        SectionCard(S(R.string.s077), chip = { if (scaleMissing > 0) StatusChip(S(R.string.s138, scaleMissing), false) else StatusChip(S(R.string.s094), true) }) {
            CalibLine(S(R.string.s149), S(R.string.s150, fmtG(st.weightG), markText(marks["tare"])), S(R.string.s151), ready && !busy, marks["tare"] == null) { vm.tareScale() }
            RowDivider()
            CalibLine(S(R.string.s152), S(R.string.s153, markText(marks["scale"])), S(R.string.s115), ready && !busy, marks["scale"] == null) { vm.calibrateScale(100) }
        }

        val vmMissing = listOf("vac", "fg").count { marks[it] == null }
        SectionCard(S(R.string.s154), chip = { if (vmMissing > 0) StatusChip(S(R.string.s138, vmMissing), false) else StatusChip(S(R.string.s094), true) }) {
            CalibLine(S(R.string.s155), S(R.string.s156, fmt1(st.vacuumKpa), markText(marks["vac"])), S(R.string.s157), ready && !busy, marks["vac"] == null) { vm.zeroVacuum() }
            RowDivider()
            val cal by vm.fgCal.collectAsState()
            val fgReady = link == LinkState.READY && !demo && busyReason == null && !alarm
            Text(S(R.string.s158), color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (link != LinkState.READY || st.fgPpr <= 0f) S(R.string.s159)
                else S(R.string.s162, fmt1(st.mixerAngleDeg), if (st.zeroValid) S(R.string.s160) else S(R.string.s161), String.format(java.util.Locale.US, "%.2f", st.fgPpr), markText(marks["fg"])),
                color = SrmColors.Muted, fontSize = 12.sp,
            )
            Text(S(R.string.s163), color = SrmColors.Muted, fontSize = 12.sp)
            if (cal.isNotEmpty()) Text(cal, color = SrmColors.Text, fontSize = 14.sp)
            val fgStage by vm.fgCalStage.collectAsState()
            val fgSpd by vm.fgCalSpeed.collectAsState()
            if (fgStage == 0) Stepper(S(R.string.s498), fgSpd, 5, 5..50) { v -> vm.fgCalSpeed.value = v }
            var revs by remember { mutableStateOf("20") }
            if (fgStage >= 2) androidx.compose.material3.OutlinedTextField(
                revs, { revs = it.filter { c -> c.isDigit() }.take(3) }, label = { Text(S(R.string.s165), maxLines = 1, softWrap = false) }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                when (fgStage) {
                    0 -> OutlinedButton(onClick = { vm.fgCalStart() }, enabled = fgReady) { Text(S(R.string.s493), color = SrmColors.Text) }
                    1 -> OutlinedButton(onClick = { vm.fgCalCancel() }) { Text(S(R.string.s148), color = SrmColors.Text) }
                    else -> {
                        OutlinedButton(onClick = { vm.fgCalJog() }, enabled = fgStage == 2, modifier = Modifier.weight(1f)) { Text(S(R.string.s494), color = SrmColors.Text, maxLines = 1) }
                        Button(onClick = { vm.fgCalApply(revs.toIntOrNull() ?: 0) }, enabled = fgStage == 2 && (revs.toIntOrNull() ?: 0) > 0, modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink)) { Text(S(R.string.s496), fontWeight = FontWeight.Bold, maxLines = 1) }
                    }
                }
            }
            if (fgStage >= 2) TextButton(onClick = { vm.fgCalCancel() }, modifier = Modifier.fillMaxWidth()) { Text(S(R.string.s148), color = SrmColors.Muted) }
            RowDivider()
            val mixMsg by vm.mixTest.collectAsState()
            val mixRun by vm.mixTestRunning.collectAsState()
            Text(S(R.string.s463), color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(S(R.string.s468), color = SrmColors.Muted, fontSize = 12.sp)
            var mixPct by remember { mutableStateOf(20) }
            Stepper(S(R.string.s470), mixPct, 5, 5..100) { v -> mixPct = v }
            if (mixMsg.isNotEmpty()) Text(mixMsg, color = SrmColors.Text, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { vm.mixTestStart(false, mixPct) }, enabled = fgReady && !mixRun) { Text(S(R.string.s464), color = SrmColors.Text) }
                OutlinedButton(onClick = { vm.mixTestStart(true, mixPct) }, enabled = fgReady && !mixRun) { Text(S(R.string.s465), color = SrmColors.Text) }
                Button(onClick = { vm.mixTestStop() }, enabled = mixRun,
                    colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink)) { Text(S(R.string.s469), fontWeight = FontWeight.Bold) }
            }
            RowDivider()
            CalibLine(S(R.string.s167), S(R.string.s168), S(R.string.s169), fgReady && st.zeroValid, false) { vm.parkTest() }
            Stepper(S(R.string.s170), s.parkSpeed, 5, 5..40) { v -> vm.updateSettings { it.copy(parkSpeed = v) } }
        }

        GlassCard(padding = 12.dp) {
            Row(Modifier.fillMaxWidth().clickable { extraOpen = !extraOpen }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(S(R.string.s171), color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(S(R.string.s172), color = SrmColors.Muted, fontSize = 12.sp)
                }
                androidx.compose.material3.Icon(
                    if (extraOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    null, tint = SrmColors.Muted,
                )
            }
            if (extraOpen) {
                RowDivider()
                Text(
                    S(R.string.s173),
                    color = SrmColors.Muted, fontSize = 12.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { saver.launch("srm-backup.json") }) { Text(S(R.string.s174), color = SrmColors.Text) }
                    OutlinedButton(onClick = { loader.launch(arrayOf("*/*")) }, enabled = busyReason == null) { Text(S(R.string.s175), color = SrmColors.Text) }
                }
                backupMsg?.let { Text(it, color = SrmColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        if (missing.isEmpty()) Text(S(R.string.s176), color = SrmColors.Ok, fontSize = 12.sp)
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
        0 -> S(R.string.s177)
        1 -> S(R.string.s178)
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ms))
    }
}
