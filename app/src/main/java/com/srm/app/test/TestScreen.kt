package com.srm.app.test


import com.srm.app.S
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.srm.app.AppViewModel
import com.srm.app.R
import com.srm.app.ble.Node
import com.srm.app.machine.TR as Res
import com.srm.app.machine.T
import com.srm.app.ui.IntParam
import com.srm.app.ui.ScreenTitle
import com.srm.app.ui.SrmColors

private val OK = Color(0xFF7BE0B0)

/** Подпись узла в столбце слева: рамка и текст цвета узла, при работе заливается. */
private data class Lab(val text: String, val color: Color, val target: T)

private val LABELS = listOf(
    Lab("N1 · A", Color(0xFF5AA9FF), T.PA), Lab("N2 · B", Color(0xFF9B7BFF), T.PB),
    Lab("N3 · C", Color(0xFFFFA95C), T.PC), Lab(S(R.string.s096), Color(0xFFFFE14D), T.AUGER),
    Lab(S(R.string.s097), Color(0xFFFF9A3C), T.LIFT), Lab(S(R.string.s098), Color(0xFFFF9A3C), T.LIFT),
    Lab("JGB37", Color(0xFFFF6BD6), T.MIX), Lab(S(R.string.s099), Color(0xFFF2F4F8), T.SCALE),
    Lab(S(R.string.s100), Color(0xFFFF4D4D), T.LED), Lab(S(R.string.s101), Color(0xFF3DDCFF), T.VIB),
    Lab(S(R.string.s102), Color(0xFF8793FF), T.VALVE), Lab(S(R.string.s103), Color(0xFF8793FF), T.VAC),
)

private fun skeletonOf(sel: T?): Int = when (sel) {
    T.PA -> R.drawable.sk_pa
    T.PB -> R.drawable.sk_pb
    T.PC -> R.drawable.sk_pc
    T.AUGER -> R.drawable.sk_auger
    T.LIFT, T.MIX -> R.drawable.sk_mix
    T.SCALE -> R.drawable.sk_scale
    T.LED -> R.drawable.sk_led
    T.VIB -> R.drawable.sk_vib
    else -> R.drawable.sk_full
}

@Composable
fun TestScreen(vm: AppViewModel) {
    val tester = vm.tester
    val results by tester.results.collectAsState()
    val msg by tester.msg.collectAsState()
    val current by tester.current.collectAsState()
    val spin by tester.spin.collectAsState()
    val st by vm.ble.state.collectAsState()
    val active by vm.machine.active.collectAsState()
    val done = results.values.count { it == Res.OK }
    val busyReason by vm.busy.collectAsState()
    val mixRun by vm.mixTestRunning.collectAsState()
    val fgStage by vm.fgCalStage.collectAsState()
    val locked = busyReason != null || mixRun || fgStage == 1 || fgStage == 3
    val pumpSpeed by tester.pumpSpeed.collectAsState()

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenTitle(S(R.string.s104), onBack = { vm.back() }) {
            Text(S(R.string.s105, done, T.entries.size), color = OK, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp))
        }

        com.srm.app.ui.I2cDiagCard(st)

        // положение мешалки: куда едет по команде подъёма, иначе по последнему концевику
        var lastPos by remember { mutableStateOf(true) } // true = верх
        val lift = active[Node.LIFT]
        if (st.opt1Top) lastPos = true else if (st.opt2Bottom) lastPos = false
        val up = when { lift == null -> lastPos; lift > 0 -> true; else -> false }

        if (busyReason != null) Text(S(R.string.s106, busyReason ?: ""), color = SrmColors.Danger, fontSize = 13.sp)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Skeleton(
                sel = current, mixerUp = up, spin = spin,
                opt1 = st.opt1Top, opt2 = st.opt2Bottom, results = results,
                onTap = { if (!locked) tester.test(it) },
            )
        }

        Box(
            Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.07f)),
            contentAlignment = Alignment.Center,
        ) { Text("> ${msg}", color = SrmColors.Muted, fontSize = 13.sp) }

        // сетка результатов 4 в ряд
        T.entries.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { t ->
                    val r = results[t]
                    Column(
                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(6.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
                            .clickable(enabled = !locked) { tester.test(t) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text(t.short, color = SrmColors.Text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace, letterSpacing = 0.3.sp)
                        Text(
                            when (r) { Res.OK -> S(R.string.s107); Res.RUN -> "…"; Res.FAIL -> S(R.string.s108); null -> "—" },
                            color = when (r) { Res.OK -> OK; Res.RUN -> SrmColors.Accent; Res.FAIL -> SrmColors.Danger; null -> Color(0xFF7E889B) },
                            fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                        )
                    }
                }
                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
            }
        }

        IntParam(S(R.string.s502), "", pumpSpeed, 5, 20..100, { "${it} %" }) { tester.setPumpSpeed(it) }

        Button(
            onClick = { if (tester.busy) vm.emergencyStop() else if (!locked) tester.testAll() },
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                if (tester.busy) SrmColors.Danger else SrmColors.Accent, if (tester.busy) Color.White else SrmColors.Ink),
        ) { Text(if (tester.busy) S(R.string.s109) else S(R.string.s110), fontSize = 17.sp, fontWeight = FontWeight.Bold) }

        com.srm.app.ui.MixTestCard(vm)
    }
}

