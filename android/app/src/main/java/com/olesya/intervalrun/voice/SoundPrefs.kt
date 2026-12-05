package com.olesya.intervalrun.voice

import android.content.Context

/** Настройки звука: сигналы степпера и выбранный голос (пакет озвучки). */
object SoundPrefs {
    private const val FILE = "sound"
    private const val KEY_BEEPS = "stepper_beeps"
    private const val KEY_PACK = "voice_pack"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** «Звуковые сигналы» в начале и в конце отрезка степпера (по умолчанию включены). */
    fun beeps(context: Context): Boolean = prefs(context).getBoolean(KEY_BEEPS, true)

    fun setBeeps(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_BEEPS, on).apply()
    }

    /** Id выбранного пакета озвучки; null — стандартный голос (нейросеть). */
    fun voicePack(context: Context): String? = prefs(context).getString(KEY_PACK, null)

    fun setVoicePack(context: Context, packId: String?) {
        prefs(context).edit().apply { if (packId == null) remove(KEY_PACK) else putString(KEY_PACK, packId) }.apply()
    }
}
