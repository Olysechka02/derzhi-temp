package com.olesya.intervalrun.hr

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
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.olesya.intervalrun.domain.hr.ConnectPlanner
import com.olesya.intervalrun.domain.hr.ConnectStep
import com.olesya.intervalrun.domain.hr.HrParser
import com.olesya.intervalrun.domain.hr.ReconnectPolicy
import com.olesya.intervalrun.domain.hr.ScanPick

/**
 * Пульс со стандартного BLE-датчика (Heart Rate Service 0x180D, уведомления 0x2A37) по адресу — без общего поиска:
 * во время тренировки батарею на сканирование не тратим. Разрыв связи — тихое переподключение с паузами
 * [ReconnectPolicy]. Подключение по голому адресу после перезагрузки телефона может не пройти никогда (стек не знает
 * тип случайного адреса, ошибка 133): тогда [ConnectPlanner] даёт короткий экономный поиск именно этого адреса (до 10 с,
 * до первой находки) и подключение к найденному устройству; адрес давно не виден — ищем ещё и по имени (часы с
 * меняющимся адресом), новый адрес запоминается, только когда у него нашёлся сервис пульса.
 * Нет Bluetooth, он выключен, разрешение отозвано — не падаем, ждём и пробуем снова (нет Bluetooth вообще — не пробуем).
 * Колбэки GATT и поиска перекладываются на главный поток.
 */
@SuppressLint("MissingPermission") // разрешение проверяется перед каждым обращением (HrPermissions)
class BleHrSource(context: Context, private var address: String, private val name: String?) : HrSource {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val policy = ReconnectPolicy()
    private val planner = ConnectPlanner()
    private var listener: HrListener? = null
    private var gatt: BluetoothGatt? = null
    private var running = false

    /** Устройство взято из поиска под другим адресом: запомнить его адрес после включения уведомлений. */
    private var adoptedAddress: String? = null
    private var scan: ScanCallback? = null
    private val reconnect = Runnable { attempt() }
    private val scanTimeout = Runnable { finishScan(null, null) }

    override fun start(listener: HrListener) {
        if (running) return
        this.listener = listener
        running = true
        attempt()
    }

    override fun stop() {
        running = false
        main.removeCallbacks(reconnect)
        main.removeCallbacks(scanTimeout)
        stopScan()
        closeGatt()
        listener = null
    }

    private fun adapter(): BluetoothAdapter? = try {
        app.getSystemService(BluetoothManager::class.java)?.adapter
    } catch (e: Exception) {
        null
    }

