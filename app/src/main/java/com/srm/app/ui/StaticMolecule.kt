package com.srm.app.ui


import com.srm.app.S
import com.srm.app.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import com.srm.app.data.Recipe
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Статичная 3D-молекула (шары и палочки) в стиле CPK: чёрный углерод, белый водород, голубой азот, красный кислород.
 * Без анимации: координаты считаются один раз, рисуется обычным Canvas.
 */

private enum class El { C, H, N, O }

private class At(val x: Float, val y: Float, val z: Float, val e: El)
private class Bd(val a: Int, val b: Int, val order: Int = 1)
private class Mol(val name: String, val atoms: List<At>, val bonds: List<Bd>, val ax: Float, val ay: Float)

private fun at(x: Double, y: Double, z: Double, e: El) = At(x.toFloat(), y.toFloat(), z.toFloat(), e)

private fun dist(a: At, b: At) = Math.sqrt(
    ((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z)).toDouble(),
).toFloat()

private fun autoBonds(atoms: List<At>, th: Float, skipHH: Boolean = false): List<Bd> {
    val out = ArrayList<Bd>()
    for (i in atoms.indices) for (j in i + 1 until atoms.size) {
        if (skipHH && atoms[i].e == El.H && atoms[j].e == El.H) continue
        if (dist(atoms[i], atoms[j]) < th) out.add(Bd(i, j))
    }
    return out
}

/** Водороды на плоских кольцах: по лучу от центра, у атомов с менее чем тремя связями. */
private fun withH(core: List<At>, th: Float): List<At> {
    val cnt = IntArray(core.size)
    for (i in core.indices) for (j in i + 1 until core.size) if (dist(core[i], core[j]) < th) { cnt[i]++; cnt[j]++ }
    val out = ArrayList(core)
    core.forEachIndexed { i, a ->
        if (cnt[i] < 3) {
            val l = hypot(a.x, a.y).coerceAtLeast(0.001f)
            val f = (l + 0.85f) / l
            out.add(At(a.x * f, a.y * f, 0f, El.H))
        }
    }
    return out
}

/** Три водорода метильной группы у атома m, присоединённого к n (тетраэдр вокруг связи). */
private fun methylH(m: At, n: At): List<At> {
    val dx = m.x - n.x
    val dy = m.y - n.y
    val l = hypot(dx, dy)
    val d0 = dx / l
    val d1 = dy / l
    // перпендикуляры: ось z и вектор (d1, -d0, 0)
    return listOf(90.0, 210.0, 330.0).map { deg ->
        val t = deg * PI / 180
        val c = cos(t).toFloat()
        val s = sin(t).toFloat()
        At(
            m.x + 0.85f * (0.33f * d0 + 0.94f * s * d1),
            m.y + 0.85f * (0.33f * d1 - 0.94f * s * d0),
            m.z + 0.85f * (0.94f * c),
            El.H,
        )
    }
}

private fun caffeine(): Mol {
    val atoms = arrayListOf(
        at(0.0, 1.0, 0.0, El.C), at(-.866, .5, 0.0, El.N), at(-.866, -.5, 0.0, El.C), at(0.0, -1.0, 0.0, El.N),
        at(.866, -.5, 0.0, El.C), at(.866, .5, 0.0, El.C), at(1.817, .809, 0.0, El.N), at(2.405, 0.0, 0.0, El.C),
        at(1.817, -.809, 0.0, El.N), at(0.0, 2.0, 0.0, El.O), at(-1.732, 1.0, 0.0, El.C), at(-1.732, -1.0, 0.0, El.O),
        at(0.0, -2.0, 0.0, El.C), at(2.126, 1.76, 0.0, El.C), at(3.255, 0.0, 0.0, El.H),
    )
    val bonds = arrayListOf(
        Bd(0, 1), Bd(1, 2), Bd(2, 3), Bd(3, 4), Bd(4, 5, 2), Bd(5, 0), Bd(5, 6), Bd(6, 7), Bd(7, 8, 2), Bd(8, 4),
        Bd(0, 9, 2), Bd(2, 11, 2), Bd(1, 10), Bd(3, 12), Bd(6, 13), Bd(7, 14),
    )
    for ((m, n) in listOf(10 to 1, 12 to 3, 13 to 6)) {
        for (h in methylH(atoms[m], atoms[n])) { atoms.add(h); bonds.add(Bd(m, atoms.size - 1)) }
    }
    return Mol(S(R.string.s378), atoms, bonds, -0.3f, 0.3f)
}