@Composable
private fun Skeleton(
    sel: T?, mixerUp: Boolean, spin: Boolean, opt1: Boolean, opt2: Boolean,
    results: Map<T, Res>, onTap: (T) -> Unit,
) {
    Box(
        Modifier.width(358.dp).height(340.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.04f)),
    ) {
        SkeletonLayers(skeletonOf(sel))

        // мешалка отдельным слоем: едет между OPT2 (низ) и OPT1 (верх)
        val showMixer = sel == T.LIFT || sel == T.MIX
        val mixAlpha by animateFloatAsState(if (showMixer) 1f else 0f, tween(400), label = "mixAlpha")
        val shift by animateDpAsState(if (mixerUp) (-88).dp else 0.dp, tween(1500, easing = LinearEasing), label = "mixShift")
        val wob by rememberInfiniteTransition(label = "wob").animateFloat(
            -1f, 1f, infiniteRepeatable(tween(125, easing = LinearEasing), RepeatMode.Reverse), label = "wobv",
        )
        Image(
            painterResource(R.drawable.sk_mixer), contentDescription = S(R.string.s071),
            modifier = Modifier.offset(232.dp + (if (spin) wob.dp else 0.dp), 133.dp + shift).size(66.dp, 148.dp).alpha(mixAlpha),
            contentScale = ContentScale.FillBounds,
        )

        // столбец подписей слева
        LABELS.forEachIndexed { i, l ->
            val isOpt1 = l.text.startsWith("OPT1")
            val isOpt2 = l.text.startsWith("OPT2")
            val filled = when {
                isOpt1 -> opt1 && (sel == T.LIFT || sel == T.MIX)
                isOpt2 -> opt2 && (sel == T.LIFT || sel == T.MIX)
                else -> sel == l.target
            }
            Text(
                l.text,
                color = if (filled) Color(0xFF0E1322) else l.color,
                fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.offset(6.dp, (4 + i * 28).dp).clip(RoundedCornerShape(3.dp))
                    .background(if (filled) l.color else Color(0xB30E1322))
                    .border(1.5.dp, l.color, RoundedCornerShape(3.dp))
                    .clickable { onTap(l.target) }
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
    }
}

/** Новая картинка проявляется поверх старой, старая остаётся непрозрачной: скелет не мигает при смене узла. */
@Composable
private fun SkeletonLayers(target: Int) {
    var bottom by remember { mutableStateOf(target) }
    var top by remember { mutableStateOf(target) }
    val a = remember { Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(target) {
        if (target != top) {
            bottom = top
            top = target
            a.snapTo(0f)
            a.animateTo(1f, tween(300))
            bottom = top
        }
    }
    val m = Modifier.offset(112.dp, 0.dp).size(236.dp, 340.dp)
    Image(painterResource(bottom), contentDescription = S(R.string.s111), modifier = m, contentScale = ContentScale.FillBounds)
    Image(painterResource(top), contentDescription = null, modifier = m.alpha(a.value), contentScale = ContentScale.FillBounds)
}
