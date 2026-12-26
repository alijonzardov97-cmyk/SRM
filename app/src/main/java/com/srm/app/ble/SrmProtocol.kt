package com.srm.app.ble

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/** Протокол описан в docs/PROTOCOL.md (версия 1). */
object SrmProtocol {
    val SERVICE: UUID = UUID.fromString("6e5a0001-5352-4d00-a000-000000000001")
    val CHAR_COMMAND: UUID = UUID.fromString("6e5a0002-5352-4d00-a000-000000000001")
    val CHAR_STATE: UUID = UUID.fromString("6e5a0003-5352-4d00-a000-000000000001")
    val CHAR_OTA_CTRL: UUID = UUID.fromString("6e5a0004-5352-4d00-a000-000000000001")
    val CHAR_OTA_DATA: UUID = UUID.fromString("6e5a0005-5352-4d00-a000-000000000001")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val CMD_SET = 0x01
    const val CMD_STOP = 0x02
    const val CMD_STOP_ALL = 0x03
    const val CMD_PING = 0x04
    const val CMD_TARE = 0x05          // обнулить весы
    const val CMD_ZERO_VACUUM = 0x06   // принять текущее давление за 0 кПа
    const val CMD_MIX_TURNS = 0x09     // node = скорость %, value = обороты ×10 по часовой (отвинчивание), считает плата по FG
    const val CMD_MIX_PARK = 0x0A      // node = скорость %: повернуть мешалку против часовой до нулевого угла
    const val CMD_MIX_ZERO = 0x0B      // принять текущий угол мешалки за ноль
    const val CMD_FG_CAL2 = 0x0D       // value = импульсов FG на оборот ×100 (точность 0,01, хранится на плате)
    const val CMD_FG_CAL = 0x0C        // value = импульсов FG на оборот выходного вала ×10 (хранится на плате)
    const val CMD_LOCK = 0x08          // value 1 = заблокировать сенсорные кнопки на приборе (держится 1,5 с, повторять), 0 = снять
    const val CMD_CAL_SCALE = 0x07     // value = масса эталона в граммах на весах

    const val STATE_SIZE = 12

    fun command(cmd: Int, node: Int = 0, value: Int = 0): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            .put(cmd.toByte()).put(node.toByte()).putShort(value.toShort()).array()

    fun parseState(data: ByteArray): DeviceState? {
        if (data.size < STATE_SIZE) return null
        val b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val version = b.get().toInt() and 0xFF
        if (version != 1) return null
        val flags = b.get().toInt() and 0xFF
        val vac = b.short.toInt()
        val weight = b.int
        val volt = b.short.toInt() and 0xFFFF
        val fw = b.short.toInt() and 0xFFFF
        val rpm = if (data.size >= 14) b.short.toInt() and 0xFFFF else 0
        val ext = data.size >= 21
        val pulses = if (ext) b.short.toInt() and 0xFFFF else 0
        val angle = if (ext) b.short.toInt() and 0xFFFF else 0
        val flags2 = if (ext) b.get().toInt() and 0xFF else 0
        val ppr = if (ext) b.short.toInt() and 0xFFFF else 0
        val dbg = data.size >= 26
        val rawHx = if (dbg) { val lo = b.get().toInt() and 0xFF; val mid = b.get().toInt() and 0xFF; val hi = b.get().toInt(); (hi shl 16) or (mid shl 8) or lo } else 0
        val p2p = if (dbg) b.short.toInt() and 0xFFFF else 0
        val i2c = data.size >= 29
        val i2cFlags = if (i2c) b.get().toInt() and 0xFF else 0
        val pcaFails = if (i2c) b.get().toInt() and 0xFF else 0
        val i2cAddr = if (i2c) b.get().toInt() and 0xFF else 0
        val ppr100 = if (data.size >= 31) b.short.toInt() and 0xFFFF else 0
        val fgRej = if (data.size >= 33) b.short.toInt() and 0xFFFF else 0
        return DeviceState(
            opt1Top = flags and 1 != 0,
            opt2Bottom = flags and 2 != 0,
            valveOpen = flags and 4 != 0,
            error = flags and 8 != 0,
            vacuumKpa = vac / 10f,
            weightG = weight / 10f,
            supplyV = volt / 100f,
            fwVersion = fw,
            mixerRpm = rpm,
            turnBusy = flags and 16 != 0,
            turnDone = flags and 32 != 0,
            mixerFault = flags and 64 != 0,
            liftFault = flags and 128 != 0,
            fgPulses = pulses,
            mixerAngleDeg = angle / 10f,
            zeroValid = flags2 and 1 != 0,
            parkBusy = flags2 and 2 != 0,
            parkDone = flags2 and 4 != 0,
            atZero = flags2 and 8 != 0,
            fgPpr = if (ppr100 > 0) ppr100 / 100f else ppr / 10f,
            fgRejected = fgRej,
            hxDebug = dbg,
            hxRaw = rawHx,
            hxNoiseG = p2p / 100f,
            i2cDiag = i2c,
            pcaOk = i2cFlags and 1 != 0,
            sdaHigh = i2cFlags and 2 != 0,
            sclHigh = i2cFlags and 4 != 0,
            pcaFails = pcaFails,
            i2cAddr = i2cAddr,
        )
    }
}

