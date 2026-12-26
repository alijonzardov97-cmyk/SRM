package com.srm.app.ui

import com.srm.app.S
import com.srm.app.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.ble.LinkState

/** Проверка мешалки: 3 секунды в выбранную сторону (экран «Проверка узлов»). */
@Composable
fun MixTestCard(vm: AppViewModel) {
    val link by vm.ble.link.collectAsState()
    val demo by vm.ble.demo.collectAsState()
    val busyReason by vm.busy.collectAsState()
    val alarm by vm.alarm.collectAsState()
    val mixMsg by vm.mixTest.collectAsState()
    val mixRun by vm.mixTestRunning.collectAsState()
    val ready = link == LinkState.READY && !demo && busyReason == null && !alarm
    var mixPct by remember { mutableStateOf(20) }
    GlassCard(padding = 12.dp) {
        Text(S(R.string.s463), color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(S(R.string.s468), color = SrmColors.Muted, fontSize = 12.sp)
        Stepper(S(R.string.s470), mixPct, 5, 5..100) { v -> mixPct = v }
        if (mixMsg.isNotEmpty()) Text(mixMsg, color = SrmColors.Text, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { vm.mixTestStart(false, mixPct) }, enabled = ready && !mixRun) { Text(S(R.string.s464), color = SrmColors.Text) }
            OutlinedButton(onClick = { vm.mixTestStart(true, mixPct) }, enabled = ready && !mixRun) { Text(S(R.string.s465), color = SrmColors.Text) }
            Button(onClick = { vm.mixTestStop() }, enabled = mixRun,
                colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink)) { Text(S(R.string.s469), fontWeight = FontWeight.Bold) }
        }
    }
}
