package com.srm.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Контурная капля для вкладки «Обслуживание» (в стандартном наборе иконок Compose её нет). */
val DropIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Drop", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).path(
        fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ) {
        moveTo(12f, 2f)
        curveToRelative(-5.33f, 4.55f, -8f, 8.48f, -8f, 11.8f)
        curveToRelative(0f, 4.98f, 3.8f, 8.2f, 8f, 8.2f)
        reflectiveCurveToRelative(8f, -3.22f, 8f, -8.2f)
        curveToRelative(0f, -3.32f, -2.67f, -7.25f, -8f, -11.8f)
        close()
    }.build()
}
