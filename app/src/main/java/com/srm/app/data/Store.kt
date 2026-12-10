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
}
