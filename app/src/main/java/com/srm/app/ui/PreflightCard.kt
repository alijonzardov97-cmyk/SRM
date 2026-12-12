package com.srm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.srm.app.ble.DeviceState
import com.srm.app.ble.Node
import com.srm.app.data.CalibEntry
import com.srm.app.data.Recipe
import com.srm.app.data.Settings
import com.srm.app.data.componentName
import com.srm.app.data.defaultRate
import kotlin.math.abs
import kotlin.math.roundToInt

enum class CheckLevel { OK, WARN, BAD }

class Check(
    val level: CheckLevel,
    val title: String,
    val detail: String,
    val actionLabel: String? = null,
    val action: (() -> Unit)? = null,
)

private val DOSE_ORDER = listOf(Node.AUGER, Node.PUMP_A, Node.PUMP_B, Node.PUMP_C)

private fun shortName(n: Node) = componentName(n).substringBefore(" (")

/** Примерное время партии, минуты: дозирование по калибровке плюс фиксированные этапы из настроек. */
fun estimateMinutes(r: Recipe, calib: Map<Node, CalibEntry>, s: Settings): Int {
    var sec = 0f
    for (n in DOSE_ORDER) {
        val g = r.grams(n)
        if (g <= 0.001f) continue
        val rate = calib[n]?.gramsPerSec ?: defaultRate(n)
        sec += g / rate * 1.15f + 1f + s.retractMs(n) / 1000f
    }
    sec += s.mixSeconds + 40f // перемешивание, спуск и подъём
    if (r.grams(Node.PUMP_C) > 0.001f) sec += s.dripSeconds + s.mix2Seconds + 30f
    sec += s.unscrewMs / 1000f + 10f // отвинчивание, клапан
    return (sec / 60f).roundToInt().coerceAtLeast(1)
}

fun buildChecks(
    r: Recipe, ready: Boolean, st: DeviceState, inv: Map<Node, Float>, calib: Map<Node, CalibEntry>,
    settings: Settings, onRefill: (Node) -> Unit,
): List<Check> {
    val out = ArrayList<Check>()
    val rows = DOSE_ORDER.filter { r.grams(it) > 0.001f }

    out.add(
        if (ready) Check(CheckLevel.OK, "Связь с прибором", "Подключено")
        else Check(CheckLevel.BAD, "Нет связи с прибором", "Подключитесь на главном экране"),
    )

    if (ready) {
        val err = when {
            st.mixerFault -> "Мешалка не вращается: заклинила или нет сигнала оборотов"
            st.liftFault -> "Подъёмник не дошёл до концевика"
            st.error -> "Плата сообщает об ошибке"
            else -> null
        }
        out.add(if (err == null) Check(CheckLevel.OK, "Ошибки платы", "Нет") else Check(CheckLevel.BAD, "Ошибка платы", err))
    }

    // остатки в ёмкостях
    val short = rows.filter { r.grams(it) > (inv[it] ?: Float.MAX_VALUE) + 0.05f }
    if (short.isEmpty()) {
        val text = rows.mapNotNull { n -> inv[n]?.let { shortName(n).replace("Компонент ", "") + " " + fmtG(it) } }.joinToString(", ")
        out.add(Check(CheckLevel.OK, "Остатков хватает", text))
    } else {
        short.forEach { n ->
            out.add(
                Check(
                    CheckLevel.BAD, "Не хватает: ${shortName(n)}",
                    "Нужно ${fmtG(r.grams(n))}, в ёмкости ${fmtG(inv[n] ?: 0f)}",
                    "Долить", { onRefill(n) },
                ),
            )
        }
    }
    val low = rows.filter { n ->
        val have = inv[n] ?: return@filter false
        have >= r.grams(n) && have - r.grams(n) < settings.capacity(n) * 0.1f
    }
    if (low.isNotEmpty()) out.add(Check(CheckLevel.WARN, "После партии останется мало", low.joinToString { shortName(it) }))

    if (r.grams(Node.PUMP_C) > 0.001f && ready) {
        out.add(
            if (st.zeroValid) Check(CheckLevel.OK, "Ноль мешалки", "Задан")
            else Check(CheckLevel.BAD, "Ноль мешалки не задан", "На приборе «вниз», затем «вверх». Сбрасывается при выключении питания"),
        )
    }

    if (ready) {
        out.add(
            if (st.opt1Top) Check(CheckLevel.OK, "Мешалка вверху", "Концевик сработал")
            else Check(CheckLevel.BAD, "Мешалка не вверху", "На приборе нажмите «вверх»"),
        )
        out.add(
            if (abs(st.vacuumKpa) <= 3f) Check(CheckLevel.OK, "Вакуум", "${fmt1(st.vacuumKpa)} кПа, атмосфера")
            else Check(CheckLevel.WARN, "Вакуум не в норме", "${fmt1(st.vacuumKpa)} кПа. Колпак под разрежением?"),
        )
        if (st.supplyV > 0f) {
            out.add(
                if (st.supplyV >= 10.5f) Check(CheckLevel.OK, "Питание", "${fmt1(st.supplyV)} В")
                else Check(CheckLevel.WARN, "Питание низкое", "${fmt1(st.supplyV)} В"),
            )
        }
    }

    val uncal = rows.filter { calib[it] == null }
    out.add(
        if (uncal.isEmpty()) Check(CheckLevel.OK, "Подача откалибрована", rows.joinToString { shortName(it).replace("Компонент ", "") })
        else Check(CheckLevel.WARN, "Не откалибровано: ${uncal.joinToString { shortName(it) }}", "Типовая скорость: дольше и менее точно"),
    )
    return out
}

