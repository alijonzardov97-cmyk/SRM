package com.srm.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.srm.app.R
import kotlin.math.roundToInt

/** Вращающаяся 3D-молекула: спрайт-лист 6×6 кадров, проигрывается по кругу (работает с Android 8). */
@Composable
fun Molecule(@DrawableRes sheet: Int, size: Dp, modifier: Modifier = Modifier) {
    val img = ImageBitmap.imageResource(sheet)
    val t = rememberInfiniteTransition(label = "molecule")
    val f by t.animateFloat(
        initialValue = 0f, targetValue = 36f,
        animationSpec = infiniteRepeatable(tween(2520, easing = LinearEasing), RepeatMode.Restart), label = "frame",
    )
    val fw = img.width / 6
    val fh = img.height / 6
    val idx = f.toInt().coerceIn(0, 35)
    Canvas(modifier.size(size)) {
        drawImage(
            img,
            srcOffset = IntOffset((idx % 6) * fw, (idx / 6) * fh), srcSize = IntSize(fw, fh),
            dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
    }
}

data class MoleculeInfo(@DrawableRes val sheet: Int, val name: String)

fun moleculeOf(formula: String): MoleculeInfo? = when (formula) {
    "C8H10N4O2" -> MoleculeInfo(R.drawable.mol_caffeine, "кофеин")
    "C6H6" -> MoleculeInfo(R.drawable.mol_benzene, "бензол")
    "C6H5OH" -> MoleculeInfo(R.drawable.mol_phenol, "фенол")
    "C6H5NH2" -> MoleculeInfo(R.drawable.mol_aniline, "анилин")
    "C6H5CH3" -> MoleculeInfo(R.drawable.mol_toluene, "толуол")
    else -> null
}
