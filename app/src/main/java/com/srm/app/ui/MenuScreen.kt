package com.srm.app.ui


import com.srm.app.S
import com.srm.app.R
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
import androidx.compose.material.icons.filled.List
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

/** Меню: группы «для работы», «для наладки», «прочее». */
@Composable
fun MenuScreen(vm: AppViewModel) {
    val calib by vm.calib.collectAsState()
    val marks by vm.marks.collectAsState()
    val st by vm.ble.state.collectAsState()
    val link by vm.ble.link.collectAsState()
    val s by vm.settings.collectAsState()
    val log by vm.eventLog.items.collectAsState()
    val demo by vm.ble.demo.collectAsState()
    val missing = calibMissing(calib, marks)
    val grams = { v: Float -> S(R.string.s285, v.toInt()) }
    val fwText = if (link != LinkState.READY) S(R.string.s093) else if (st.fwVersion > 0) S(R.string.s233, st.fwVersion) else S(R.string.s234)
    val groups = listOf(
        S(R.string.s503) to listOf(
            MenuItem(Screen.Process, S(R.string.s235), Icons.Filled.Edit, S(R.string.s236, s.mixSeconds / 60, s.dripSeconds / 60)),
            MenuItem(Screen.Caps, S(R.string.s506), Icons.Filled.List,
                "A ${grams(s.capA)} · B ${grams(s.capB)} · C ${grams(s.capC)} · ${S(R.string.s122)} ${grams(s.capBase)}"),
            MenuItem(Screen.Journal, S(R.string.s214), Icons.Filled.Warning,
                if (log.isEmpty()) S(R.string.s230) else S(R.string.s231, log.count { it.kind == com.srm.app.data.LogKind.ERROR }, log.size)),
        ),
        S(R.string.s504) to listOf(
            MenuItem(Screen.Calib, S(R.string.s131), Icons.Filled.Build,
                if (missing.isEmpty()) S(R.string.s227) else S(R.string.s228) + missing.joinToString(", "), warn = missing.isNotEmpty()),
            MenuItem(Screen.Test, S(R.string.s104), Icons.Filled.Refresh, S(R.string.s229)),
        ),
        S(R.string.s505) to listOf(
            MenuItem(Screen.Prefs, S(R.string.s507), Icons.Filled.SettingsIcon, if (demo) S(R.string.s513) else S(R.string.s508), warn = demo),
            MenuItem(Screen.About, S(R.string.s511), Icons.Filled.Info, "${vm.updater.currentName} · $fwText"),
        ),
    )
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenTitle(S(R.string.s185), S(R.string.s238))
        groups.forEach { (header, items) ->
            Text(header, color = SrmColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            items.forEach { m -> MenuRow(m) { vm.go(m.screen) } }
        }
    }
}

@Composable
private fun MenuRow(m: MenuItem, onClick: () -> Unit) {
    GlassCard(Modifier.clickable(onClick = onClick), padding = 12.dp) {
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

@Composable
private fun FirmwareCard(vm: AppViewModel) {
    val st by vm.ble.state.collectAsState()
    val demo by vm.ble.demo.collectAsState()
    val fwState by vm.fw.state.collectAsState()
    val link by vm.ble.link.collectAsState()
    val batch by vm.runner.ui.collectAsState()
    val alarm by vm.alarm.collectAsState()
        GlassCard {
            Text(S(R.string.s239), color = SrmColors.Muted, fontSize = 13.sp)
            Text(
                when {
                    demo -> S(R.string.s240)
                    link != LinkState.READY -> S(R.string.s241)
                    !vm.ble.otaSupported -> S(R.string.s242)
                    st.fwVersion == 0 -> S(R.string.s243)
                    else -> S(R.string.s244, st.fwVersion)
                },
                color = SrmColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(
                when (val f = fwState) {
                    FwState.Idle -> S(R.string.s245)
                    FwState.Checking -> S(R.string.s246)
                    FwState.UpToDate -> S(R.string.s247)
                    is FwState.Available -> S(R.string.s248, f.info.version)
                    is FwState.Downloading -> S(R.string.s249, f.percent)
                    is FwState.Uploading -> S(R.string.s250, f.percent)
                    FwState.Finishing -> S(R.string.s251)
                    FwState.Done -> S(R.string.s252)
                    is FwState.Failed -> f.message
                },
                color = if (fwState is FwState.Failed) SrmColors.Danger else SrmColors.Text, fontSize = 14.sp,
            )
            val busy = fwState is FwState.Downloading || fwState is FwState.Uploading || fwState is FwState.Finishing
            val canInstall = link == LinkState.READY && vm.ble.otaSupported && !demo && !batch.active && !alarm
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.checkFirmware() }, enabled = !busy && fwState !is FwState.Checking) {
                    Text(S(R.string.s169), color = SrmColors.Text)
                }
                (fwState as? FwState.Available)?.let { a ->
                    Button(
                        onClick = { vm.installFirmware(a.info) }, enabled = canInstall,
                        colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink),
                    ) { Text(S(R.string.s025), fontWeight = FontWeight.Bold) }
                }
                if (busy) OutlinedButton(onClick = { vm.cancelFirmware() }) { Text(S(R.string.s148), color = SrmColors.Danger) }
            }
        }
}

