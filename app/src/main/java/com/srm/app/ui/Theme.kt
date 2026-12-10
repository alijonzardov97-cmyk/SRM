package com.srm.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Typography
import androidx.compose.material3.Text
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.ProvideTextStyle
import com.srm.app.R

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

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

private fun interTypography(): Typography {
    val b = Typography()
    return Typography(
        displayLarge = b.displayLarge.copy(fontFamily = Inter), displayMedium = b.displayMedium.copy(fontFamily = Inter),
        displaySmall = b.displaySmall.copy(fontFamily = Inter), headlineLarge = b.headlineLarge.copy(fontFamily = Inter),
        headlineMedium = b.headlineMedium.copy(fontFamily = Inter), headlineSmall = b.headlineSmall.copy(fontFamily = Inter),
        titleLarge = b.titleLarge.copy(fontFamily = Inter), titleMedium = b.titleMedium.copy(fontFamily = Inter),
        titleSmall = b.titleSmall.copy(fontFamily = Inter), bodyLarge = b.bodyLarge.copy(fontFamily = Inter),
        bodyMedium = b.bodyMedium.copy(fontFamily = Inter), bodySmall = b.bodySmall.copy(fontFamily = Inter),
        labelLarge = b.labelLarge.copy(fontFamily = Inter), labelMedium = b.labelMedium.copy(fontFamily = Inter),
        labelSmall = b.labelSmall.copy(fontFamily = Inter),
    )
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
        typography = interTypography(),
    ) {
        ProvideTextStyle(TextStyle(fontFamily = Inter), content)
    }
}
