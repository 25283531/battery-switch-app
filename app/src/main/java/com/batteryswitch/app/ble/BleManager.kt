package com.batteryswitch.app.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

object BleUuids {
    val SERVICE: UUID = UUID.fromString("7A3B0001-4C5D-4E6F-8A9B-0C1D2E3F4A5B")
    val PROVISION: UUID = UUID.fromString("7A3B0002-4C5D-4E6F-8A9B-0C1D2E3F4A5B")
    val STATE: UUID = UUID.fromString("7A3B0003-4C5D-4E6F-8A9B-0C1D2E3F4A5B")
    val SETTINGS: UUID = UUID.fromString("7A3B0004-4C5D-4E6F-8A9B-0C1D2E3F4A5B")
    val COMMAND: UUID = UUID.fromString("7A3B0005-4C5D-4E6F-8A9B-0C1D2E3F4A5B")
    val INFO: UUID = UUID.fromString("7A3B0006-4C5D-4E6F-8A9B-0C1D2E3F4A5B")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
    const val NAME_PREFIX = "BatterySwitch-"
}

data class FoundDevice(val name: String, val address: String, val rssi: Int)

fun bluetoothAdapter(context: Context): BluetoothAdapter? {
    val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    return manager?.adapter
}

/** 扫描广播名为 BatterySwitch-XXXX 的设备 */
@SuppressLint("MissingPermission")
class BleScanner(private val context: Context) {

    private var callback: ScanCallback? = null

    fun start(onFound: (FoundDevice) -> Unit): Boolean {
        val adapter = bluetoothAdapter(context) ?: return false
        if (!adapter.isEnabled) return false
        val scanner = adapter.bluetoothLeScanner ?: return false
        stop()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: result.device.name ?: return
                if (!name.startsWith(BleUuids.NAME_PREFIX)) return
                onFound(FoundDevice(name, result.device.address, result.rssi))
            }
        }
        callback = cb
        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(BleUuids.SERVICE))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        return try {
            scanner.startScan(listOf(filter), settings, cb)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun stop() {
        val cb = callback ?: return
        callback = null
        try {
            bluetoothAdapter(context)?.bluetoothLeScanner?.stopScan(cb)
        } catch (e: Exception) {
            // 蓝牙已关闭等情况，忽略
        }
    }
}

/**
 * 与一台设备的蓝牙连接。状态/信息通过通知推送到 StateFlow，
 * 读写操作串行执行（GATT 同一时间只能做一件事）。
 */
@SuppressLint("MissingPermission")
class BleConnection(private val context: Context) {

    private var gatt: BluetoothGatt? = null
    private val opMutex = Mutex()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected

    private val _stateJson = MutableStateFlow<String?>(null)
    val stateJson: StateFlow<String?> = _stateJson

    private val _infoJson = MutableStateFlow<String?>(null)
    val infoJson: StateFlow<String?> = _infoJson

    private var connectDeferred: CompletableDeferred<Boolean>? = null
    private var discoverDeferred: CompletableDeferred<Boolean>? = null
    private var readDeferred: CompletableDeferred<ByteArray?>? = null
    private var writeDeferred: CompletableDeferred<Boolean>? = null
    private var descriptorDeferred: CompletableDeferred<Boolean>? = null

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    _connected.value = true
                    g.requestMtu(512)
                    g.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    _connected.value = false
                    connectDeferred?.complete(false)
                    discoverDeferred?.complete(false)
                    readDeferred?.complete(null)
                    writeDeferred?.complete(false)
                    descriptorDeferred?.complete(false)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val ok = status == BluetoothGatt.GATT_SUCCESS &&
                g.getService(BleUuids.SERVICE) != null
            discoverDeferred?.complete(ok)
            connectDeferred?.complete(ok)
        }

        @Deprecated("旧系统回调")
        override fun onCharacteristicRead(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            @Suppress("DEPRECATION")
            val value = if (status == BluetoothGatt.GATT_SUCCESS) characteristic.value else null
            readDeferred?.complete(value)
        }

        override fun onCharacteristicRead(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            readDeferred?.complete(
                if (status == BluetoothGatt.GATT_SUCCESS) value else null
            )
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            writeDeferred?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        @Deprecated("旧系统回调")
        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            @Suppress("DEPRECATION")
            handleNotify(characteristic.uuid, characteristic.value)
        }

        override fun onCharacteristicChanged(
            g: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            handleNotify(characteristic.uuid, value)
        }

        override fun onDescriptorWrite(
            g: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            descriptorDeferred?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }
    }

    private fun handleNotify(uuid: UUID, value: ByteArray?) {
        if (value == null) return
        val text = String(value, Charsets.UTF_8)
        when (uuid) {
            BleUuids.STATE -> _stateJson.value = text
            BleUuids.INFO -> _infoJson.value = text
        }
    }

    suspend fun connect(address: String): Boolean {
        disconnect()
        val adapter = bluetoothAdapter(context) ?: return false
        if (!adapter.isEnabled) return false
        val device: BluetoothDevice = try {
            adapter.getRemoteDevice(address)
        } catch (e: Exception) {
            return false
        }
        connectDeferred = CompletableDeferred()
        discoverDeferred = CompletableDeferred()
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        val ok = withTimeoutOrNull(15_000) { connectDeferred?.await() } ?: false
        if (!ok) {
            disconnect()
            return false
        }
        // 打开状态与信息通知
        enableNotify(BleUuids.STATE)
        enableNotify(BleUuids.INFO)
        return true
    }

    fun disconnect() {
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (e: Exception) {
            // 忽略
        }
        gatt = null
        _connected.value = false
    }

    private fun characteristic(uuid: UUID): BluetoothGattCharacteristic? =
        gatt?.getService(BleUuids.SERVICE)?.getCharacteristic(uuid)

    private suspend fun enableNotify(uuid: UUID): Boolean = opMutex.withLock {
        val g = gatt ?: return false
        val ch = characteristic(uuid) ?: return false
        if (!g.setCharacteristicNotification(ch, true)) return false
        val descriptor = ch.getDescriptor(BleUuids.CCCD) ?: return true
        descriptorDeferred = CompletableDeferred()
        val started = if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) ==
                BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            g.writeDescriptor(descriptor)
        }
        if (!started) return false
        withTimeoutOrNull(5_000) { descriptorDeferred?.await() } ?: false
    }

    suspend fun read(uuid: UUID): String? = opMutex.withLock {
        val g = gatt ?: return null
        val ch = characteristic(uuid) ?: return null
        readDeferred = CompletableDeferred()
        if (!g.readCharacteristic(ch)) return null
        val bytes = withTimeoutOrNull(8_000) { readDeferred?.await() }
        bytes?.let { String(it, Charsets.UTF_8) }
    }

    suspend fun write(uuid: UUID, json: String): Boolean = opMutex.withLock {
        val g = gatt ?: return false
        val ch = characteristic(uuid) ?: return false
        val bytes = json.toByteArray(Charsets.UTF_8)
        writeDeferred = CompletableDeferred()
        val started = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(
                ch, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            ) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            ch.value = bytes
            ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            g.writeCharacteristic(ch)
        }
        if (!started) return false
        withTimeoutOrNull(8_000) { writeDeferred?.await() } ?: false
    }
}
