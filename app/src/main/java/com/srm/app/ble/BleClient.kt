package com.srm.app.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class LinkState { IDLE, SCANNING, CONNECTING, READY }

/** Тонкий клиент BLE: поиск SRM-платы, подключение, запись команд, приём состояния. */
@SuppressLint("MissingPermission") // разрешения запрашиваются в MainActivity до вызова
class BleClient(private val context: Context) {

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private val _link = MutableStateFlow(LinkState.IDLE)
    val link: StateFlow<LinkState> = _link.asStateFlow()

    /** Связь оборвалась сама (не по кнопке «отключиться»). */
    private val _linkLost = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val linkLost: SharedFlow<Unit> = _linkLost.asSharedFlow()

    private val _state = MutableStateFlow(DeviceState())
    val state: StateFlow<DeviceState> = _state.asStateFlow()

    private val _deviceName = MutableStateFlow<String?>(null)
    val deviceName: StateFlow<String?> = _deviceName.asStateFlow()

    private val _demo = MutableStateFlow(false)
    val demo: StateFlow<Boolean> = _demo.asStateFlow()
    private var demoDevice: DemoDevice? = null

    @Volatile private var gatt: BluetoothGatt? = null
    @Volatile private var cmdChar: BluetoothGattCharacteristic? = null
    private var otaCtrl: BluetoothGattCharacteristic? = null
    private var otaData: BluetoothGattCharacteristic? = null
    private var stateChar: BluetoothGattCharacteristic? = null

    /** Согласованный MTU; по нему приложение выбирает размер пакета при обновлении прошивки. */
    @Volatile var mtu: Int = 23
        private set

    /** Прошивка платы умеет обновляться по воздуху (есть характеристики OTA). */
    val otaSupported: Boolean get() = otaCtrl != null && otaData != null && !_demo.value

    /** Уведомления OTA от платы: [тип, значение u32 LE]. */
    private val _otaEvents = MutableSharedFlow<ByteArray>(extraBufferCapacity = 128)
    val otaEvents: SharedFlow<ByteArray> = _otaEvents.asSharedFlow()

    /** На время обновления обычные команды (PING и др.) не отправляются, чтобы не мешать записи данных. */
    @Volatile var otaBusy: Boolean = false

    private val writeLock = Mutex()
    @Volatile private var pendingWrite: CompletableDeferred<Int>? = null

