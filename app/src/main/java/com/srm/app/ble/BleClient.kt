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
import kotlinx.coroutines.flow.MutableStateFlow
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

    private val _state = MutableStateFlow(DeviceState())
    val state: StateFlow<DeviceState> = _state.asStateFlow()

    private val _deviceName = MutableStateFlow<String?>(null)
    val deviceName: StateFlow<String?> = _deviceName.asStateFlow()

    private val _demo = MutableStateFlow(false)
    val demo: StateFlow<Boolean> = _demo.asStateFlow()
    private var demoDevice: DemoDevice? = null

    private var gatt: BluetoothGatt? = null
    private var cmdChar: BluetoothGattCharacteristic? = null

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
        runCatching { send(SrmProtocol.command(SrmProtocol.CMD_STOP_ALL)) }
        gatt?.close()
        gatt = null
        cmdChar = null
        _link.value = LinkState.IDLE
    }

    /** Возвращает false, если соединения нет или запись не принята стеком. */
    fun send(bytes: ByteArray): Boolean {
        demoDevice?.let { it.handle(bytes); return true }
        val g = gatt ?: return false
        val c = cmdChar ?: return false
        if (_link.value != LinkState.READY) return false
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

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.requestMtu(64)
            } else {
                g.close()
                gatt = null
                cmdChar = null
                _link.value = LinkState.IDLE
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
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
            g.setCharacteristicNotification(st, true)
            val cccd = st.getDescriptor(SrmProtocol.CCCD)
            if (cccd != null) {
                if (Build.VERSION.SDK_INT >= 33) {
                    g.writeDescriptor(cccd, android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    run {
                        cccd.value = android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        g.writeDescriptor(cccd)
                    }
                }
            }
            _link.value = LinkState.READY
        }

        // API 33+
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            SrmProtocol.parseState(value)?.let { _state.value = it }
        }

        @Deprecated("API < 33")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) {
                @Suppress("DEPRECATION")
                SrmProtocol.parseState(c.value ?: return)?.let { _state.value = it }
            }
        }
    }
}
