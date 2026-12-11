package com.srm.app.update

import android.content.Context
import com.srm.app.ble.BleClient
import com.srm.app.ble.LinkState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

data class FwInfo(val version: Int, val url: String, val size: Long)

sealed class FwState {
    object Idle : FwState()
    object Checking : FwState()
    object UpToDate : FwState()
    data class Available(val info: FwInfo) : FwState()
    data class Downloading(val percent: Int) : FwState()
    data class Uploading(val percent: Int) : FwState()
    object Finishing : FwState()
    object Done : FwState()
    data class Failed(val message: String) : FwState()
}

/**
 * Обновление прошивки ESP32 по BLE. Файл firmware.bin лежит в релизе fw-<номер> на GitHub;
 * номер совпадает с версией, которую плата сообщает в состоянии. Протокол: docs/PROTOCOL.md, «Обновление прошивки».
 * Целостность: CRC32 всего файла проверяет плата перед переключением на новую прошивку.
 */
class FirmwareUpdater(private val ctx: Context, private val ble: BleClient) {
    private val _state = MutableStateFlow<FwState>(FwState.Idle)
    val state: StateFlow<FwState> = _state.asStateFlow()

    val isBusy: Boolean
        get() = _state.value.let { it is FwState.Downloading || it is FwState.Uploading || it is FwState.Finishing || it is FwState.Checking }

    suspend fun check() {
        if (isBusy) return
        _state.value = FwState.Checking
        _state.value = try {
            val info = withContext(Dispatchers.IO) { fetchLatest() }
            val installed = ble.state.value.fwVersion
            when {
                info == null -> FwState.Failed("Релизов прошивки на GitHub пока нет")
                info.version > installed -> FwState.Available(info)
                else -> FwState.UpToDate
            }
        } catch (e: Exception) {
            FwState.Failed("Нет связи с GitHub: ${e.message ?: "ошибка сети"}")
        }
    }

