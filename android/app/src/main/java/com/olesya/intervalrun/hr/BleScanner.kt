package com.olesya.intervalrun.hr

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import android.util.Log

/**
 * Поиск датчиков пульса — только на экране «Часы и пульс» (во время тренировки не ищем, подключаемся по адресу).
 * Обычно — с фильтром по стандартному сервису пульса 0x180D; [start] с filtered = false — все BLE-устройства рядом
 * (многие часы в режиме трансляции не кладут 0x180D в рекламу, только имя).
 */
@SuppressLint("MissingPermission") // вызывается только при HrPermissions.canScan
class BleScanner(context: Context) {
    data class Found(val address: String, val name: String?, val rssi: Int, val advertisesHr: Boolean)

    private val app = context.applicationContext
    private var callback: ScanCallback? = null

    /** @return false — поиск не начался (нет Bluetooth/разрешения/выключен). */
    fun start(onFound: (Found) -> Unit, onFailed: () -> Unit, filtered: Boolean = true): Boolean {
        stop()
        if (!HrPermissions.canScan(app)) return false
        val scanner = try {
            app.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
        } catch (e: SecurityException) {
            null
        } ?: return false
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = try {
                    result.scanRecord?.deviceName ?: result.device.name
                } catch (e: SecurityException) {
                    null
                }
                val hr = result.scanRecord?.serviceUuids?.any { it.uuid == HrUuids.SERVICE } == true
                onFound(Found(result.device.address, name, result.rssi, hr))
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "scan failed: $errorCode")
                onFailed()
            }
        }
        val filters = if (filtered) listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(HrUuids.SERVICE)).build()) else emptyList()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        return try {
            scanner.startScan(filters, settings, cb)
            callback = cb
            true
        } catch (e: Exception) {
            Log.w(TAG, "cannot start scan", e)
            false
        }
    }

    fun stop() {
        val cb = callback ?: return
        callback = null
        try {
            app.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner?.stopScan(cb)
        } catch (e: Exception) {
            Log.w(TAG, "cannot stop scan", e)
        }
    }

    private companion object {
        const val TAG = "BleScanner"
    }
}
