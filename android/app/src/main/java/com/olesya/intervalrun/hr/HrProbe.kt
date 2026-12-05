package com.olesya.intervalrun.hr

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.olesya.intervalrun.domain.hr.ProbeResult

/**
 * Проверка устройства, выбранного в списке: подключиться, найти сервис пульса, отключиться. Только после
 * [ProbeResult.HAS_HR] часы запоминаются. Результат — один раз, на главном потоке; [cancel] — молча всё закрыть.
 */
@SuppressLint("MissingPermission") // вызывается после разрешений экрана «Часы и пульс»; SecurityException ловится
class HrProbe(context: Context, private val address: String, private val onResult: (ProbeResult) -> Unit) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var done = false
    private val timeout = Runnable { finish(ProbeResult.FAILED) }

    fun start() {
        val device = try {
            app.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(address)
        } catch (e: Exception) {
            null
        }
        gatt = try {
            device?.connectGatt(app, false, callback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            null
        }
        if (gatt == null) finish(ProbeResult.FAILED) else main.postDelayed(timeout, TIMEOUT_MS)
    }

    fun cancel() {
        done = true
        close()
    }

    private fun finish(r: ProbeResult) {
        if (done) return
        done = true
        close()
        onResult(r)
    }

    private fun close() {
        main.removeCallbacks(timeout)
        val g = gatt ?: return
        gatt = null
        try {
            g.disconnect()
        } catch (e: Exception) {
            // ничего: закрываем ниже
        } finally {
            runCatching { g.close() }
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    val ok = try {
                        g.discoverServices()
                    } catch (e: SecurityException) {
                        false
                    }
                    if (!ok) finish(ProbeResult.FAILED)
                } else {
                    finish(ProbeResult.FAILED)
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post {
                when {
                    status != BluetoothGatt.GATT_SUCCESS -> finish(ProbeResult.FAILED)
                    g.getService(HrUuids.SERVICE)?.getCharacteristic(HrUuids.MEASUREMENT) != null -> finish(ProbeResult.HAS_HR)
                    else -> finish(ProbeResult.NO_HR)
                }
            }
        }
    }

    private companion object {
        const val TIMEOUT_MS = 20_000L
    }
}
