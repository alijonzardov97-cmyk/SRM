package com.srm.app.data

import android.content.Context
import com.srm.app.ble.Node
import org.json.JSONArray
import org.json.JSONObject

/** Хранение рецептов, калибровок и остатков в SharedPreferences. */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("srm", Context.MODE_PRIVATE)

    fun loadRecipes(): List<Recipe> {
        val s = p.getString("recipes", null) ?: return Recipe.defaults()
        return runCatching {
            val arr = JSONArray(s)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                Recipe(
                    id = o.getString("id"), name = o.getString("name"), formula = o.optString("formula"),
                    colorHex = o.getLong("color"), a = o.getDouble("a").toFloat(), b = o.getDouble("b").toFloat(),
                    c = o.getDouble("c").toFloat(), favorite = o.optBoolean("fav"),
                    lastUsed = o.optLong("used"), mixSec = o.optInt("mix", 180),
                )
            }
        }.getOrElse { Recipe.defaults() }.ifEmpty { Recipe.defaults() }
    }

    fun saveRecipes(list: List<Recipe>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("formula", it.formula)
                .put("color", it.colorHex).put("a", it.a.toDouble()).put("b", it.b.toDouble())
                .put("c", it.c.toDouble()).put("fav", it.favorite).put("used", it.lastUsed).put("mix", it.mixSec))
        }
        p.edit().putString("recipes", arr.toString()).apply()
    }

    fun loadCalib(): Map<Node, CalibEntry> = CALIBRATED_NODES.mapNotNull { n ->
        val g = p.getFloat("cal_${n.id}_g", 0f)
        if (g > 0f) n to CalibEntry(g, p.getLong("cal_${n.id}_t", 0L)) else null
    }.toMap()

    fun saveCalib(node: Node, e: CalibEntry) {
        p.edit().putFloat("cal_${node.id}_g", e.gramsPerSec).putLong("cal_${node.id}_t", e.at).apply()
    }

    fun loadInventory(): Map<Node, Float> =
        CALIBRATED_NODES.associateWith { p.getFloat("inv_${it.id}", capacityOf(it)) }

    fun saveInventory(m: Map<Node, Float>) {
        val e = p.edit()
        m.forEach { (n, v) -> e.putFloat("inv_${n.id}", v) }
        e.apply()
    }

    fun loadSettings(): Settings {
        val d = Settings()
        return Settings(
            capA = p.getFloat("set_capA", d.capA), capB = p.getFloat("set_capB", d.capB),
            capC = p.getFloat("set_capC", d.capC), capBase = p.getFloat("set_capBase", d.capBase),
            mixSeconds = p.getInt("set_mixSec", d.mixSeconds),
            dripSeconds = p.getInt("set_drip", d.dripSeconds), mix2Seconds = p.getInt("set_mix2", d.mix2Seconds),
            unscrewMs = p.getInt("set_unscrewMs2", d.unscrewMs), unscrewTurns10 = p.getInt("set_unscrewTurns", d.unscrewTurns10), unscrewSpeed = p.getInt("set_unscrewSp", d.unscrewSpeed), parkSpeed = p.getInt("set_parkSp", d.parkSpeed),
            descentSpeed = p.getInt("set_descent", d.descentSpeed), startSeconds = p.getInt("set_startSec", d.startSeconds), mixSpeed = p.getInt("set_mixSpeed", d.mixSpeed),
            slowPercent = p.getInt("set_slow", d.slowPercent), stallSeconds = p.getInt("set_stall", d.stallSeconds), sound = p.getBoolean("set_sound", d.sound),
        )
    }

    fun saveSettings(s: Settings) {
        p.edit().putFloat("set_capA", s.capA).putFloat("set_capB", s.capB).putFloat("set_capC", s.capC)
            .putFloat("set_capBase", s.capBase).putInt("set_mixSec", s.mixSeconds).putInt("set_drip", s.dripSeconds).putInt("set_mix2", s.mix2Seconds)
            .putInt("set_unscrewMs2", s.unscrewMs).putInt("set_unscrewTurns", s.unscrewTurns10).putInt("set_unscrewSp", s.unscrewSpeed).putInt("set_parkSp", s.parkSpeed).putInt("set_descent", s.descentSpeed).putInt("set_startSec", s.startSeconds).putInt("set_mixSpeed", s.mixSpeed)
            .putInt("set_slow", s.slowPercent).putInt("set_stall", s.stallSeconds).putBoolean("set_sound", s.sound).apply()
    }
}
