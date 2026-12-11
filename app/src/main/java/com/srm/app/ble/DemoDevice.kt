package com.srm.app.ble

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Виртуальная плата для проверки приложения без прибора. Понимает те же команды, что и настоящая,
 * включая сторожевой таймер 1500 мс. Модель грубая: насосы 0,8 г/с, шнек 2 г/с, подъём мешалки 3 с, вакуум −82 кПа.
 */
class DemoDevice(private val onState: (DeviceState) -> Unit) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val out = ConcurrentHashMap<Int, Int>()

    @Volatile private var raw = 0f
    @Volatile private var tare = 0f
    @Volatile private var pos = 1f          // 1 = верх (OPT1), 0 = низ (OPT2)
    @Volatile private var valve = false
    @Volatile private var vac = -82f
    @Volatile private var turnBusy = false
    @Volatile private var turnDone = false
    @Volatile private var parkDone = false
    @Volatile private var lastCmd = System.currentTimeMillis()

    fun start() {
        scope.launch {
            var tick = 0
            while (isActive) {
                delay(100)
                val dt = 0.1f
                if (System.currentTimeMillis() - lastCmd > 1500) out.clear() // сторожевой таймер
                for ((id, v) in out) when (id) {
                    1, 2, 3 -> if (v > 0) raw += v / 100f * 0.8f * dt
                    4 -> if (v > 0) raw += v / 100f * 2.0f * dt
                    5 -> {
                        pos = (pos + v / 100f * dt / 3f).coerceIn(0f, 1f)
                        if ((v < 0 && pos <= 0f) || (v > 0 && pos >= 1f)) out.remove(5) // концевик
                    }
                    9 -> valve = v != 0
                }
                if (!out.containsKey(9)) valve = false
                val target = if (valve) 0f else -82f
                vac += (target - vac) * (dt * 1.5f).coerceAtMost(1f) + Random.nextFloat() * 0.1f - 0.05f
                if (++tick % 2 == 0) onState(snapshot())
            }
        }
    }

    fun stop() = scope.cancel()

    private fun snapshot() = DeviceState(
        opt1Top = pos >= 0.999f, opt2Bottom = pos <= 0.001f, valveOpen = valve, error = false,
        mixerRpm = Math.abs(out[6] ?: 0) * 6, turnBusy = turnBusy, turnDone = turnDone,
        zeroValid = true, parkDone = parkDone, fgPpr = 60f,
        vacuumKpa = vac, weightG = raw - tare + (Random.nextFloat() - 0.5f) * 0.06f, supplyV = 12.0f,
    )

    fun handle(bytes: ByteArray) {
        if (bytes.size < 4) return
        lastCmd = System.currentTimeMillis()
        val cmd = bytes[0].toInt() and 0xFF
        val node = bytes[1].toInt() and 0xFF
        val value = ByteBuffer.wrap(bytes, 2, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()
        when (cmd) {
            SrmProtocol.CMD_SET -> out[node] = value
            SrmProtocol.CMD_STOP -> out.remove(node)
            SrmProtocol.CMD_STOP_ALL -> out.clear()
            SrmProtocol.CMD_TARE -> tare = raw
            SrmProtocol.CMD_MIX_PARK -> scope.launch {
                parkDone = false
                delay(1500)
                parkDone = true
            }
            SrmProtocol.CMD_MIX_TURNS -> scope.launch {
                turnDone = false; turnBusy = true
                delay(value * 40L)   // условно: 10 = 1 оборот ≈ 0,4 с
                turnBusy = false; turnDone = true
            }
        }
    }
}
