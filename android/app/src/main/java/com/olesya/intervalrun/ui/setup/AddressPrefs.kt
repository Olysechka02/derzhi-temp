package com.olesya.intervalrun.ui.setup

import android.content.Context
import com.olesya.intervalrun.domain.address.Address
import com.olesya.intervalrun.domain.address.Addressing

/**
 * «Обращение» в настройках телефона: в каком роде приложение пишет и говорит о человеке. Отдельно от голоса.
 * Личная сборка по умолчанию женская (у владельца ничего не меняется); в сборке «для всех» выбирается на входе.
 */
object AddressPrefs {
    private const val FILE = "address"
    private const val KEY = "address"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Выбранное обращение; null — ещё не выбирали. */
    fun get(context: Context): Address? = Address.entries.firstOrNull { it.name == prefs(context).getString(KEY, null) }

    /** Действующее обращение: выбранное, иначе женское. */
    fun effective(context: Context): Address = get(context) ?: Address.FEMININE

    fun set(context: Context, address: Address) {
        prefs(context).edit().putString(KEY, address.name).apply()
        apply(context)
    }

    /** Выставить обращение для текстов домена (при запуске приложения и после любой правки). */
    fun apply(context: Context) {
        Addressing.current = effective(context)
    }
}
