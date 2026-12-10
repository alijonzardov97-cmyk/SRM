package com.srm.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Палитра из макета «SRM». */
object SrmColors {
    val Bg = Color(0xFF2B3240)
    val Card = Color(0xFF363E4F)
    val Text = Color(0xFFF2F4F8)
    val Muted = Color(0xFFA9B3C6)
    val Accent = Color(0xFF8793FF)
    val Ink = Color(0xFF0E1322)
    val Danger = Color(0xFFFF4D4D)
    val Ok = Color(0xFF7BE0B0)

    val PumpA = Color(0xFF5AA9FF)
    val PumpB = Color(0xFF9B7BFF)
    val PumpC = Color(0xFFFFA95C)
    val Auger = Color(0xFFFFE14D)
    val Lift = Color(0xFFFF9A3C)
    val Mixer = Color(0xFFFF6BD6)
    val Led = Color(0xFFFF4D4D)
    val Vibro = Color(0xFF3DDCFF)
    val Valve = Accent
}

@Composable
fun SrmTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = SrmColors.Bg,
            surface = SrmColors.Card,
            primary = SrmColors.Accent,
            onPrimary = SrmColors.Ink,
            onBackground = SrmColors.Text,
            onSurface = SrmColors.Text,
            error = SrmColors.Danger,
        ),
        content = content,
    )
}