@Composable
private fun StatusIcon(level: CheckLevel) {
    when (level) {
        CheckLevel.OK -> Icon(Icons.Filled.CheckCircle, null, tint = SrmColors.Ok, modifier = Modifier.size(22.dp))
        CheckLevel.WARN -> Icon(Icons.Filled.Warning, null, tint = SrmColors.PumpC, modifier = Modifier.size(22.dp))
        CheckLevel.BAD -> Box(Modifier.size(22.dp).clip(CircleShape).background(SrmColors.Danger), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Close, null, tint = Color.White, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun CheckRow(c: Check) {
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusIcon(c.level)
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 6.dp)) {
            Text(c.title, color = if (c.level == CheckLevel.BAD) SrmColors.Danger else SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (c.detail.isNotBlank()) Text(c.detail, color = SrmColors.Muted, fontSize = 12.sp)
        }
        if (c.action != null && c.actionLabel != null) {
            OutlinedButton(onClick = c.action) { Text(c.actionLabel, color = SrmColors.Text, fontSize = 13.sp) }
        }
    }
}

/** Свёрнутый блок проверки: пока всё хорошо, одна строка; при проблемах видны только красные и жёлтые пункты. */
@Composable
fun PreflightCard(checks: List<Check>, minutes: Int) {
    var open by remember { mutableStateOf(false) }
    val problems = checks.filter { it.level != CheckLevel.OK }.sortedBy { if (it.level == CheckLevel.BAD) 0 else 1 }
    val oks = checks.filter { it.level == CheckLevel.OK }
    GlassCard(padding = 10.dp) {
        problems.forEachIndexed { i, c ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.07f)))
            CheckRow(c)
        }
        if (oks.isNotEmpty()) {
            val head = if (problems.isEmpty()) "Готово к запуску" else "Остальное в порядке (${oks.size})"
            val sub = if (problems.isEmpty()) "Проверок: ${oks.size} из ${checks.size} · около $minutes мин" else ""
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { open = !open },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusIcon(CheckLevel.OK)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(head, color = if (problems.isEmpty()) SrmColors.Text else SrmColors.Muted, fontSize = 14.sp,
                        fontWeight = if (problems.isEmpty()) FontWeight.SemiBold else FontWeight.Normal)
                    if (sub.isNotEmpty()) Text(sub, color = SrmColors.Muted, fontSize = 12.sp)
                }
                Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = SrmColors.Muted)
            }
            if (open) {
                oks.forEach { CheckRow(it) }
                Text("Время партии: около $minutes мин", color = SrmColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 32.dp, bottom = 4.dp))
            }
        }
    }
}
