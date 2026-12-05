package com.olesya.intervalrun.hr

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.olesya.intervalrun.domain.hr.HrEnv

/**
 * Разрешения Bluetooth. Android 12+: «Устройства поблизости» (BLUETOOTH_SCAN без геолокации + BLUETOOTH_CONNECT).
 * Android 11 и ниже: поиск BLE требует точной геолокации (и включённой геолокации), подключение — без запроса.
 */
object HrPermissions {
    fun required(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private fun granted(context: Context, p: String) =
        ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    fun canScan(context: Context): Boolean = required().all { granted(context, it) }

    fun canConnect(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || granted(context, Manifest.permission.BLUETOOTH_CONNECT)

    fun hasBle(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) &&
            context.getSystemService(BluetoothManager::class.java)?.adapter != null

    fun bluetoothOn(context: Context): Boolean = try {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
    } catch (e: SecurityException) {
        false
    }

    fun env(context: Context): HrEnv {
        val locationOff = Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            context.getSystemService(LocationManager::class.java)?.let { !LocationManagerCompat.isLocationEnabled(it) } == true
        return HrEnv(
            hasBle = hasBle(context),
            bluetoothOn = bluetoothOn(context),
            permitted = canScan(context),
            locationNeededOff = locationOff,
        )
    }
}
