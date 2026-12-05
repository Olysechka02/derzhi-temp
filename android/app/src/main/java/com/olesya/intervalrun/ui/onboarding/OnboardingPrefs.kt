package com.olesya.intervalrun.ui.onboarding

import android.content.Context
import com.olesya.intervalrun.data.SeedPolicy
import com.olesya.intervalrun.domain.onboarding.OnboardingDraft
import com.olesya.intervalrun.domain.onboarding.OnboardingFlow
import com.olesya.intervalrun.domain.onboarding.Pursuit
import com.olesya.intervalrun.domain.start.GymPlace
import com.olesya.intervalrun.domain.start.Level

/** Вход с нуля в настройках телефона: идёт ли он, черновик ответов (переживает смерть процесса) и «пройден». */
object OnboardingPrefs {
    private const val FILE = "onboarding"
    private const val KEY_DRAFT = "draft"
    private const val KEY_DONE = "done"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isDone(context: Context): Boolean = prefs(context).getBoolean(KEY_DONE, false)

    /**
     * Показывать ли вход с нуля: только там, где база не заложена владельцем ([SeedPolicy]) и вход ещё не пройден.
     * В личной сборке не показывается никогда.
     */
    fun needed(context: Context, seedOwner: Boolean = SeedPolicy.seedOwner): Boolean = !seedOwner && !isDone(context)

    fun draft(context: Context): OnboardingDraft? = OnboardingFlow.decode(prefs(context).getString(KEY_DRAFT, null))

    fun saveDraft(context: Context, d: OnboardingDraft) {
        prefs(context).edit().putString(KEY_DRAFT, OnboardingFlow.encode(d)).apply()
    }

    /** Вход пройден: больше не показывается, черновик не нужен. */
    fun markDone(context: Context) {
        prefs(context).edit().putBoolean(KEY_DONE, true).remove(KEY_DRAFT).apply()
    }
}

/** Выбранные уровни и параметры программ (нужны, чтобы при смене уровня знать, что собрано приложением само). */
object ProgramPrefs {
    private const val FILE = "program"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun level(context: Context, p: Pursuit): Level? =
        Level.entries.firstOrNull { it.name == prefs(context).getString("${p.name}_level", null) }

    fun setLevel(context: Context, p: Pursuit, level: Level?) {
        prefs(context).edit().apply { if (level == null) remove("${p.name}_level") else putString("${p.name}_level", level.name) }.apply()
    }

    fun gymPlace(context: Context): GymPlace? =
        GymPlace.entries.firstOrNull { it.name == prefs(context).getString("GYM_place", null) }

    fun gymDays(context: Context): Int = prefs(context).getInt("GYM_days", 3).coerceIn(2, 4)

    fun setGym(context: Context, place: GymPlace, days: Int) {
        prefs(context).edit().putString("GYM_place", place.name).putInt("GYM_days", days.coerceIn(2, 4)).apply()
    }

    fun runDays(context: Context): Int = prefs(context).getInt("RUN_days", 3).coerceIn(2, 4)

    fun setRunDays(context: Context, days: Int) {
        prefs(context).edit().putInt("RUN_days", days.coerceIn(2, 4)).apply()
    }

    fun stepperBase(context: Context): Int? = prefs(context).getInt("STEPPER_base", 0).takeIf { it > 0 }

    fun setStepperBase(context: Context, base: Int?) {
        prefs(context).edit().apply { if (base == null) remove("STEPPER_base") else putInt("STEPPER_base", base) }.apply()
    }
}
