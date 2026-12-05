package com.olesya.intervalrun.ui.onboarding

import android.content.Context
import com.olesya.intervalrun.data.GymRepository
import com.olesya.intervalrun.data.Repository
import com.olesya.intervalrun.domain.calories.Calories
import com.olesya.intervalrun.domain.gym.GymProgram
import com.olesya.intervalrun.domain.onboarding.OnboardingDraft
import com.olesya.intervalrun.domain.onboarding.Pursuit
import com.olesya.intervalrun.domain.start.GymPlace
import com.olesya.intervalrun.domain.start.Level
import com.olesya.intervalrun.domain.start.gymStart
import com.olesya.intervalrun.domain.reminder.ReminderSettings
import com.olesya.intervalrun.reminder.ReminderPrefs
import com.olesya.intervalrun.reminder.ReminderScheduler
import com.olesya.intervalrun.ui.home.HomePrefs
import com.olesya.intervalrun.ui.home.HomeTab
import com.olesya.intervalrun.ui.setup.AddressPrefs
import com.olesya.intervalrun.ui.setup.ProfilePrefs
import com.olesya.intervalrun.ui.setup.SetupPrefs
import com.olesya.intervalrun.ui.setup.StepperPrefs

/** Ответы по одной тренировке: уровень и то, что к нему спрашивается. */
data class LevelChoice(
    val level: Level,
    /** Бег: сколько раз в неделю (2–4; у начального всегда 3). */
    val runDays: Int = 3,
    val gymPlace: GymPlace = GymPlace.GYM,
    val gymDays: Int = 3,
    /** Степпер: комфортный уровень сопротивления; null — «Не знаю», первая тренировка пробная. */
    val stepperBase: Int? = null,
)

fun Pursuit.tab(): HomeTab = when (this) {
    Pursuit.RUN -> HomeTab.RUN
    Pursuit.GYM -> HomeTab.GYM
    Pursuit.STEPPER -> HomeTab.STEPPER
}

/** Уровень сопротивления степпера, с которого строится план, пока человек не знает свой (его уточнит пробный блок). */
const val STEPPER_DEFAULT_BASE = 6

/** Запись выбора в базу и настройки: вход с нуля и «Уровень и программа» в настройках. */
object ProgramSetup {
    /** Ответы входа по тренировке; null — тренировка не выбрана или уровень не задан. */
    fun choiceOf(d: OnboardingDraft, p: Pursuit): LevelChoice? {
        if (p !in d.pursuits) return null
        val level = d.level(p) ?: return null
        return when (p) {
            Pursuit.RUN -> LevelChoice(level, runDays = if (level == Level.BEGINNER) 3 else d.runDays)
            Pursuit.GYM -> LevelChoice(level, gymPlace = d.gymPlace ?: return null, gymDays = d.gymDays)
            Pursuit.STEPPER -> LevelChoice(level, stepperBase = if (d.stepperUnknown) null else d.stepperBaseLevel())
        }
    }

    /**
     * Заканчивает вход с нуля одним проходом: вкладки, очередь бега, программы зала, степпер, профиль, обращение.
     * Признак «вход пройден» ставится последним: если процесс убьют посередине, вход начнётся с того же экрана
     * с теми же ответами, а всё записанное повторно ничего не ломает (на пустой базе записи идемпотентны).
     */
    suspend fun finishOnboarding(context: Context, d: OnboardingDraft, repo: Repository, gym: GymRepository) {
        Pursuit.entries.forEach { p -> choiceOf(d, p)?.let { apply(context, p, it, fresh = true, repo, gym) } }
        val tabs = Pursuit.entries.filter { it in d.pursuits }.map { it.tab() }.toSet()
        HomePrefs.setEnabledTabs(context, tabs)
        HomePrefs.setTab(context, tabs.minBy { it.ordinal })
        // Напоминания — по выбранным тренировкам, а не по неделе по умолчанию; уже настроенные дни не трогаем.
        if (ReminderPrefs.daysUntouched(context)) {
            val s = ReminderPrefs.load(context)
            ReminderPrefs.save(
                context,
                s.copy(days = ReminderSettings.daysFor(HomeTab.RUN in tabs, HomeTab.GYM in tabs, HomeTab.STEPPER in tabs)),
            )
            ReminderScheduler.schedule(context)
        }
        d.weight.takeIf { it.isNotBlank() }?.let { w -> Calories.parseWeight(w)?.let { ProfilePrefs.setWeight(context, it) } }
        d.birth.takeIf { it.isNotBlank() }?.let { b -> Calories.parseBirth(b)?.let { ProfilePrefs.setBirth(context, it) } }
        d.sex?.let { ProfilePrefs.setSex(context, it) }
        d.address?.let { AddressPrefs.set(context, it) }
        SetupPrefs.markDone(context) // экран «Настройка телефона» на первом запуске не нужен: разрешения — перед первой пробежкой
        OnboardingPrefs.markDone(context)
    }

    /**
     * Уровень одной тренировки. [fresh] — вход с нуля на пустой базе (`install*`); иначе смена уровня из настроек:
     * история, фото и достижения остаются, пересобираются только план, очередь и программы этой тренировки.
     * Зал: новые программы добавляются, прежние стартовые убираются, только если их не правили (см. [GymRepository.restartGymPrograms]).
     */
    suspend fun apply(context: Context, p: Pursuit, c: LevelChoice, fresh: Boolean, repo: Repository, gym: GymRepository) {
        when (p) {
            Pursuit.RUN -> {
                val days = if (c.level == Level.BEGINNER) 3 else c.runDays
                if (fresh) repo.installRunStart(c.level, days) else repo.restartRunProgram(c.level, days)
                ProgramPrefs.setRunDays(context, days)
            }
            Pursuit.GYM -> {
                val programs = gymStart(c.level, c.gymPlace, c.gymDays)
                if (fresh) gym.installStartPrograms(programs) else gym.restartGymPrograms(programs, previousGymPrograms(context))
                ProgramPrefs.setGym(context, c.gymPlace, c.gymDays)
            }
            Pursuit.STEPPER -> {
                val base = c.stepperBase ?: STEPPER_DEFAULT_BASE
                if (fresh) gym.installStepperStart(c.level, base) else gym.restartStepper(c.level, base)
                ProgramPrefs.setStepperBase(context, c.stepperBase)
                StepperPrefs.setTrialFirst(context, c.stepperBase == null)
            }
        }
        ProgramPrefs.setLevel(context, p, c.level)
    }

    /** Стартовые программы зала, которые приложение собрало при прошлом выборе (по сохранённым ответам); нет выбора — пусто. */
    fun previousGymPrograms(context: Context): List<GymProgram> {
        val level = ProgramPrefs.level(context, Pursuit.GYM) ?: return emptyList()
        val place = ProgramPrefs.gymPlace(context) ?: return emptyList()
        return gymStart(level, place, ProgramPrefs.gymDays(context))
    }
}
