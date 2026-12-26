package com.srm.app.data

import android.content.Context
import com.srm.app.ble.Node
import org.json.JSONArray
import org.json.JSONObject

val MARK_KEYS = listOf("tare", "scale", "vac", "fg")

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
                    lastUsed = o.optLong("used"), mixSec = o.optInt("mix", 180), molecule = o.optInt("mol", -1),
                )
            }
        }.getOrElse { Recipe.defaults() }.ifEmpty { Recipe.defaults() }
    }

    fun saveRecipes(list: List<Recipe>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("formula", it.formula)
                .put("color", it.colorHex).put("a", it.a.toDouble()).put("b", it.b.toDouble())
                .put("c", it.c.toDouble()).put("fav", it.favorite).put("used", it.lastUsed).put("mix", it.mixSec).put("mol", it.molecule))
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
            slowPercent = p.getInt("set_slow", d.slowPercent), speedA = p.getInt("set_spdA", d.speedA), speedB = p.getInt("set_spdB", d.speedB), speedC = p.getInt("set_spdC", d.speedC), retractSpeed = p.getInt("set_retSp", d.retractSpeed), stallSeconds = p.getInt("set_stall", d.stallSeconds), sound = p.getBoolean("set_sound", d.sound),
            retractA = p.getInt("set_retA", d.retractA), retractB = p.getInt("set_retB", d.retractB), retractC = p.getInt("set_retC", d.retractC), mixerMassG = p.getInt("set_mixMass", d.mixerMassG), useVacuum = p.getBoolean("set_useVac", d.useVacuum),
        )
    }

    fun saveSettings(s: Settings) {
        p.edit().putFloat("set_capA", s.capA).putFloat("set_capB", s.capB).putFloat("set_capC", s.capC)
            .putFloat("set_capBase", s.capBase).putInt("set_mixSec", s.mixSeconds).putInt("set_drip", s.dripSeconds).putInt("set_mix2", s.mix2Seconds)
            .putInt("set_unscrewMs2", s.unscrewMs).putInt("set_unscrewTurns", s.unscrewTurns10).putInt("set_unscrewSp", s.unscrewSpeed).putInt("set_parkSp", s.parkSpeed).putInt("set_descent", s.descentSpeed).putInt("set_startSec", s.startSeconds).putInt("set_mixSpeed", s.mixSpeed)
            .putInt("set_slow", s.slowPercent).putInt("set_spdA", s.speedA).putInt("set_spdB", s.speedB).putInt("set_spdC", s.speedC).putInt("set_retSp", s.retractSpeed).putInt("set_stall", s.stallSeconds).putBoolean("set_sound", s.sound)
            .putInt("set_retA", s.retractA).putInt("set_retB", s.retractB).putInt("set_retC", s.retractC).putInt("set_mixMass", s.mixerMassG).putBoolean("set_useVac", s.useVacuum).apply()
    }
    // ---- отметки «калибровка выполнена»: плата хранит значения сама, но не сообщает, задавались ли они ----
    fun loadMarks(): Map<String, Long> = MARK_KEYS.mapNotNull { k ->
        val t = p.getLong("mark_${k}", 0L)
        if (t > 0L) k to t else null
    }.toMap()

    fun saveMark(key: String, at: Long) { p.edit().putLong("mark_${key}", at).apply() }

    // ---- резервная копия: калибровки насосов, рецепты, параметры, остатки, отметки ----
    fun exportJson(): String {
        val root = JSONObject().put("app", "SRM").put("version", 1).put("at", System.currentTimeMillis())
        val cal = JSONObject()
        loadCalib().forEach { (n, e) -> cal.put(n.id.toString(), JSONObject().put("g", e.gramsPerSec.toDouble()).put("t", e.at)) }
        root.put("calib", cal)
        root.put("recipes", p.getString("recipes", null)?.let { JSONArray(it) } ?: JSONArray())
        val st = JSONArray()
        p.all.forEach { (k, v) ->
            if (!(k.startsWith("set_") || k.startsWith("inv_") || k.startsWith("mark_"))) return@forEach
            val t = when (v) { is Boolean -> "b"; is Int -> "i"; is Long -> "l"; is Float -> "f"; else -> return@forEach }
            st.put(JSONObject().put("k", k).put("t", t).put("v", v))
        }
        root.put("prefs", st)
        return root.toString(2)
    }

    /** Возвращает число восстановленных калибровок насосов или -1, если файл не наш. */
    fun importJson(text: String): Int {
        val root = try { JSONObject(text) } catch (_: Exception) { return -1 }
        if (root.optString("app") != "SRM") return -1
        val e = p.edit()
        var n = 0
        root.optJSONObject("calib")?.let { cal ->
            cal.keys().forEach { k ->
                val o = cal.optJSONObject(k) ?: return@forEach
                val g = o.optDouble("g", 0.0).toFloat()
                if (g > 0f) { e.putFloat("cal_${k}_g", g).putLong("cal_${k}_t", o.optLong("t", 0L)); n++ }
            }
        }
        root.optJSONArray("recipes")?.takeIf { it.length() > 0 }?.let { e.putString("recipes", it.toString()) }
        root.optJSONArray("prefs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val k = o.optString("k")
                if (!(k.startsWith("set_") || k.startsWith("inv_") || k.startsWith("mark_"))) continue
                when (o.optString("t")) {
                    "b" -> e.putBoolean(k, o.optBoolean("v"))
                    "i" -> e.putInt(k, o.optInt("v"))
                    "l" -> e.putLong(k, o.optLong("v"))
                    "f" -> e.putFloat(k, o.optDouble("v").toFloat())
                }
            }
        }
        e.apply()
        return n
    }
}