data class DeviceState(
    val opt1Top: Boolean = false,
    val opt2Bottom: Boolean = false,
    val valveOpen: Boolean = false,
    val error: Boolean = false,
    val vacuumKpa: Float = 0f,
    val weightG: Float = 0f,
    val supplyV: Float = 0f,
    val mixerRpm: Int = 0,        // обороты мешалки по FG, об/мин
    val turnBusy: Boolean = false, // идёт отвинчивание «N оборотов»
    val mixerFault: Boolean = false, // мешалка не вращается (заклинила или нет сигнала FG)
    val liftFault: Boolean = false,  // подъёмник не дошёл до концевика
    val fgPulses: Int = 0,          // счётчик импульсов FG, младшие 16 бит
    val mixerAngleDeg: Float = 0f,  // угол мешалки внутри оборота от нуля, градусы
    val zeroValid: Boolean = false, // ноль задан (кнопкой «вверх» с нижней точки)
    val parkBusy: Boolean = false,
    val parkDone: Boolean = false,
    val atZero: Boolean = false,    // мешалка в нулевом угле с допуском (fw ≥ 32)
    val fgRejected: Int = 0,        // сколько импульсов FG плата отсеяла как помехи (мод. 65536)
    val fgPpr: Float = 0f,          // импульсов FG на оборот выходного вала, из платы
    val hxDebug: Boolean = false,   // плата прислала сырое значение HX711 и шум (fw ≥ 17)
    val hxRaw: Int = 0,             // сырое значение HX711, счёты
    val hxNoiseG: Float = 0f,       // размах веса за последнюю секунду, г
    val i2cDiag: Boolean = false,   // плата прислала диагностику I2C (fw ≥ 34)
    val pcaOk: Boolean = false,     // PCA9685 отвечает
    val sdaHigh: Boolean = false,   // уровень SDA в покое
    val sclHigh: Boolean = false,
    val pcaFails: Int = 0,          // сколько раз PCA9685 пропадал с шины
    val i2cAddr: Int = 0,           // адрес, откликнувшийся на шине (0 = никто)
    val turnDone: Boolean = false, // последнее отвинчивание завершено
    val fwVersion: Int = 0,   // версия прошивки платы; 0 = старая прошивка без версии
)

/** Узлы машины, id совпадают с таблицей в протоколе. */
enum class Node(val id: Int) {
    PUMP_A(1), PUMP_B(2), PUMP_C(3), AUGER(4), LIFT(5), MIXER(6), VIBRO(7), LED(8), VALVE(9)
}