private fun benzene(): Mol {
    val c = (0 until 6).map { k -> val a = k * PI / 3; at(cos(a), sin(a), 0.0, El.C) }
    val atoms = withH(c, 1.05f)
    val bonds = autoBonds(atoms, 1.05f).map { if (it.b < 6 && it.a % 2 == 0 && it.b == it.a + 1) Bd(it.a, it.b, 2) else it }
    return Mol(S(R.string.s379), atoms, bonds, -0.75f, 0.3f)
}

private fun naphthalene(): Mol {
    val s = ArrayList<At>()
    for (sx in listOf(-1, 1)) for (a in listOf(30, 90, 150, 210, 270, 330)) {
        val r = a * PI / 180
        val p = at(sx * .866 + cos(r), sin(r), 0.0, El.C)
        if (s.none { hypot(it.x - p.x, it.y - p.y) < 1e-3f }) s.add(p)
    }
    val atoms = withH(s, 1.05f)
    return Mol(S(R.string.s380), atoms, autoBonds(atoms, 1.05f), -0.8f, 0.3f)
}

private fun coronene(): Mol {
    val s = ArrayList<At>()
    val centers = arrayListOf(0.0 to 0.0)
    for (k in 0 until 6) { val a = (30 + 60 * k) * PI / 180; centers.add(Math.sqrt(3.0) * cos(a) to Math.sqrt(3.0) * sin(a)) }
    for ((cx, cy) in centers) for (j in 0 until 6) {
        val a = j * PI / 3
        val p = at(cx + cos(a), cy + sin(a), 0.0, El.C)
        if (s.none { hypot(it.x - p.x, it.y - p.y) < 1e-3f }) s.add(p)
    }
    val atoms = withH(s, 1.05f)
    return Mol(S(R.string.s381), atoms, autoBonds(atoms, 1.05f), -0.85f, 0.3f)
}

private fun cyclohexane(): Mol {
    val atoms = ArrayList<At>()
    for (k in 0 until 6) { val a = k * PI / 3; atoms.add(at(cos(a), sin(a), if (k % 2 == 1) -0.25 else 0.25, El.C)) }
    for (k in 0 until 6) {
        val c = atoms[k]
        val z = if (c.z > 0) 1f else -1f
        atoms.add(At(c.x, c.y, c.z + z * 0.85f, El.H))
        atoms.add(At(c.x * 1.75f, c.y * 1.75f, c.z + z * 0.3f, El.H))
    }
    return Mol(S(R.string.s382), atoms, autoBonds(atoms, 1.2f, skipHH = true), -0.5f, 0.4f)
}

private fun methane(): Mol {
    val s = 0.58
    val atoms = listOf(
        at(0.0, 0.0, 0.0, El.C),
        at(s, s, s, El.H), at(s, -s, -s, El.H), at(-s, s, -s, El.H), at(-s, -s, s, El.H),
    )
    return Mol(S(R.string.s383), atoms, autoBonds(atoms, 1.1f), -0.4f, 0.6f)
}

private val MOLS: List<Mol> by lazy { listOf(caffeine(), benzene(), naphthalene(), coronene(), cyclohexane(), methane()) }

val MOLECULE_COUNT = 6

fun moleculeName(index: Int): String = MOLS[Math.floorMod(index, MOLS.size)].name

/** Какая молекула у рецепта: выбранная вручную, иначе по формуле (кофеин, бензол), иначе стабильно по id. */
fun moleculeIndexFor(r: Recipe): Int {
    if (r.molecule in 0 until MOLECULE_COUNT) return r.molecule
    return when (r.formula) {
        "C8H10N4O2" -> 0
        "C6H6" -> 1
        else -> abs(r.id.hashCode()) % MOLECULE_COUNT
    }
}

private const val R_HEAVY = 0.34f
private const val R_H = 0.2f

private class Item(val z: Float, val bond: Bd?, val atom: Int)

/** Готовая раскладка: координаты на экране в долях размера (центр 0, радиус 1), порядок рисования от дальних к ближним. */
private class Layout(val x: FloatArray, val y: FloatArray, val z: FloatArray, val r: FloatArray, val mol: Mol, val items: List<Item>)

