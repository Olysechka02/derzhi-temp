package com.olesya.intervalrun.hr

import android.content.Context

/** Запомненные часы/пояс: адрес и имя — в общих настройках приложения («settings»). */
object HrPrefs {
    private const val FILE = "settings"
    private const val KEY_ADDRESS = "hr_device_address"
    private const val KEY_NAME = "hr_device_name"

    data class Device(val address: String, val name: String?)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun device(context: Context): Device? {
        val p = prefs(context)
        val address = p.getString(KEY_ADDRESS, null) ?: return null
        return Device(address, p.getString(KEY_NAME, null))
    }

    fun save(context: Context, d: Device) {
        prefs(context).edit().putString(KEY_ADDRESS, d.address).putString(KEY_NAME, d.name).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_ADDRESS).remove(KEY_NAME).apply()
    }
}
