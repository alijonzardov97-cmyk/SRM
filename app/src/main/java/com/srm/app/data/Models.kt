package com.srm.app.data


import com.srm.app.S
import com.srm.app.R
import com.srm.app.ble.Node

/** Готовый продукт всегда ровно 100 г: основа = 100 − A − B − C. */
data class Recipe(
    val id: String,
    val name: String,
    val formula: String,
    val colorHex: Long,
    val a: Float,
    val b: Float,
    val c: Float,
    val favorite: Boolean = false,
    val lastUsed: Long = 0L,
    val mixSec: Int = 180,
    val molecule: Int = -1,   // номер картинки молекулы; -1 = подбирается сама
) {
    val base: Float get() = 100f - a - b - c
    val componentCount: Int get() = listOf(a, b, c, base).count { it > 0.001f }

    fun grams(node: Node): Float = when (node) {
        Node.PUMP_A -> a
        Node.PUMP_B -> b
        Node.PUMP_C -> c
        Node.AUGER -> base
        else -> 0f
    }

    companion object {
        fun defaults() = listOf(
            Recipe("v1", S(R.string.s034), "C8H10N4O2", 0xFFC1633F, 4f, 18f, 28f),
            Recipe("v2", S(R.string.s035), "C6H6", 0xFF2E7F9C, 30f, 6f, 2f),
            Recipe("v3", S(R.string.s036), "C6H5OH", 0xFF9CAF88, 8f, 3f, 12f),
            Recipe("v4", S(R.string.s037), "C6H5NH2", 0xFFA794C9, 8f, 14f, 0f),
            Recipe("v5", S(R.string.s038), "C6H5CH3", 0xFFD9A441, 0f, 6f, 36f),
        )
    }
}

data class CalibEntry(val gramsPerSec: Float, val at: Long)

/** Узлы, которым нужна калибровка подачи (г/с при 100 %). */
val CALIBRATED_NODES = listOf(Node.PUMP_A, Node.PUMP_B, Node.PUMP_C, Node.AUGER)

/** Ёмкость ёмкостей в граммах: уровня в железе нет, остаток считает приложение. Значения по умолчанию, поменять под свои баки. */
fun capacityOf(node: Node): Float = if (node == Node.AUGER) 1500f else 500f

fun defaultRate(node: Node): Float = if (node == Node.AUGER) 2.0f else 0.8f

fun componentName(node: Node): String = when (node) {
    Node.PUMP_A -> S(R.string.s039)
    Node.PUMP_B -> S(R.string.s040)
    Node.PUMP_C -> S(R.string.s041)
    Node.AUGER -> S(R.string.s042)
    else -> node.name
}

/** Настройки машины, меняются в окне «Разработчик». */
data class Settings(
    val capA: Float = 500f,
    val capB: Float = 500f,
    val capC: Float = 500f,
    val capBase: Float = 1500f,
    val mixSeconds: Int = 300,          // первое перемешивание
    val dripSeconds: Int = 300,         // мешалка наверху, остатки стекают в стакан
    val mix2Seconds: Int = 120,         // второе перемешивание после компонента C
    val unscrewTurns10: Int = 15,       // отвинчивание: обороты ×10 (15 = 1,5 оборота), считает плата по FG
    val unscrewMs: Int = 6000,          // лимит времени на отвинчивание, если FG молчит
    val unscrewSpeed: Int = 30,
    val parkSpeed: Int = 15,            // скорость доворота мешалки в нулевой угол перед подъёмом
    val descentSpeed: Int = 25,         // обороты мешалки в начале перемешивания (внизу), %
    val startSeconds: Int = 5,          // сколько секунд внизу мешалка вращается на малых оборотах, потом рабочие
    val mixSpeed: Int = 80,
    val slowPercent: Int = 35,
    val speedA: Int = 100,              // максимальная скорость насоса A при дозировке, %
    val speedB: Int = 100,
    val speedC: Int = 100,
    val retractSpeed: Int = 100,        // скорость обратного хода насосов после дозировки, %
    val stallSeconds: Int = 6,
    val sound: Boolean = true,
    val retractA: Int = 20,             // откачка остатка из трубки после дозировки, десятые доли секунды (20 = 2,0 с); 0 = выключена
    val retractB: Int = 20,
    val retractC: Int = 20,
    val useVacuum: Boolean = true,      // замешивание под вакуумом: проверка вакуума и сброс по датчику
    val mixerMassG: Int = 0,            // масса мешалки, остающейся в стакане, г (вычитается из показываемого веса после партии)
) {
    /** Время обратного хода насоса после дозировки, мс. */
    fun retractMs(node: Node): Long = when (node) {
        Node.PUMP_A -> retractA
        Node.PUMP_B -> retractB
        Node.PUMP_C -> retractC
        else -> 0
    } * 100L

    /** Максимальная скорость при дозировке, %: у насосов настраивается, у шнека всегда 100. */
    fun doseSpeed(node: Node): Int = when (node) {
        Node.PUMP_A -> speedA
        Node.PUMP_B -> speedB
        Node.PUMP_C -> speedC
        else -> 100
    }

    fun capacity(node: Node): Float = when (node) {
        Node.PUMP_A -> capA
        Node.PUMP_B -> capB
        Node.PUMP_C -> capC
        else -> capBase
    }
}