private fun layoutOf(m: Mol): Layout {
    val n = m.atoms.size
    val cx = m.atoms.sumOf { it.x.toDouble() }.toFloat() / n
    val cy = m.atoms.sumOf { it.y.toDouble() }.toFloat() / n
    val cz = m.atoms.sumOf { it.z.toDouble() }.toFloat() / n
    val sy = sin(m.ay); val cyy = cos(m.ay); val sx = sin(m.ax); val cxx = cos(m.ax)
    val px = FloatArray(n); val py = FloatArray(n); val pz = FloatArray(n); val pr = FloatArray(n)
    for (i in 0 until n) {
        val a = m.atoms[i]
        var x = a.x - cx; var y = a.y - cy; var z = a.z - cz
        val x1 = x * cyy + z * sy; val z1 = -x * sy + z * cyy
        x = x1; z = z1
        val y1 = y * cxx - z * sx; val z2 = y * sx + z * cxx
        y = y1; z = z2
        px[i] = x; py[i] = y; pz[i] = z; pr[i] = if (a.e == El.H) R_H else R_HEAVY
    }
    var maxd = 0f
    var maxz = 1e-6f
    for (i in 0 until n) { maxd = maxOf(maxd, hypot(px[i], py[i]) + pr[i]); maxz = maxOf(maxz, abs(pz[i])) }
    val nx = FloatArray(n) { px[it] / maxd }
    val ny = FloatArray(n) { -py[it] / maxd }
    val nz = FloatArray(n) { pz[it] / maxz }
    val nr = FloatArray(n) { pr[it] / maxd }
    val items = ArrayList<Item>()
    m.bonds.forEach { items.add(Item((nz[it.a] + nz[it.b]) / 2 - 0.05f, it, -1)) }
    for (i in 0 until n) items.add(Item(nz[i], null, i))
    items.sortBy { it.z }
    return Layout(nx, ny, nz, nr, m, items)
}

private val HEAVY = mapOf(
    El.C to listOf(Color(0xFF7A7A7A), Color(0xFF262626), Color(0xFF000000)),
    El.H to listOf(Color(0xFFFFFFFF), Color(0xFFF4F4F4), Color(0xFFA6A6A6)),
    El.N to listOf(Color(0xFFA6F5FF), Color(0xFF18C8E2), Color(0xFF06707F)),
    El.O to listOf(Color(0xFFFF9A9A), Color(0xFFDC1010), Color(0xFF650000)),
)

private fun DrawScope.tube(ax: Float, ay: Float, bx: Float, by: Float, w: Float) {
    drawLine(Color(0xFF7D7D7D), Offset(ax, ay), Offset(bx, by), w, StrokeCap.Round)
    val o = w * 0.12f
    drawLine(Color(0xFFECECEC), Offset(ax - o, ay - o), Offset(bx - o, by - o), w * 0.55f, StrokeCap.Round)
}

@Composable
fun StaticMolecule(index: Int, size: Dp, modifier: Modifier = Modifier) {
    val lay = remember(index) { layoutOf(MOLS[Math.floorMod(index, MOLS.size)]) }
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val c = s / 2f
        val k = s * 0.47f
        fun sx(i: Int) = c + lay.x[i] * k
        fun sy(i: Int) = c + lay.y[i] * k
        // толщина связи считается от радиуса тяжёлого атома в тех же долях
        var heavyR = 0f
        for (i in lay.r.indices) if (lay.mol.atoms[i].e != El.H) { heavyR = lay.r[i] * k; break }
        if (heavyR == 0f) heavyR = lay.r[0] * k
        for (item in lay.items) {
            val b = item.bond
            if (b != null) {
                val ax = sx(b.a); val ay = sy(b.a); val bx = sx(b.b); val by = sy(b.b)
                if (b.order == 2) {
                    val dx = bx - ax; val dy = by - ay
                    val l = hypot(dx, dy).coerceAtLeast(0.001f)
                    val ox = -dy / l * heavyR * 0.28f; val oy = dx / l * heavyR * 0.28f
                    tube(ax + ox, ay + oy, bx + ox, by + oy, heavyR * 0.3f)
                    tube(ax - ox, ay - oy, bx - ox, by - oy, heavyR * 0.3f)
                } else tube(ax, ay, bx, by, heavyR * 0.42f)
            } else {
                val i = item.atom
                val col = HEAVY.getValue(lay.mol.atoms[i].e)
                val x = sx(i); val y = sy(i); val r = lay.r[i] * k
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to col[0], 0.3f to col[1], 1f to col[2],
                        center = Offset(x - r * 0.32f, y - r * 0.44f), radius = r * 1.6f,
                    ),
                    radius = r, center = Offset(x, y),
                )
                val hx = x - r * 0.3f; val hy = y - r * 0.45f
                rotate(-28f, Offset(hx, hy)) {
                    drawOval(
                        Color.White.copy(alpha = if (lay.mol.atoms[i].e == El.C) 0.5f else 0.8f),
                        topLeft = Offset(hx - r * 0.3f, hy - r * 0.15f), size = Size(r * 0.6f, r * 0.3f),
                    )
                }
            }
        }
    }
}