    // Очередь команд: Android не принимает новую запись, пока не завершилась предыдущая,
    // поэтому команды пишутся строго по одной и не теряются.
    private val queue = ArrayDeque<ByteArray>()
    private val queueSignal = Channel<Unit>(Channel.CONFLATED)
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        writer.launch {
            for (u in queueSignal) {
                while (true) {
                    val next = synchronized(queue) { queue.removeFirstOrNull() } ?: break
                    writeCommand(next)
                }
            }
        }
    }

    val bluetoothOn: Boolean get() = adapter?.isEnabled == true

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            stopScan()
            connect(result.device)
        }

        override fun onScanFailed(errorCode: Int) {
            _link.value = LinkState.IDLE
        }
    }

    fun startDemo() {
        if (_demo.value) return
        disconnect()
        demoDevice = DemoDevice { _state.value = it }.also { it.start() }
        _deviceName.value = "SRM-DEMO"
        _demo.value = true
        _link.value = LinkState.READY
    }

    fun stopDemo() {
        demoDevice?.stop()
        demoDevice = null
        _demo.value = false
        _state.value = DeviceState()
        _deviceName.value = null
        _link.value = LinkState.IDLE
    }

    fun connectToFirst() {
        if (_demo.value) return
        val scanner = adapter?.bluetoothLeScanner ?: return
        if (_link.value != LinkState.IDLE) return
        _link.value = LinkState.SCANNING
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SrmProtocol.SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(listOf(filter), settings, scanCallback)
    }

    private fun stopScan() {
        adapter?.bluetoothLeScanner?.stopScan(scanCallback)
    }

    private fun connect(device: BluetoothDevice) {
        _link.value = LinkState.CONNECTING
        _deviceName.value = device.name
        gatt = if (Build.VERSION.SDK_INT >= 23)
            device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        else device.connectGatt(context, false, gattCallback)
    }

    fun disconnect() {
        if (_demo.value) { stopDemo(); return }
        stopScan()
        synchronized(queue) { queue.clear() }
        runCatching { writeNow(SrmProtocol.command(SrmProtocol.CMD_STOP_ALL)) }   // напрямую: соединение сейчас закроется
        gatt?.close()
        gatt = null
        cmdChar = null
        otaCtrl = null
        otaData = null
        otaBusy = false
        _link.value = LinkState.IDLE
    }

    /** Ставит команду в очередь записи. false, если соединения нет. */
    fun send(bytes: ByteArray): Boolean {
        demoDevice?.let { it.handle(bytes); return true }
        if (otaBusy) return true
        if (gatt == null || cmdChar == null || _link.value != LinkState.READY) return false
        synchronized(queue) { enqueue(bytes) }
        queueSignal.trySend(Unit)
        return true
    }

    private fun enqueue(bytes: ByteArray) {
        val cmd = bytes[0].toInt()
        val node = bytes[1]
        when (cmd) {
            SrmProtocol.CMD_STOP_ALL -> {
                // всё, что ещё не отправлено и включает что-то, отменяется; стоп идёт первым
                queue.removeAll {
                    val c = it[0].toInt()
                    c == SrmProtocol.CMD_SET || c == SrmProtocol.CMD_STOP || c == SrmProtocol.CMD_PING ||
                        c == SrmProtocol.CMD_STOP_ALL || c == SrmProtocol.CMD_MIX_PARK || c == SrmProtocol.CMD_MIX_TURNS
                }
                queue.addFirst(bytes)
                return
            }
            SrmProtocol.CMD_STOP -> queue.removeAll { it[0].toInt() == SrmProtocol.CMD_SET && it[1] == node }
            SrmProtocol.CMD_PING -> if (queue.isNotEmpty()) return
            // повтор той же команды заменяет ещё не отправленную, чтобы очередь не росла
            SrmProtocol.CMD_SET, SrmProtocol.CMD_LOCK -> {
                val i = queue.indexOfFirst { it[0].toInt() == cmd && it[1] == node }
                if (i >= 0) { queue[i] = bytes; return }
            }
        }
        queue.addLast(bytes)
    }

    private suspend fun writeCommand(bytes: ByteArray): Unit = writeLock.withLock {
        var tries = 0
        while (tries < 100 && !otaBusy) {
            tries++
            val done = CompletableDeferred<Int>()
            pendingWrite = done
            if (writeNow(bytes)) {
                withTimeoutOrNull(1000) { done.await() }
                pendingWrite = null
                break
            }
            pendingWrite = null
            if (gatt == null) break
            delay(10)   // стек занят (например, запрос параметров соединения)
        }
    }

    private fun writeNow(bytes: ByteArray): Boolean {
        val g = gatt ?: return false
        val c = cmdChar ?: return false
        return if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) ==
                android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                c.value = bytes
                g.writeCharacteristic(c)
            }
        }
    }

    private fun route(uuid: java.util.UUID, value: ByteArray) {
        if (uuid == SrmProtocol.CHAR_OTA_CTRL) _otaEvents.tryEmit(value.copyOf())
        else SrmProtocol.parseState(value)?.let { _state.value = it }
    }

    private fun enableNotify(g: BluetoothGatt, ch: BluetoothGattCharacteristic): Boolean {
        g.setCharacteristicNotification(ch, true)
        val cccd = ch.getDescriptor(SrmProtocol.CCCD) ?: return false
        return if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(cccd, android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) ==
                android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            run {
                cccd.value = android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                g.writeDescriptor(cccd)
            }
        }
    }

    /** Запись в характеристику OTA с ожиданием подтверждения стека. true = принято. */
    suspend fun otaWrite(toData: Boolean, bytes: ByteArray): Boolean = writeLock.withLock {
        val g = gatt ?: return@withLock false
        val c = (if (toData) otaData else otaCtrl) ?: return@withLock false
        val type = if (toData) BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        var ok = false
        var tries = 0
        while (tries < 200) {
            tries++
            val done = CompletableDeferred<Int>()
            pendingWrite = done
            val started = if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, bytes, type) == android.bluetooth.BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run { c.writeType = type; c.value = bytes; g.writeCharacteristic(c) }
            }
            if (started) {
                val status = kotlinx.coroutines.withTimeoutOrNull(3000) { done.await() }
                pendingWrite = null
                ok = status == 0
                break
            }
            pendingWrite = null
            delay(10)   // стек занят предыдущей записью
        }
        ok
    }

    /** Для обновления прошивки: высокий приоритет соединения (быстрее передача). */
    fun setFastLink(fast: Boolean) {
        gatt?.requestConnectionPriority(
            if (fast) BluetoothGatt.CONNECTION_PRIORITY_HIGH else BluetoothGatt.CONNECTION_PRIORITY_BALANCED,
        )
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.requestMtu(247)
            } else {
                g.close()
                gatt = null
                cmdChar = null
                otaCtrl = null
                otaData = null
                otaBusy = false
                pendingWrite?.complete(-1)
                synchronized(queue) { queue.clear() }
                val wasReady = _link.value == LinkState.READY
                _link.value = LinkState.IDLE
                if (wasReady) _linkLost.tryEmit(Unit)
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            this@BleClient.mtu = mtu
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val service = g.getService(SrmProtocol.SERVICE)
            val cmd = service?.getCharacteristic(SrmProtocol.CHAR_COMMAND)
            val st = service?.getCharacteristic(SrmProtocol.CHAR_STATE)
            if (cmd == null || st == null) {
                disconnect()
                return
            }
            cmdChar = cmd
            stateChar = st
            otaCtrl = service.getCharacteristic(SrmProtocol.CHAR_OTA_CTRL)
            otaData = service.getCharacteristic(SrmProtocol.CHAR_OTA_DATA)
            // CCCD пишутся строго по одному: следующий в onDescriptorWrite
            if (!enableNotify(g, st)) _link.value = LinkState.READY
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: android.bluetooth.BluetoothGattDescriptor, status: Int) {
            val ctrl = otaCtrl
            if (d.characteristic.uuid == SrmProtocol.CHAR_STATE && ctrl != null) {
                if (enableNotify(g, ctrl)) return
            }
            _link.value = LinkState.READY
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            pendingWrite?.complete(status)
        }

        // API 33+
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            route(c.uuid, value)
        }

        @Deprecated("API < 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) {
                @Suppress("DEPRECATION")
                route(c.uuid, c.value ?: return)
            }
        }
    }
}
