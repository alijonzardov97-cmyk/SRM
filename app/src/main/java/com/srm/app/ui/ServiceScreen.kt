package com.srm.app.ui


import com.srm.app.S
import com.srm.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.ble.Node

@Composable
fun ServiceScreen(vm: AppViewModel) {
    val ui by vm.service.ui.collectAsState()
    val batch by vm.runner.ui.collectAsState()
    val busy = batch.active
    val link by vm.ble.link.collectAsState()
    val linked = link == com.srm.app.ble.LinkState.READY
    var pumps by remember { mutableStateOf(setOf(Node.PUMP_A, Node.PUMP_B, Node.PUMP_C)) }
    var reverse by remember { mutableStateOf(false) }
    var flushSec by remember { mutableStateOf(20) }
    var hopperSec by remember { mutableStateOf(30) }
    var vibro by remember { mutableStateOf(true) }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle(S(R.string.s184), S(R.string.s362))

        val dev by vm.ble.state.collectAsState()
        if (linked && dev.hxDebug) {
            GlassCard {
                Text(S(R.string.s460), color = SrmColors.Text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Text(S(R.string.s461, "${dev.hxRaw}"), color = SrmColors.Text, fontSize = 15.sp)
                Text(S(R.string.s462, String.format(java.util.Locale.US, "%.2f", dev.hxNoiseG)), color = SrmColors.Accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (ui.active) {
            GlassCard {
                Text(ui.title, color = SrmColors.Text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Text(S(R.string.s363, ui.left, ui.total), color = SrmColors.Accent, fontSize = 15.sp)
                Button(
                    onClick = { vm.service.stop() }, modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(SrmColors.Danger, Color.White),
                ) { Text(S(R.string.s109), fontWeight = FontWeight.Bold) }
            }
        } else {
            ui.message?.let { Text(it, color = if (it == S(R.string.s094)) SrmColors.Ok else SrmColors.Danger, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            if (busy) Text(S(R.string.s364), color = SrmColors.Danger, fontSize = 14.sp)
            if (link != com.srm.app.ble.LinkState.READY) Text(S(R.string.s365), color = SrmColors.Muted, fontSize = 14.sp)
        }

        GlassCard {
            Text(S(R.string.s366), color = SrmColors.Text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                S(R.string.s367),
                color = SrmColors.Muted, fontSize = 12.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Node.PUMP_A to "A", Node.PUMP_B to "B", Node.PUMP_C to "C").forEach { (n, l) ->
                    val on = n in pumps
                    Box(
                        Modifier.height(40.dp).weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (on) SrmColors.Accent else SrmColors.Text.copy(alpha = 0.09f))
                            .clickable { pumps = if (on) pumps - n else pumps + n },
                        contentAlignment = Alignment.Center,
                    ) { Text(S(R.string.s368, l), color = if (on) SrmColors.Ink else SrmColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to S(R.string.s369), true to S(R.string.s370)).forEach { (rev, l) ->
                    val on = reverse == rev
                    Box(
                        Modifier.height(40.dp).weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (on) SrmColors.Accent else SrmColors.Text.copy(alpha = 0.09f))
                            .clickable { reverse = rev },
                        contentAlignment = Alignment.Center,
                    ) { Text(l, color = if (on) SrmColors.Ink else SrmColors.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                }
            }
            Seconds(S(R.string.s371), flushSec, 5, 5..300) { flushSec = it }
            PrimaryButton(S(R.string.s372), enabled = !ui.active && !busy && linked && pumps.isNotEmpty()) {
                val dir = if (reverse) -100 else 100
                val order = listOf(Node.PUMP_A, Node.PUMP_B, Node.PUMP_C).filter { it in pumps }
                vm.service.run(
                    (if (reverse) S(R.string.s373) else S(R.string.s374)) + order.joinToString(", ") { it.name.last().toString() },
                    order.map { it to dir }, flushSec,
                )
            }
        }

        GlassCard {
            Text(S(R.string.s375), color = SrmColors.Text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                S(R.string.s376),
                color = SrmColors.Muted, fontSize = 12.sp,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(S(R.string.s079), color = SrmColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(checked = vibro, onCheckedChange = { vibro = it })
            }
            Seconds(S(R.string.s371), hopperSec, 5, 5..600) { hopperSec = it }
            PrimaryButton(S(R.string.s377), enabled = !ui.active && !busy && linked) {
                vm.service.run(
                    S(R.string.s375),
                    listOf(Node.AUGER to 100) + if (vibro) listOf(Node.VIBRO to 100) else emptyList(),
                    hopperSec,
                )
            }
        }
    }
}

@Composable
private fun Seconds(label: String, value: Int, step: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = SrmColors.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { onChange((value - step).coerceIn(range)) }) { Text("−", color = SrmColors.Text) }
        Text("${value}", color = SrmColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp))
        OutlinedButton(onClick = { onChange((value + step).coerceIn(range)) }) { Text("+", color = SrmColors.Text) }
    }
}
