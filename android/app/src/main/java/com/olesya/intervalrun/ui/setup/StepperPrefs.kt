package com.olesya.intervalrun.ui.setup

import android.content.Context
import com.olesya.intervalrun.domain.gym.stepper.PulseLimits
import java.time.LocalDate

/**
 * Пороги пульса степпера в настройках телефона: расчёт от возраста (дата рождения — в «Профиле») или ручные два
 * числа. Ручные пороги держатся, пока не нажато «Сбросить к расчёту». Выставленные пороги ([apply]) попадают в
 * [PulseLimits.current] — по ним записываются новые блоки; записанные блоки хранят свои (см. [PulseLimits]).
 */
object StepperPrefs {
    private const val FILE = "stepper"
    private const val KEY_OK = "pulse_ok"
    private const val KEY_FAIL = "pulse_fail"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Ручные пороги; null — расчёт по возрасту. */
    fun manual(context: Context): PulseLimits? {
        val p = prefs(context)
        if (!p.contains(KEY_OK) || !p.contains(KEY_FAIL)) return null
        return PulseLimits.clamped(p.getInt(KEY_OK, 0), p.getInt(KEY_FAIL, 0))
    }

    /** Пороги из расчёта по дате рождения профиля (без даты — 150 / 155). */
    fun calculated(context: Context, today: LocalDate = LocalDate.now()): PulseLimits =
        PulseLimits.forBirth(ProfilePrefs.load(context).birthDate, today)

    fun resolve(context: Context, today: LocalDate = LocalDate.now()): PulseLimits = manual(context) ?: calculated(context, today)

    /** Записать ручные пороги ([limits]) или вернуться к расчёту (null). */
    fun setManual(context: Context, limits: PulseLimits?) {
        prefs(context).edit().apply {
            if (limits == null) {
                remove(KEY_OK)
                remove(KEY_FAIL)
            } else {
                val c = PulseLimits.clamped(limits.success, limits.fail)
                putInt(KEY_OK, c.success)
                putInt(KEY_FAIL, c.fail)
            }
        }.apply()
        apply(context)
    }

    private const val KEY_TRIAL_FIRST = "trial_first"

    /** Первая тренировка степпера — пробный блок («Не знаю» на входе или при смене уровня); снимается, когда проба закончилась. */
    fun trialFirst(context: Context): Boolean = prefs(context).getBoolean(KEY_TRIAL_FIRST, false)

    fun setTrialFirst(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_TRIAL_FIRST, on).apply()
    }

    /** Выставить действующие пороги (при запуске приложения и после любой правки). */
    fun apply(context: Context) {
        PulseLimits.current = resolve(context)
    }
}