@Composable
fun ProcessScreen(vm: AppViewModel) {
    val s by vm.settings.collectAsState()
    fun upd(f: (Settings) -> Settings) = vm.updateSettings(f)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle(S(R.string.s235), subtitle = S(R.string.s253), onBack = { vm.back() })
        SectionCard(S(R.string.s277)) {
            IntParam(S(R.string.s499), S(R.string.s065), s.speedA, 5, 20..100, { "${it} %" }) { v -> upd { it.copy(speedA = v) } }
            RowDivider()
            IntParam(S(R.string.s499), S(R.string.s066), s.speedB, 5, 20..100, { "${it} %" }) { v -> upd { it.copy(speedB = v) } }
            RowDivider()
            IntParam(S(R.string.s499), S(R.string.s067), s.speedC, 5, 20..100, { "${it} %" }) { v -> upd { it.copy(speedC = v) } }
            RowDivider()
            IntParam(S(R.string.s278), S(R.string.s279), s.slowPercent, 5, 10..100, { "${it} %" }) { v -> upd { it.copy(slowPercent = v) } }
            RowDivider()
            IntParam(S(R.string.s280), S(R.string.s281), s.stallSeconds, 1, 2..30, { S(R.string.s145, it) }) { v -> upd { it.copy(stallSeconds = v) } }
            Text(S(R.string.s268), color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
            Text(S(R.string.s269), color = SrmColors.Muted, fontSize = 12.sp)
            IntParam(S(R.string.s065), "", s.retractA, 5, 0..100, { fmt1(it / 10f) + S(R.string.s270) }) { v -> upd { it.copy(retractA = v) } }
            RowDivider()
            IntParam(S(R.string.s066), "", s.retractB, 5, 0..100, { fmt1(it / 10f) + S(R.string.s270) }) { v -> upd { it.copy(retractB = v) } }
            RowDivider()
            IntParam(S(R.string.s067), "", s.retractC, 5, 0..100, { fmt1(it / 10f) + S(R.string.s270) }) { v -> upd { it.copy(retractC = v) } }
            RowDivider()
            IntParam(S(R.string.s500), S(R.string.s501), s.retractSpeed, 5, 20..100, { "${it} %" }) { v -> upd { it.copy(retractSpeed = v) } }
        }
        SectionCard(S(R.string.s254)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(S(R.string.s488), color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(S(R.string.s489), color = SrmColors.Muted, fontSize = 12.sp)
                }
                androidx.compose.material3.Switch(checked = s.useVacuum, onCheckedChange = { v -> upd { it.copy(useVacuum = v) } })
            }
            RowDivider()
            IntParam(S(R.string.s257), S(R.string.s258), s.descentSpeed, 5, 5..60, { "${it} %" }) { v -> upd { it.copy(descentSpeed = v) } }
            RowDivider()
            IntParam(S(R.string.s259), S(R.string.s260), s.startSeconds, 1, 0..60, { S(R.string.s145, it) }) { v -> upd { it.copy(startSeconds = v) } }
            RowDivider()
            IntParam(S(R.string.s261), S(R.string.s262), s.mixSpeed, 5, 10..100, { "${it} %" }) { v -> upd { it.copy(mixSpeed = v) } }
            RowDivider()
            IntParam(S(R.string.s255), S(R.string.s256), s.mixSeconds, 10, 10..3600, ::mmss) { v -> upd { it.copy(mixSeconds = v) } }
        }
        SectionCard(S(R.string.s263), chip = { Text(S(R.string.s264), color = SrmColors.Muted, fontSize = 11.sp) }) {
            IntParam(S(R.string.s049), S(R.string.s265), s.dripSeconds, 10, 0..3600, ::mmss) { v -> upd { it.copy(dripSeconds = v) } }
            RowDivider()
            IntParam(S(R.string.s266), S(R.string.s267), s.mix2Seconds, 10, 10..3600, ::mmss) { v -> upd { it.copy(mix2Seconds = v) } }
        }
        SectionCard(S(R.string.s271)) {
            IntParam(S(R.string.s272), S(R.string.s273), s.unscrewTurns10, 1, 3..60, { fmt1(it / 10f) }) { v -> upd { it.copy(unscrewTurns10 = v) } }
            RowDivider()
            IntParam(S(R.string.s274), "", s.unscrewSpeed, 5, 10..60, { "${it} %" }) { v -> upd { it.copy(unscrewSpeed = v) } }
            RowDivider()
            IntParam(S(R.string.s275), S(R.string.s276), s.unscrewMs, 500, 1000..10000, { fmt1(it / 1000f) + S(R.string.s270) }) { v -> upd { it.copy(unscrewMs = v) } }
            RowDivider()
            IntParam(S(R.string.s479), S(R.string.s480), s.mixerMassG, 1, 0..500, { S(R.string.s285, it) }) { v -> upd { it.copy(mixerMassG = v) } }
        }
    }
}

