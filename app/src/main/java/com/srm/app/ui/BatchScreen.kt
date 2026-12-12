package com.srm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.Screen
import com.srm.app.ble.LinkState
import com.srm.app.ble.Node
import com.srm.app.data.componentName

private val ORDER = listOf(Node.AUGER, Node.PUMP_A, Node.PUMP_B, Node.PUMP_C)

@Composable
fun BatchScreen(vm: AppViewModel) {
    val recipes by vm.recipes.collectAsState()
    val selId by vm.selectedId.collectAsState()
    val calib by vm.calib.collectAsState()
    val link by vm.ble.link.collectAsState()
    val st by vm.ble.state.collectAsState()
    val inv by vm.inventory.collectAsState()
    val settings by vm.settings.collectAsState()
    val r = recipes.firstOrNull { it.id == selId } ?: recipes.first()
    val ready = link == LinkState.READY
    val rows = ORDER.filter { r.grams(it) > 0.001f }
    val busyReason by vm.busy.collectAsState()
    // проверки пересчитываются на каждое изменение состояния платы, запасов и калибровки
    val checks = buildChecks(r, ready, st, inv, calib, settings) { vm.refill(it) }
    val badCount = checks.count { it.level == CheckLevel.BAD }
    val minutes = estimateMinutes(r, calib, settings)

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Новая партия")
        Column(Modifier.fillMaxWidth().height(224.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            StaticMolecule(moleculeIndexFor(r), 172.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.name, color = SrmColors.Text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                TextButton(onClick = { vm.go(Screen.Recipes) }) { Text("Сменить", color = SrmColors.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
            if (r.formula.isNotBlank()) {
                Text(chem(r.formula), color = SrmColors.Muted, fontSize = 12.sp, letterSpacing = 0.3.sp)
            }
        }
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Выход готового продукта", color = SrmColors.Muted, fontSize = 13.sp)
                    Text("100 г", color = SrmColors.Text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                }
                Chip("фиксировано", false)
            }
        }
        GlassCard {
            rows.forEach { n ->
                val g = r.grams(n)
                Row(Modifier.height(46.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(12.dp).height(12.dp).clip(CircleShape).background(levelColor(n)))
                    Text(componentName(n), color = SrmColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 10.dp).width(124.dp))
                    Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(SrmColors.Text.copy(alpha = 0.10f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((g / 100f).coerceIn(0f, 1f)).background(levelColor(n)))
                    }
                    Text(fmtG(g), color = SrmColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(72.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text("Итого", color = SrmColors.Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(fmtG(rows.sumOf { r.grams(it).toDouble() }.toFloat()), color = SrmColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        PreflightCard(checks, minutes)
        Text("Проверьте вручную: стакан на весах, колпак надет, трубки опущены в ёмкости.", color = SrmColors.Muted, fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 2.dp))
        busyReason?.let { Text("$it: новая партия недоступна", color = SrmColors.Danger, fontSize = 13.sp) }
        if (badCount > 0 && busyReason == null) {
            Text("Исправьте красные пункты ($badCount), чтобы начать", color = SrmColors.Danger, fontSize = 13.sp)
        }
        PrimaryButton("Начать смешивание", enabled = badCount == 0 && busyReason == null) { vm.startBatch() }
    }
}