    private fun attempt() {
        if (!running) return
        val adapter = adapter()
        if (adapter == null) {
            Log.i(TAG, "no bluetooth adapter, heart rate is off")
            listener?.onConnected(false)
            return
        }
        val ready = try {
            HrPermissions.canConnect(app) && adapter.isEnabled
        } catch (e: SecurityException) {
            false
        }
        if (!ready) {
            listener?.onConnected(false)
            scheduleReconnect()
            return
        }
        val step = planner.next(hasName = name != null)
        if (step != ConnectStep.CONNECT && startScan(adapter, step)) return
        val device = try {
            adapter.getRemoteDevice(address)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "bad device address", e)
            return
        }
        connect(device)
    }

    private fun connect(device: BluetoothDevice) {
        closeGatt()
        gatt = try {
            device.connectGatt(app, false, callback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            Log.w(TAG, "no permission to connect", e)
            null
        }
        if (gatt == null) {
            planner.connectFailed()
            scheduleReconnect()
        }
    }

    /** Короткий экономный поиск по адресу (и имени); false — поиск не запустить (нет разрешения и т. п.). */
    private fun startScan(adapter: BluetoothAdapter, step: ConnectStep): Boolean {
        if (!HrPermissions.canScan(app)) return false
        val scanner = try {
            adapter.bluetoothLeScanner
        } catch (e: SecurityException) {
            null
        } ?: return false
        val filters = buildList {
            add(ScanFilter.Builder().setDeviceAddress(address).build())
            if (step == ConnectStep.SCAN_ADDRESS_OR_NAME && name != null) add(ScanFilter.Builder().setDeviceName(name).build())
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                main.post {
                    if (scan !== this || !running) return@post
                    val foundName = try {
                        result.scanRecord?.deviceName ?: result.device.name
                    } catch (e: SecurityException) {
                        null
                    }
                    when (planner.pick(step, result.device.address, foundName, address, name)) {
                        ScanPick.USE -> finishScan(result.device, null)
                        ScanPick.ADOPT -> finishScan(result.device, result.device.address)
                        ScanPick.IGNORE -> Unit
                    }
                }
            }

            override fun onScanFailed(errorCode: Int) {
                main.post { if (scan === this) finishScan(null, null) }
            }
        }
        return try {
            scanner.startScan(filters, settings, cb)
            scan = cb
            main.postDelayed(scanTimeout, SCAN_MS)
            Log.i(TAG, "looking for the watch: $step")
            true
        } catch (e: Exception) {
            Log.w(TAG, "address scan failed", e)
            false
        }
    }

    private fun finishScan(device: BluetoothDevice?, adopt: String?) {
        main.removeCallbacks(scanTimeout)
        stopScan()
        planner.scanFinished(found = device != null)
        if (!running) return
        if (device == null) {
            scheduleReconnect()
            return
        }
        adoptedAddress = adopt
        connect(device)
    }

    private fun stopScan() {
        val cb = scan ?: return
        scan = null
        try {
            adapter()?.bluetoothLeScanner?.stopScan(cb)
        } catch (e: Exception) {
            Log.w(TAG, "cannot stop scan", e)
        }
    }

    private fun scheduleReconnect() {
        if (!running) return
        main.removeCallbacks(reconnect)
        main.postDelayed(reconnect, policy.nextDelayMs())
    }

    private fun closeGatt() {
        val g = gatt ?: return
        gatt = null
        try {
            g.disconnect()
        } catch (e: Exception) {
            Log.w(TAG, "gatt disconnect failed", e)
        } finally {
            runCatching { g.close() }
        }
    }

    private fun lost(g: BluetoothGatt) {
        if (g !== gatt) {
            runCatching { g.close() }
            return
        }
        adoptedAddress = null
        closeGatt()
        planner.connectFailed()
        listener?.onConnected(false)
        scheduleReconnect()
    }

    private fun enableNotifications(g: BluetoothGatt) {
        val ch = g.getService(HrUuids.SERVICE)?.getCharacteristic(HrUuids.MEASUREMENT)
        val cccd = ch?.getDescriptor(HrUuids.CCCD)
        if (ch == null || cccd == null) {
            Log.w(TAG, "device has no heart rate measurement")
            lost(g)
            return
        }
        try {
            g.setCharacteristicNotification(ch, true)
            val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(cccd, value)
            } else {
                @Suppress("DEPRECATION")
                cccd.value = value
                @Suppress("DEPRECATION")
                g.writeDescriptor(cccd)
            }
        } catch (e: SecurityException) {
            lost(g)
        }
    }

    private fun onValue(g: BluetoothGatt, value: ByteArray?) {
        val bytes = value ?: return
        main.post {
            if (g !== gatt || !running) return@post
            HrParser.parse(bytes)?.let { listener?.onSample(it) }
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                if (g !== gatt) {
                    runCatching { g.close() }
                    return@post
                }
                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    try {
                        if (!g.discoverServices()) lost(g)
                    } catch (e: SecurityException) {
                        lost(g)
                    }
                } else {
                    lost(g)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post {
                if (g !== gatt) return@post
                if (status == BluetoothGatt.GATT_SUCCESS) enableNotifications(g) else lost(g)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            main.post {
                if (g !== gatt) return@post
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    policy.reset()
                    planner.connected()
                    adoptedAddress?.let { a ->
                        // Сервис пульса у устройства с тем же именем есть — это её часы с новым адресом.
                        address = a
                        listener?.onAddressChanged(a)
                    }
                    adoptedAddress = null
                    listener?.onConnected(true)
                } else {
                    lost(g)
                }
            }
        }

        // Android 13+: значение приходит параметром.
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray) {
            if (ch.uuid == HrUuids.MEASUREMENT) onValue(g, value)
        }

        // До Android 13 — только этот вариант (на 13+ его не обрабатываем, чтобы не считать пакет дважды).
        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            @Suppress("DEPRECATION")
            if (ch.uuid == HrUuids.MEASUREMENT) onValue(g, ch.value?.copyOf())
        }
    }

    private companion object {
        const val TAG = "BleHrSource"
        const val SCAN_MS = 10_000L
    }
}