@Composable
fun CapsScreen(vm: AppViewModel) {
    val s by vm.settings.collectAsState()
    fun upd(f: (Settings) -> Settings) = vm.updateSettings(f)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle(S(R.string.s506), onBack = { vm.back() })
        SectionCard(S(R.string.s506), hint = S(R.string.s283)) {
            IntParam(S(R.string.s284), "", s.capA.toInt(), 50, 50..5000, { S(R.string.s285, it) }) { v -> upd { it.copy(capA = v.toFloat()) } }
            RowDivider()
            IntParam(S(R.string.s286), "", s.capB.toInt(), 50, 50..5000, { S(R.string.s285, it) }) { v -> upd { it.copy(capB = v.toFloat()) } }
            RowDivider()
            IntParam(S(R.string.s287), "", s.capC.toInt(), 50, 50..5000, { S(R.string.s285, it) }) { v -> upd { it.copy(capC = v.toFloat()) } }
            RowDivider()
            IntParam(S(R.string.s288), "", s.capBase.toInt(), 100, 100..10000, { S(R.string.s285, it) }) { v -> upd { it.copy(capBase = v.toFloat()) } }
        }
    }
}

@Composable
fun PrefsScreen(vm: AppViewModel) {
    val s by vm.settings.collectAsState()
    val demo by vm.ble.demo.collectAsState()
    var confirmReset by remember { mutableStateOf(false) }
    fun upd(f: (Settings) -> Settings) = vm.updateSettings(f)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle(S(R.string.s507), onBack = { vm.back() })
        GlassCard {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(S(R.string.s289), color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(S(R.string.s290), color = SrmColors.Muted, fontSize = 12.sp)
                }
                androidx.compose.material3.Switch(checked = s.sound, onCheckedChange = { v -> upd { it.copy(sound = v) } })
            }
        }
        GlassCard {
            Text(S(R.string.s201), color = SrmColors.Muted, fontSize = 13.sp)
            Text(
                if (demo) S(R.string.s299) else S(R.string.s300),
                color = if (demo) SrmColors.Ok else SrmColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(
                S(R.string.s301) +
                    S(R.string.s302),
                color = SrmColors.Muted, fontSize = 12.sp,
            )
            Button(
                onClick = { if (demo) vm.ble.stopDemo() else vm.ble.startDemo() },
                colors = ButtonDefaults.buttonColors(if (demo) SrmColors.Danger else SrmColors.Accent, if (demo) androidx.compose.ui.graphics.Color.White else SrmColors.Ink),
            ) { Text(if (demo) S(R.string.s303) else S(R.string.s304), fontWeight = FontWeight.Bold) }
        }
        TextButton(onClick = { confirmReset = true }, modifier = Modifier.fillMaxWidth()) { Text(S(R.string.s291), color = SrmColors.Accent) }
    }
    if (confirmReset) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text(S(R.string.s291)) },
        text = { Text(S(R.string.s512)) },
        confirmButton = { TextButton(onClick = { upd { Settings() }; confirmReset = false }) { Text(S(R.string.s291), color = SrmColors.Danger) } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(S(R.string.s148)) } },
    )
}

@Composable
fun AboutScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val up by vm.updater.state.collectAsState()
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle(S(R.string.s511), onBack = { vm.back() })
        GlassCard {
            Column(Modifier.padding(vertical = 4.dp)) {
                Text("SRM", color = SrmColors.Text, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                Text(S(R.string.s292), color = SrmColors.Muted, fontSize = 14.sp)
            }
            RowDivider()
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(S(R.string.s293), color = SrmColors.Muted, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Text(vm.updater.currentName, color = SrmColors.Text, fontSize = 16.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, letterSpacing = 1.sp)
            }
            RowDivider()
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(S(R.string.s294), color = SrmColors.Muted, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Text("Zardov A.N", color = SrmColors.Text, fontSize = 16.sp)
            }
        }

        GlassCard {
            Text(S(R.string.s295), color = SrmColors.Muted, fontSize = 13.sp)
            Text(
                when (val u = up) {
                    UpdateState.Idle -> S(R.string.s245)
                    UpdateState.Checking -> S(R.string.s246)
                    UpdateState.UpToDate -> S(R.string.s296)
                    is UpdateState.Available -> S(R.string.s297, u.info.versionName)
                    is UpdateState.Downloading -> S(R.string.s249, u.percent)
                    is UpdateState.Failed -> u.message
                    UpdateState.NeedInstallPermission -> S(R.string.s298)
                },
                color = SrmColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.checkForUpdates() }, enabled = up !is UpdateState.Checking && up !is UpdateState.Downloading) {
                    Text(S(R.string.s169), color = SrmColors.Text)
                }
                (up as? UpdateState.Available)?.let { a ->
                    Button(onClick = { vm.installUpdate(a.info) }, colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink)) {
                        Text(S(R.string.s025), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        FirmwareCard(vm)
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
        Text("${value}", color = SrmColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp))
        OutlinedButton(onClick = { onChange((value + step).coerceIn(range)) }) { Text("+", color = SrmColors.Text) }
    }
}
