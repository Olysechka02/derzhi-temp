package com.olesya.intervalrun.domain.reminder

import com.olesya.intervalrun.domain.model.WorkoutType
import java.time.DayOfWeek
import java.time.ZonedDateTime
import kotlin.random.Random

/** Что запланировано на день недели. */
enum class DayPlan(val label: String) {
    GYM("Зал"),
    RUN("Бег"),
    STEPPER("Степпер"),
    RUN_OR_STEPPER("Бег или степпер"),
    REST("Отдых"),
}

/** Настройки напоминаний: общий выключатель (по умолчанию включён — её просьба), время и план по дням. */
data class ReminderSettings(
    val enabled: Boolean = true,
    val hour: Int = 16,
    val minute: Int = 30,
    val days: Map<DayOfWeek, DayPlan> = DEFAULT_DAYS,
) {
    fun plan(day: DayOfWeek): DayPlan = days[day] ?: DEFAULT_DAYS.getValue(day)

    companion object {
        /** Её неделя: зал пн/ср/пт, бег вт и вс, чт — бег или степпер, сб — отдых. */
        val DEFAULT_DAYS: Map<DayOfWeek, DayPlan> = mapOf(
            DayOfWeek.MONDAY to DayPlan.GYM,
            DayOfWeek.TUESDAY to DayPlan.RUN,
            DayOfWeek.WEDNESDAY to DayPlan.GYM,
            DayOfWeek.THURSDAY to DayPlan.RUN_OR_STEPPER,
            DayOfWeek.FRIDAY to DayPlan.GYM,
            DayOfWeek.SATURDAY to DayPlan.REST,
            DayOfWeek.SUNDAY to DayPlan.RUN,
        )

        /**
         * Неделя по выбранным тренировкам (вход с нуля): зал — пн/ср/пт; бег — вт/чт/вс; степпер занимает свободные
         * дни (без зала — пн/ср/пт, с залом — вт/чт). Все три — [DEFAULT_DAYS]. Ничего не выбрано — тоже [DEFAULT_DAYS].
         */
        fun daysFor(run: Boolean, gym: Boolean, stepper: Boolean): Map<DayOfWeek, DayPlan> {
            if (!run && !gym && !stepper) return DEFAULT_DAYS
            val mwf = when {
                gym -> DayPlan.GYM
                stepper -> DayPlan.STEPPER
                else -> DayPlan.REST
            }
            val tue = when {
                run -> DayPlan.RUN
                gym && stepper -> DayPlan.STEPPER
                else -> DayPlan.REST
            }
            val thu = when {
                run && stepper -> DayPlan.RUN_OR_STEPPER
                run -> DayPlan.RUN
                gym && stepper -> DayPlan.STEPPER
                else -> DayPlan.REST
            }
            return mapOf(
                DayOfWeek.MONDAY to mwf,
                DayOfWeek.TUESDAY to tue,
                // Бег и степпер без зала: шесть дней подряд — много, среда свободна.
                DayOfWeek.WEDNESDAY to if (run && stepper && !gym) DayPlan.REST else mwf,
                DayOfWeek.THURSDAY to thu,
                DayOfWeek.FRIDAY to mwf,
                DayOfWeek.SATURDAY to DayPlan.REST,
                DayOfWeek.SUNDAY to if (run) DayPlan.RUN else DayPlan.REST,
            )
        }
    }
}

/** Следующая пробежка из плана: тип и короткая подпись («6,4 км», «6 × 400/200»). */
data class RunHint(val type: WorkoutType, val label: String)

/** Что уже сделано сегодня и что впереди. [gymProgram] — название тренировки дня в зале. */
data class TodayFacts(
    val gymDone: Boolean,
    val runDone: Boolean,
    val stepperDone: Boolean,
    val gymProgram: String?,
    val nextRun: RunHint?,
)

enum class ReminderKind { GYM, RUN, RUN_OR_STEPPER, STEPPER }

/** Текст напоминания; [index] — номер варианта (чтобы не повторять подряд). */
data class Reminder(val kind: ReminderKind, val index: Int, val title: String, val text: String)

/** О чём и когда напомнить (без android). */
object Reminders {
    private val WEEKDAYS = listOf("Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье")

    private fun program(f: TodayFacts) = f.gymProgram?.takeIf { it.isNotBlank() }?.let { "«$it»" }

    private fun run(f: TodayFacts): String {
        val r = f.nextRun ?: return "пробежка по самочувствию"
        return when (r.type) {
            WorkoutType.INTERVAL -> "интервалы ${r.label}"
            WorkoutType.EASY -> "спокойные ${r.label}"
            WorkoutType.LIGHT -> "лёгкая ${r.label}"
            WorkoutType.FREE -> "пробежка без плана"
        }
    }

