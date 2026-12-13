package com.srm.app.data


import com.srm.app.S
import com.srm.app.R
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogKind { ERROR, LINK, INFO }

data class LogEntry(val at: Long, val kind: LogKind, val title: String, val detail: String = "")

/** Журнал событий: ошибки партии и платы, обрывы связи, завершённые партии. Хранится в SharedPreferences, новые записи сверху. */
class EventLog(ctx: Context) {
    private val p = ctx.getSharedPreferences("srm_log", Context.MODE_PRIVATE)
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<LogEntry>> = _items.asStateFlow()

    private fun load(): List<LogEntry> {
        val s = p.getString("items", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(s)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                LogEntry(
                    o.getLong("t"),
                    runCatching { LogKind.valueOf(o.getString("k")) }.getOrDefault(LogKind.INFO),
                    o.getString("title"), o.optString("detail"),
                )
            }
        }.getOrElse { emptyList() }
    }

    private fun save(list: List<LogEntry>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("t", it.at).put("k", it.kind.name).put("title", it.title).put("detail", it.detail)) }
        p.edit().putString("items", arr.toString()).apply()
    }

    fun add(kind: LogKind, title: String, detail: String = "") {
        val next = (listOf(LogEntry(System.currentTimeMillis(), kind, title, detail)) + _items.value).take(MAX_ITEMS)
        _items.value = next
        save(next)
    }

    fun clear() {
        _items.value = emptyList()
        p.edit().remove("items").apply()
    }

    /** Таблица для экспорта: время;тип;событие;подробности (разделитель «;», кавычки удвоены). */
    fun toCsv(): String {
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val kinds = mapOf(LogKind.ERROR to S(R.string.s030), LogKind.LINK to S(R.string.s031), LogKind.INFO to S(R.string.s032))
        return buildString {
            append(S(R.string.s033))
            _items.value.forEach { append(f.format(Date(it.at))).append(';').append(kinds[it.kind]).append(';').append(q(it.title)).append(';').append(q(it.detail)).append('\n') }
        }
    }

    private companion object {
        const val MAX_ITEMS = 300
    }
}
