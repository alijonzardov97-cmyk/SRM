package com.srm.app.ui


import com.srm.app.S
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.Loc
import com.srm.app.R
import com.srm.app.Screen
import com.srm.app.ble.LinkState
import com.srm.app.ble.Node
import com.srm.app.data.CALIBRATED_NODES

private val GREEN = Color(0xFF7BE0B0)

@Composable
fun HomeScreen(vm: AppViewModel, onConnect: () -> Unit) {
    val link by vm.ble.link.collectAsState()
    val st by vm.ble.state.collectAsState()
    val shownW by vm.shownWeight.collectAsState()
    val inv by vm.inventory.collectAsState()
    var setNode by remember { mutableStateOf<Pair<Node, String>?>(null) }
    val settings by vm.settings.collectAsState()
    val ready = link == LinkState.READY
    val demo by vm.ble.demo.collectAsState()
    val batchUi by vm.runner.ui.collectAsState()
    var showLang by remember { mutableStateOf(false) }
    if (showLang) LanguageDialog(busy = batchUi.active, onDismiss = { showLang = false })

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth().height(400.dp)) {
            Image(
                painterResource(R.drawable.hero_machine), contentDescription = S(R.string.s200),
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        // мягкая маска по краям, как в макете
                        drawRect(
                            Brush.radialGradient(
                                0.58f to Color.Black, 1f to Color.Transparent,
                                center = Offset(size.width * 0.5f, size.height * 0.46f),
                                radius = size.width * 0.78f,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
                contentScale = ContentScale.Crop,
            )
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("SRM", color = SrmColors.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
                    LanguageChip(Loc.current.short) { showLang = true }
                }
                if (ready) {
                    Row(
                        Modifier.clip(CircleShape).background(Color(0xE61F3B34)).padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(GREEN))
                        Text(if (demo) S(R.string.s201) else S(R.string.s202), color = GREEN, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    val searching = link != LinkState.IDLE
                    Box(
                        Modifier.clip(CircleShape)
                            .background(if (searching) SrmColors.Accent.copy(alpha = 0.55f) else SrmColors.Accent)
                            .clickable(onClick = onConnect).padding(horizontal = 20.dp, vertical = 11.dp),
                    ) {
                        Text(if (searching) S(R.string.s204) else S(R.string.s203), color = SrmColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassCard(Modifier.weight(1.2f), padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        VacuumRing(if (ready) st.vacuumKpa else null)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(S(R.string.s205), color = SrmColors.Muted, fontSize = 13.sp, maxLines = 1, softWrap = false)
                            Text(
                                when { !ready -> S(R.string.s206); st.vacuumKpa > -1f -> S(R.string.s207); else -> S(R.string.s208) },
                                color = if (ready && st.vacuumKpa <= -1f) GREEN else SrmColors.Muted,
                                fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                            )
                        }
                    }
                }
                GlassCard(Modifier.weight(0.8f), padding = 12.dp) {
                    Text(S(R.string.s209), color = SrmColors.Muted, fontSize = 13.sp, maxLines = 1)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(if (ready) fmt1(shownW) else "—", color = SrmColors.Text, fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
                        Text(S(R.string.s179), color = SrmColors.Muted, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 5.dp))
                    }
                }
            }
            GlassCard(padding = 12.dp) {
                Row(Modifier.fillMaxWidth()) {
                    listOf(Node.PUMP_A to S(R.string.s039), Node.PUMP_B to S(R.string.s040), Node.PUMP_C to S(R.string.s041), Node.AUGER to S(R.string.s210))
                        .forEach { (n, name) ->
                            val frac = ((inv[n] ?: 0f) / settings.capacity(n)).coerceIn(0f, 1f)
                            val cut = name.lastIndexOf(' ')
                            val comp = n != Node.AUGER && cut > 0
                            Vial(Modifier.weight(1f), if (comp) name.substring(0, cut) else name, if (comp) name.substring(cut + 1) else "",
                                levelColor(n), frac, inv[n] ?: 0f, { vm.refill(n) }) { setNode = n to name }
                        }
                }
            }
            setNode?.let { (n, name) ->
                val cap = settings.capacity(n)
                var text by remember(n) { mutableStateOf((inv[n] ?: 0f).toInt().toString()) }
                val v = text.replace(',', '.').toFloatOrNull()
                AlertDialog(
                    onDismissRequest = { setNode = null },
                    title = { Text(S(R.string.s473, name)) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(S(R.string.s474, cap.toInt()), color = SrmColors.Muted, fontSize = 13.sp)
                            OutlinedTextField(text, { text = it }, singleLine = true,
                                suffix = { Text(S(R.string.s179)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(25, 50, 75, 100).forEach { pc ->
                                    OutlinedButton({ text = (cap * pc / 100f).toInt().toString() }, Modifier.weight(1f),
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("$pc %", fontSize = 12.sp) }
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton({ v?.let { vm.setStock(n, it) }; setNode = null }, enabled = v != null) { Text(S(R.string.s475)) } },
                    dismissButton = { TextButton({ setNode = null }) { Text(S(R.string.s478)) } },
                )
            }
            PrimaryButton(S(R.string.s112)) { vm.go(Screen.Batch) }
        }
    }
}

@Composable
private fun Vial(modifier: Modifier, name: String, letter: String, color: Color, frac: Float, grams: Float, onRefill: () -> Unit, onSet: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.width(38.dp).height(60.dp).clip(RoundedCornerShape(12.dp))
                .border(1.5.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(12.dp)).padding(2.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(frac).clip(RoundedCornerShape(9.dp)).background(color))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, color = SrmColors.Muted, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1, softWrap = false,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text(letter.ifEmpty { " " }, color = color, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold)
        }
        Text("${(frac * 100).toInt()} %", color = SrmColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text("${grams.toInt()}${S(R.string.s179)}", color = SrmColors.Muted, fontSize = 11.sp)
        TextButton(onClick = onRefill, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            modifier = Modifier.height(24.dp)) { Text(S(R.string.s211), color = SrmColors.Accent, fontSize = 11.sp) }
        TextButton(onClick = onSet, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            modifier = Modifier.height(24.dp)) { Text(S(R.string.s477), color = SrmColors.Accent, fontSize = 11.sp) }
    }
}


@Composable
private fun VacuumRing(kpa: Float?) {
    val measurer = rememberTextMeasurer()
    val frac = if (kpa == null) 0f else (-kpa / 100f).coerceIn(0f, 1f)
    val label = if (kpa == null) "—" else String.format(java.util.Locale.getDefault(), "%.0f", kpa).replace("-", "−")
    Canvas(Modifier.size(46.dp)) {
        val stroke = 5.dp.toPx()
        val r = 18.dp.toPx()
        val topLeft = Offset(size.width / 2 - r, size.height / 2 - r)
        drawCircle(Color.White.copy(alpha = 0.12f), radius = r, style = Stroke(stroke))
        drawArc(GREEN, -90f, 360f * frac, false, topLeft, Size(r * 2, r * 2), style = Stroke(stroke, cap = StrokeCap.Round))
        val style = TextStyle(color = SrmColors.Text, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, fontFamily = Inter)
        val m = measurer.measure(label, style)
        drawText(m, topLeft = Offset(size.width / 2 - m.size.width / 2f, size.height / 2 - m.size.height / 2f))
    }
}

fun levelColor(n: Node) = when (n) {
    Node.PUMP_A -> SrmColors.PumpA
    Node.PUMP_B -> Color(0xFF4FD1B5)
    Node.PUMP_C -> SrmColors.PumpC
    else -> Color(0xFFE9E2D0)
}


@Composable
private fun LanguageDialog(busy: Boolean, onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(S(R.string.lang_title)) },
        text = {
            Column {
                if (busy) Text(S(R.string.lang_busy), color = SrmColors.Danger, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
                Loc.LANGS.forEach { l ->
                    val sel = l.code == Loc.code
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !busy) { onDismiss(); Loc.change(ctx, l.code) }
                            .padding(horizontal = 8.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(l.name, fontSize = 17.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                            color = if (busy) SrmColors.Muted else if (sel) SrmColors.Accent else SrmColors.Text)
                        if (sel) Text("✓", color = SrmColors.Accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(S(R.string.lang_close)) } },
    )
}