    private val GYM: List<(TodayFacts, DayOfWeek) -> String> = listOf(
        { f, _ -> program(f)?.let { "Сегодня зал — $it. Не забудь бутылку воды 💧" } ?: "Сегодня зал. Не забудь бутылку воды 💧" },
        { f, _ -> "Вечером ${program(f) ?: "зал"}. Собери форму заранее — так выйти из дома проще 💪" },
        { f, _ -> "Скоро зал${program(f)?.let { ": $it" } ?: ""}. Перекуси что-нибудь лёгкое, чтобы были силы 🍌" },
        { f, d -> "${WEEKDAYS[d.value - 1]} — день зала${program(f)?.let { ", $it" } ?: ""}. Уже столько сделано — ещё один шаг ✨" },
    )

    private val RUN: List<(TodayFacts, DayOfWeek) -> String> = listOf(
        { f, _ -> "Сегодня бег: ${run(f)}. Соберись с силами вечером — хотя бы 20 минут уже победа" },
        { f, _ -> "Беговой день: ${run(f)}. Наушники заряжены? 🎧" },
        { f, _ -> "Сегодня ${run(f)}. Начни спокойно — первые минуты всегда самые тяжёлые, потом пойдёт" },
        { f, _ -> "Вечером пробежка — ${run(f)}. Пусть ноги вспомнят, какие они сильные 🏃" },
    )

    private val EITHER: List<(TodayFacts, DayOfWeek) -> String> = listOf(
        { _, d -> "${WEEKDAYS[d.value - 1]}: можно лёгкую пробежку или степпер — как самочувствие?" },
        { f, d -> "${WEEKDAYS[d.value - 1]}: ${run(f)} или полчаса на степпере — выбирай по настроению" },
        { _, _ -> "Сегодня по желанию: пробежка или степпер. Даже немного — это уже здорово 💛" },
    )

    private val STEPPER: List<(TodayFacts, DayOfWeek) -> String> = listOf(
        { _, _ -> "Сегодня степпер. Не забудь бутылку воды 💧" },
        { _, d -> "${WEEKDAYS[d.value - 1]} — день степпера. Начни спокойно, темп придёт сам" },
        { _, _ -> "Вечером степпер. Блок короткий — главное начать 💪" },
    )

    /** Вид напоминания для плана дня; null — отдых. */
    fun kindOf(plan: DayPlan): ReminderKind? = when (plan) {
        DayPlan.GYM -> ReminderKind.GYM
        DayPlan.RUN -> ReminderKind.RUN
        DayPlan.RUN_OR_STEPPER -> ReminderKind.RUN_OR_STEPPER
        DayPlan.STEPPER -> ReminderKind.STEPPER
        DayPlan.REST -> null
    }

    /**
     * Напоминание на сегодня по плану дня [plan]; null — отдых или такая тренировка сегодня уже сделана.
     * Вариант текста выбирается случайно, но не тот же, что в прошлый раз ([lastIndex]).
     */
    fun today(plan: DayPlan, day: DayOfWeek, facts: TodayFacts, lastIndex: Int?, random: Random = Random.Default): Reminder? {
        val (kind, title, variants) = when (plan) {
            DayPlan.REST -> return null
            DayPlan.GYM -> if (facts.gymDone) return null else Triple(ReminderKind.GYM, "Сегодня зал", GYM)
            DayPlan.RUN -> if (facts.runDone) return null else Triple(ReminderKind.RUN, "Сегодня бег", RUN)
            DayPlan.STEPPER -> if (facts.stepperDone) return null else Triple(ReminderKind.STEPPER, "Сегодня степпер", STEPPER)
            DayPlan.RUN_OR_STEPPER ->
                if (facts.runDone || facts.stepperDone) return null else Triple(ReminderKind.RUN_OR_STEPPER, "Бег или степпер", EITHER)
        }
        val choices = variants.indices.filter { it != lastIndex }.ifEmpty { variants.indices.toList() }
        val i = choices[random.nextInt(choices.size)]
        return Reminder(kind, i, title, variants[i](facts, day))
    }

    /** Ближайший момент напоминания строго после [now] в день не «Отдых»; null — выключено или вся неделя — отдых. */
    fun nextTrigger(now: ZonedDateTime, s: ReminderSettings): ZonedDateTime? {
        if (!s.enabled) return null
        for (d in 0..7) {
            val date = now.toLocalDate().plusDays(d.toLong())
            if (s.plan(date.dayOfWeek) == DayPlan.REST) continue
            val at = date.atTime(s.hour, s.minute).atZone(now.zone)
            if (at.isAfter(now)) return at
        }
        return null
    }
}
