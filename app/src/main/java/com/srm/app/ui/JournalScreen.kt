package com.srm.app.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.data.LogEntry
import com.srm.app.data.LogKind
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class LogFilter { ALL, ERRORS, LINK }

private fun dayKey(t: Long): Int {
    val c = Calendar.getInstance().apply { timeInMillis = t }
    return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
}

private fun dayLabel(t: Long): String {
    val now = System.currentTimeMillis()
    return when (dayKey(t)) {
        dayKey(now) -> "Сегодня"
        dayKey(now - 86_400_000L) -> "Вчера"
        else -> SimpleDateFormat("d MMMM", Locale("ru")).format(Date(t))
    }
}

/** Журнал событий: ошибки партии и платы, обрывы связи, завершённые партии. */
@Composable
fun JournalScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val items by vm.eventLog.items.collectAsState()
    var filter by remember { mutableStateOf(LogFilter.ALL) }
    var confirmClear by remember { mutableStateOf(false) }
    val shown = when (filter) {
        LogFilter.ALL -> items
        LogFilter.ERRORS -> items.filter { it.kind == LogKind.ERROR }
        LogFilter.LINK -> items.filter { it.kind == LogKind.LINK }
    }
    val errors = items.count { it.kind == LogKind.ERROR }
    val links = items.count { it.kind == LogKind.LINK }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenTitle("Журнал событий", onBack = { vm.back() }) {
            IconButton(onClick = {
                if (items.isNotEmpty()) {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Журнал событий SRM")
                        putExtra(Intent.EXTRA_TEXT, vm.eventLog.toCsv())
                    }
                    ctx.startActivity(Intent.createChooser(send, "Отправить журнал"))
                }
            }) { Icon(Icons.Filled.Share, contentDescription = "Отправить журнал", tint = SrmColors.Muted) }
            IconButton(onClick = { if (items.isNotEmpty()) confirmClear = true }) {
                Icon(Icons.Filled.Delete, contentDescription = "Очистить журнал", tint = SrmColors.Muted)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChipBox("Все ${items.size}", filter == LogFilter.ALL) { filter = LogFilter.ALL }
            FilterChipBox("Ошибки $errors", filter == LogFilter.ERRORS) { filter = LogFilter.ERRORS }
            FilterChipBox("Связь $links", filter == LogFilter.LINK) { filter = LogFilter.LINK }
        }
        if (shown.isEmpty()) {
            GlassCard {
                Text(if (items.isEmpty()) "Записей пока нет" else "В этом разделе записей нет", color = SrmColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Здесь появятся ошибки партии и платы, обрывы связи и завершённые партии.", color = SrmColors.Muted, fontSize = 13.sp)
            }
        } else {
            val groups = shown.groupBy { dayKey(it.at) }
            groups.values.forEach { day ->
                Text(dayLabel(day.first().at), color = SrmColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                GlassCard(padding = 4.dp) {
                    day.forEachIndexed { i, e ->
                        if (i > 0) RowDivider()
                        LogRow(e)
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Очистить журнал?") },
            text = { Text("Все записи будут удалены, вернуть их нельзя.") },
            confirmButton = {
                TextButton(onClick = { vm.eventLog.clear(); confirmClear = false }) { Text("Очистить", color = SrmColors.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun FilterChipBox(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(16.dp))
            .background(if (selected) SrmColors.Accent else Color.White.copy(alpha = 0.07f))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(text, color = if (selected) SrmColors.Ink else SrmColors.Muted, fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun LogRow(e: LogEntry) {
    val (icon, tint) = when (e.kind) {
        LogKind.ERROR -> Icons.Filled.Warning to SrmColors.Danger
        LogKind.LINK -> Icons.Filled.Refresh to SrmColors.PumpC
        LogKind.INFO -> Icons.Filled.CheckCircle to SrmColors.Ok
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp).padding(top = 1.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, color = SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (e.detail.isNotBlank()) Text(e.detail, color = SrmColors.Muted, fontSize = 12.sp)
        }
        Text(SimpleDateFormat("HH:mm", Locale.US).format(Date(e.at)), color = SrmColors.Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
    }
}