    private fun fetchLatest(): FwInfo? {
        val c = URL("https://api.github.com/repos/$GITHUB_REPO/releases?per_page=30").openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
            val arr = JSONArray(c.inputStream.bufferedReader().readText())
            var best: FwInfo? = null
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                val tag = r.getString("tag_name")
                if (!tag.startsWith("fw-")) continue
                val v = tag.removePrefix("fw-").toIntOrNull() ?: continue
                val assets = r.getJSONArray("assets")
                for (k in 0 until assets.length()) {
                    val a = assets.getJSONObject(k)
                    if (a.getString("name") == "firmware.bin" && (best == null || v > best.version)) {
                        best = FwInfo(v, a.getString("browser_download_url"), a.optLong("size"))
                    }
                }
            }
            return best
        } finally {
            c.disconnect()
        }
    }

    /** Скачать и залить в плату. Вызывать только когда прибор простаивает (проверяет вызывающий). */
    suspend fun install(info: FwInfo) {
        if (isBusy) return
        try {
            if (ble.link.value != LinkState.READY || !ble.otaSupported) fail("Прошивка платы не поддерживает обновление по воздуху: один раз прошейте по USB")
            val file = File(ctx.cacheDir, "firmware.bin")
            _state.value = FwState.Downloading(0)
            withContext(Dispatchers.IO) { download(info, file) }
            val data = withContext(Dispatchers.IO) { file.readBytes() }
            val crc = CRC32().also { it.update(data) }.value
            upload(data, crc)
            _state.value = FwState.Done
        } catch (e: CancellationException) {
            runCatching { ble.otaWrite(false, byteArrayOf(4)) }
            _state.value = FwState.Failed("Остановлено")
            throw e
        } catch (e: FwFail) {
            runCatching { ble.otaWrite(false, byteArrayOf(4)) }
            _state.value = FwState.Failed(e.message ?: "Ошибка обновления")
        } catch (e: Exception) {
            runCatching { ble.otaWrite(false, byteArrayOf(4)) }
            _state.value = FwState.Failed("Ошибка: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            ble.otaBusy = false
            ble.setFastLink(false)
        }
    }

    private class FwFail(msg: String) : Exception(msg)

    private fun fail(msg: String): Nothing = throw FwFail(msg)

    private fun download(info: FwInfo, out: File) {
        val c = URL(info.url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 15000
        try {
            if (c.responseCode != 200) fail("Не удалось скачать прошивку: HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: info.size
            out.outputStream().use { o ->
                c.inputStream.use { i ->
                    val buf = ByteArray(16 * 1024)
                    var got = 0L
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        got += n
                        if (total > 0) _state.value = FwState.Downloading((got * 100 / total).toInt())
                    }
                }
            }
            if (out.length() < 100_000) fail("Скачанный файл слишком мал")
        } finally {
            c.disconnect()
        }
    }

    private fun u32(b: ByteArray, off: Int): Long =
        ByteBuffer.wrap(b, off, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL

    private suspend fun upload(data: ByteArray, crc: Long) = coroutineScope {
        val size = data.size
        ble.otaBusy = true
        ble.setFastLink(true)
        delay(700)   // дать завершиться последним обычным командам

        val events = Channel<ByteArray>(Channel.UNLIMITED)
        val collector = launch { ble.otaEvents.collect { events.trySend(it) } }

        try {
            // 1. начало: размер и CRC32
            val begin = ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
                .put(1).putInt(size).putInt(crc.toInt()).array()
            if (!ble.otaWrite(false, begin)) fail("Плата не приняла команду начала")
            val beginReply = waitFor(events, 0x81, 20_000) ?: fail("Плата не ответила на начало обновления")
            when (u32(beginReply, 1).toInt()) {
                0 -> {}
                1 -> fail("Прибор занят: остановите партию и выключите узлы")
                2 -> fail("Прошивка не помещается или плата не смогла подготовить место")
                else -> fail("Плата отклонила обновление")
            }

            // 2. данные с окном: не больше WINDOW байт без подтверждения
            val payload = (ble.mtu - 3 - 4).coerceIn(16, 240)
            var offset = 0
            var acked = 0
            var stall = 0
            var lastProgress = System.currentTimeMillis()
            _state.value = FwState.Uploading(0)
            while (acked < size) {
                // разобрать пришедшие подтверждения
                while (true) {
                    val e = events.tryReceive().getOrNull() ?: break
                    when (e[0].toInt() and 0xFF) {
                        0x90 -> { val a = u32(e, 1).toInt(); if (a > acked) { acked = a; lastProgress = System.currentTimeMillis() } }
                        0x91 -> { offset = u32(e, 1).toInt(); acked = minOf(acked, offset) }   // плата потеряла пакет: перематываем
                        0x83 -> fail("Ошибка записи во флэш платы")
                    }
                }
                _state.value = FwState.Uploading((acked.toLong() * 100 / size).toInt())
                if (offset < size && offset - acked < WINDOW) {
                    val n = minOf(payload, size - offset)
                    val pkt = ByteArray(4 + n)
                    ByteBuffer.wrap(pkt).order(ByteOrder.LITTLE_ENDIAN).putInt(offset)
                    System.arraycopy(data, offset, pkt, 4, n)
                    if (!ble.otaWrite(true, pkt)) fail("Связь потеряна во время обновления")
                    offset += n
                } else {
                    delay(5)
                }
                if (System.currentTimeMillis() - lastProgress > 4000) {
                    // подтверждений нет: повторяем с последнего подтверждённого места
                    stall++
                    if (stall > 3) fail("Плата перестала отвечать")
                    offset = acked
                    lastProgress = System.currentTimeMillis()
                }
            }

            // 3. завершение: плата проверяет CRC32 и переключает слот, затем перезагружается
            _state.value = FwState.Finishing
            if (!ble.otaWrite(false, byteArrayOf(2))) fail("Плата не приняла команду завершения")
            val end = waitFor(events, 0x82, 30_000) ?: fail("Плата не подтвердила завершение")
            when (u32(end, 1).toInt()) {
                0 -> {}
                4 -> fail("Плата получила не весь файл")
                5 -> fail("Контрольная сумма не сошлась: файл повреждён при передаче")
                7 -> fail("Плата отклонила образ прошивки")
                else -> fail("Ошибка завершения обновления")
            }
        } finally {
            collector.cancel()
            events.close()
        }
    }

    private suspend fun waitFor(ch: Channel<ByteArray>, type: Int, timeoutMs: Long): ByteArray? {
        var found: ByteArray? = null
        withTimeoutOrNull(timeoutMs) {
            while (found == null) {
                val e = ch.receive()
                if ((e[0].toInt() and 0xFF) == type && e.size >= 5) found = e
            }
        }
        return found
    }

    private companion object {
        const val WINDOW = 4096
    }
}
