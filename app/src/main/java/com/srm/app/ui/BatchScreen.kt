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
    val r = recipes.firstOrNull { it.id == selId } ?: recipes.first()
    val ready = link == LinkState.READY
    val rows = ORDER.filter { r.grams(it) > 0.001f }
    val uncal = rows.filter { calib[it] == null }
    val busyReason by vm.busy.collectAsState()
    // с компонентом C мешалку надо парковать перед подъёмом, а для этого нужен задан нулевой угол (после каждого включения питания его надо задавать заново)
    val needZero = r.grams(Node.PUMP_C) > 0.001f && ready && !st.zeroValid

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle("Новая партия")
        val mol = moleculeOf(r.formula)
        Column(Modifier.fillMaxWidth().height(200.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (mol != null) Molecule(mol.sheet, 150.dp)
            else Box(Modifier.width(126.dp).height(126.dp).clip(CircleShape).background(Color(r.colorHex)))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.name, color = SrmColors.Text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                TextButton(onClick = { vm.go(Screen.Recipes) }) { Text("Сменить", color = SrmColors.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
            if (r.formula.isNotBlank()) {
                Text(chem(r.formula) + (mol?.let { " · " + it.name } ?: ""), color = SrmColors.Muted, fontSize = 12.sp, letterSpacing = 0.3.sp)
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(if (ready) "Связь" else "Нет связи", ready, Modifier.weight(1f))
            Chip(if (ready) "Весы ${fmt1(st.weightG)} г" else "Весы —", ready, Modifier.weight(1f))
            Chip(if (ready) "${fmt1(st.vacuumKpa)} кПа" else "Вакуум —", ready, Modifier.weight(1f))
        }
        if (uncal.isNotEmpty()) {
            Text("Не откалибровано: ${uncal.joinToString { componentName(it).substringBefore(" (") }}. Дозирование пойдёт с типовой скоростью, это дольше.",
                color = SrmColors.PumpC, fontSize = 12.sp)
        }
        if (needZero) {
            Text("Нулевое положение мешалки не задано. На приборе нажмите «вниз», установите мешалку как нужно, затем «вверх». Ноль сбрасывается при каждом выключении питания.",
                color = SrmColors.Danger, fontSize = 13.sp)
        }
        busyReason?.let { Text("$it: новая партия недоступна", color = SrmColors.Danger, fontSize = 13.sp) }
        PrimaryButton("Начать смешивание", enabled = ready && !needZero && busyReason == null) { vm.startBatch() }
    }
}
