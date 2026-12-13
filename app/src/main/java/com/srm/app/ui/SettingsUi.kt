package com.srm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Карточка-группа настроек: заголовок капсом, необязательная метка справа и подсказка под заголовком. */
@Composable
fun SectionCard(title: String, hint: String? = null, chip: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    GlassCard(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title.uppercase(), color = SrmColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp, modifier = Modifier.weight(1f))
            chip?.invoke()
        }
        if (hint != null) Text(hint, color = SrmColors.Muted, fontSize = 12.sp)
        content()
    }
}

@Composable
fun RowDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.07f)))
}

/** Метка статуса: зелёная «готово» или оранжевая «не сделано». */
@Composable
fun StatusChip(text: String, ok: Boolean) {
    val c = if (ok) SrmColors.Ok else SrmColors.PumpC
    Box(Modifier.clip(RoundedCornerShape(10.dp)).background(c.copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 3.dp)) {
        Text(text, color = c, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun RoundButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).border(1.dp, SrmColors.Muted, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = SrmColors.Text, fontSize = 18.sp) }
}

/** Строка параметра: название и пояснение слева, справа «−», значение, «+». */
@Composable
fun ParamRow(title: String, sub: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 6.dp)) {
            Text(title, color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (sub.isNotBlank()) Text(sub, color = SrmColors.Muted, fontSize = 12.sp)
        }
        RoundButton("−", onMinus)
        Text(value, color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, modifier = Modifier.width(60.dp))
        RoundButton("+", onPlus)
    }
}

@Composable
fun IntParam(title: String, sub: String, value: Int, step: Int, range: IntRange, fmt: (Int) -> String = { "${it}" }, onChange: (Int) -> Unit) {
    ParamRow(title, sub, fmt(value), { onChange((value - step).coerceIn(range)) }, { onChange((value + step).coerceIn(range)) })
}

fun mmss(sec: Int): String = "${sec / 60}:${"%02d".format(sec % 60)}"
