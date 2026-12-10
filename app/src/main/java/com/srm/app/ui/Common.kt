package com.srm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.Screen
import java.util.Locale

private val RU = Locale.forLanguageTag("ru")

fun fmt1(v: Float): String = String.format(RU, "%.1f", v)
fun fmtG(v: Float): String = fmt1(v) + " г"

/** C8H10N4O2 → C₈H₁₀N₄O₂ */
fun chem(formula: String): String = buildString {
    val sub = "₀₁₂₃₄₅₆₇₈₉"
    formula.forEach { append(if (it in '0'..'9') sub[it - '0'] else it) }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, padding: Dp = 14.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SrmColors.Card).padding(padding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(SrmColors.Accent, SrmColors.Ink),
    ) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) }
}

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = SrmColors.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            if (subtitle != null) Text(subtitle, color = SrmColors.Muted, fontSize = 14.sp)
        }
        trailing()
    }
}

@Composable
fun Chip(text: String, ok: Boolean, modifier: Modifier = Modifier) {
    val c = if (ok) SrmColors.Ok else SrmColors.Muted
    Box(
        modifier.height(36.dp).clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = 0.12f)).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = c, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
}

private data class Tab(val screen: Screen, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab(Screen.Home, "Главная", Icons.Filled.Home),
    Tab(Screen.Recipes, "Рецепты", Icons.Filled.List),
    Tab(Screen.Batch, "Смешать", Icons.Filled.PlayArrow),
    Tab(Screen.Test, "Проверка", Icons.Filled.Build),
    Tab(Screen.Calib, "Калибровка", Icons.Filled.Settings),
)

@Composable
fun SrmBottomBar(current: Screen, batchActive: Boolean, onNav: (Screen) -> Unit) {
    Row(Modifier.fillMaxWidth().background(SrmColors.Card).padding(vertical = 6.dp)) {
        TABS.forEach { t ->
            val selected = current == t.screen || (t.screen == Screen.Batch && current == Screen.Dosing)
            val color = if (selected) SrmColors.Accent else SrmColors.Muted
            Column(
                Modifier.weight(1f).clickable {
                    onNav(if (t.screen == Screen.Batch && batchActive) Screen.Dosing else t.screen)
                }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(t.icon, contentDescription = t.label, tint = color)
                Text(t.label, color = color, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

fun colorOf(hex: Long) = Color(hex)
