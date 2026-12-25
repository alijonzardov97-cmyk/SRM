package com.srm.app.ui


import com.srm.app.S
import com.srm.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.MENU_SCREENS
import com.srm.app.Screen
import java.util.Locale

private val RU get() = Locale.getDefault()

fun fmt1(v: Float): String = String.format(RU, "%.1f", v)
fun fmtG(v: Float): String = fmt1(v) + S(R.string.s179)

/** C8H10N4O2 → C₈H₁₀N₄O₂ */
fun chem(formula: String): String = buildString {
    val sub = "₀₁₂₃₄₅₆₇₈₉"
    formula.forEach { append(if (it in '0'..'9') sub[it - '0'] else it) }
}

@Composable
fun GlassCard(modifier: Modifier = Modifier, padding: Dp = 14.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp)).padding(padding),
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
    ) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold) }
}

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = S(R.string.s180), tint = SrmColors.Text)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = SrmColors.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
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
    Tab(Screen.Home, S(R.string.s181), Icons.Filled.Home),
    Tab(Screen.Recipes, S(R.string.s182), Icons.Filled.List),
    Tab(Screen.Batch, S(R.string.s183), Icons.Filled.PlayArrow),
    Tab(Screen.Service, S(R.string.s184), DropIcon),
    Tab(Screen.Menu, S(R.string.s185), Icons.Filled.Menu),
)

/** Во время партии «Обслуживание» и «Меню» закрыты (партия владеет прибором), на них остаётся тусклая подпись. */
@Composable
fun SrmBottomBar(current: Screen, batchActive: Boolean, menuBadge: Boolean = false, onNav: (Screen) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF1B212C)).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
        Row(Modifier.fillMaxWidth().height(72.dp)) {
            TABS.forEach { t ->
                val selected = current == t.screen || (t.screen == Screen.Batch && current == Screen.Dosing) ||
                    (t.screen == Screen.Menu && current in MENU_SCREENS)
                val locked = batchActive && (t.screen == Screen.Service || t.screen == Screen.Menu)
                val color = when { locked -> SrmColors.Muted.copy(alpha = 0.35f); selected -> SrmColors.Accent; else -> SrmColors.Muted }
                Column(
                    Modifier.weight(if (t.screen == Screen.Service) 1.3f else 1f).fillMaxHeight().clickable(enabled = !locked) {
                        onNav(if (t.screen == Screen.Batch && batchActive) Screen.Dosing else t.screen)
                    },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.clip(RoundedCornerShape(14.dp))
                            .background(if (selected) SrmColors.Accent.copy(alpha = 0.18f) else Color.Transparent)
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Icon(t.icon, contentDescription = t.label, tint = color)
                        if (menuBadge && t.screen == Screen.Menu && !locked) {
                            Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(SrmColors.Danger))
                        }
                    }
                    Text(t.label, color = color, fontSize = 10.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1, softWrap = false, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }
}

fun colorOf(hex: Long) = Color(hex)


/** Глобус из линий: язык приложения. */
@Composable
fun GlobeIcon(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val st = Stroke(w * 0.085f)
        val r = w / 2 - w * 0.06f
        val c = Offset(w / 2, w / 2)
        drawCircle(color, r, c, style = st)
        drawLine(color, Offset(c.x - r, c.y), Offset(c.x + r, c.y), st.width)
        drawLine(color, Offset(c.x, c.y - r), Offset(c.x, c.y + r), st.width)
        drawOval(color, Offset(c.x - r * 0.46f, c.y - r), Size(r * 0.92f, r * 2), style = st)
    }
}

/** Небольшая кнопка выбора языка: глобус и код языка. */
@Composable
fun LanguageChip(code: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF363E4F))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        GlobeIcon(SrmColors.Text, 16.dp)
        Text(code, color = SrmColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}


/** Диагностика шины I2C драйвера насосов: видна, если плата с fw ≥ 34. */
@Composable
fun I2cDiagCard(dev: com.srm.app.ble.DeviceState) {
    if (!dev.i2cDiag) return
    GlassCard {
        Text(S(R.string.s482), color = SrmColors.Text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
        Text(S(if (dev.pcaOk) R.string.s483 else R.string.s484), color = if (dev.pcaOk) SrmColors.Ok else SrmColors.Danger, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(S(R.string.s485, if (dev.sdaHigh) "1" else "0", if (dev.sclHigh) "1" else "0"), color = SrmColors.Text, fontSize = 15.sp)
        Text(S(R.string.s486, if (dev.i2cAddr == 0) "—" else "0x%02X".format(dev.i2cAddr)), color = SrmColors.Text, fontSize = 15.sp)
        Text(S(R.string.s487, dev.pcaFails), color = SrmColors.Muted, fontSize = 14.sp)
    }
}
