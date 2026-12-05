package com.olesya.intervalrun.domain.achievements

import com.olesya.intervalrun.domain.reminder.DayPlan
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

enum class AchSection { REGULARITY, RECORDS, VOLUME, STEPPER_BODY }

enum class RunKind { INTERVAL, EASY, OTHER }

/**
 * A saved run. Callers pass only saved, non-deleted runs; [counted] = false means the run is
 * ignored by every achievement (draft / excluded from stats).
 */
data class RunFact(
    val start: Instant,
    val kind: RunKind,
    val km: Double,
    val fastAvgPaceSecPerKm: Int? = null,
    val avgPulse: Int? = null,
    val knee: Int? = null,
    val counted: Boolean = true,
    val completed: Boolean = true,
    val hasPhoto: Boolean = false,
    val intervalReps: Int = 0,
    val fastRepMeters: Int = 0,
    /** Отдых между ускорениями, м (для «8 × 400/400»). */
    val recoverMeters: Int = 0,
)

data class GymFact(
    val start: Instant,
    val completionPercent: Int,
    val recordsCount: Int = 0,
    val tonnageKg: Double = 0.0,
    val stretchDone: Boolean = false,
    val hasPhoto: Boolean = false,
    val knee: Int? = null,
    val counted: Boolean = true,
    val avgPulse: Int? = null,
)

/**
 * A done (not skipped) stepper block. Since field-7 the stepper is its own activity: every block is a workout.
 * [standalone] = false is kept only for old tests/data shapes — the block adds minutes and closes a «Бег или степпер»
 * day but is not counted as a separate workout.
 */
data class StepperFact(
    val start: Instant,
    val minutes: Double,
    val planFinished: Boolean = false,
    val knee: Int? = null,
    val hasPhoto: Boolean = false,
    val counted: Boolean = true,
    val standalone: Boolean = true,
    val avgPulse: Int? = null,
)

data class AchievementInput(
    val runs: List<RunFact>,
    val gym: List<GymFact>,
    val steppers: List<StepperFact>,
    val schedule: Map<DayOfWeek, DayPlan>,
    val zone: ZoneId,
    val now: Instant,
    /** Сколько блоков упражнений после бега сделано всего (все комплексы); у них нет времени — дата достижения «сейчас». */
    val postRunBlocks: Int = 0,
)

data class AchievementState(
    val id: String,
    val title: String,
    val description: String,
    val section: AchSection,
    val earned: Boolean,
    val earnedAt: Instant?,
    val current: Double? = null,
    val target: Double? = null,
)

private enum class Kind { RUN, GYM, STEPPER }

private data class W(
    val start: Instant,
    val date: LocalDate,
    val kind: Kind,
    val knee: Int?,
    val hasPhoto: Boolean,
    val pulse: Int? = null,
)

private fun weekStart(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

object Achievements {
    const val EARLY_HOUR = 9
    const val RETURN_DAYS = 10L
    const val HALF_KM = 21.1
    const val TONS_KG = 100_000.0
    const val STEPPER_MIN = 600.0
    const val EVEN_PULSE = 150

    /** Все достижения по id с названием, описанием и разделом (без данных — ничего не заработано). */
    val catalog: Map<String, AchievementState> by lazy {
        evaluate(AchievementInput(emptyList(), emptyList(), emptyList(), emptyMap(), ZoneId.of("UTC"), Instant.EPOCH))
            .associateBy { it.id }
    }

    fun evaluate(input: AchievementInput): List<AchievementState> {
        val z = input.zone
        val runs = input.runs.filter { it.counted }.sortedBy { it.start }
        val gym = input.gym.filter { it.counted }.sortedBy { it.start }
        val steppers = input.steppers.filter { it.counted }.sortedBy { it.start }
        fun StepperFact.w() = W(start, start.atZone(z).toLocalDate(), Kind.STEPPER, knee, hasPhoto, avgPulse)
        val all = (
            runs.map { W(it.start, it.start.atZone(z).toLocalDate(), Kind.RUN, it.knee, it.hasPhoto, it.avgPulse) } +
                gym.map { W(it.start, it.start.atZone(z).toLocalDate(), Kind.GYM, it.knee, it.hasPhoto, it.avgPulse) } +
                steppers.filter { it.standalone }.map { it.w() }
            ).sortedBy { it.start }
        // For closing planned days: also the stepper inside gym sessions (any cardio closes «Бег или степпер»).
        val days = (all + steppers.filter { !it.standalone }.map { it.w() }).sortedBy { it.start }

        val out = ArrayList<AchievementState>()
        fun add(
            id: String, title: String, desc: String, sec: AchSection,
            at: Instant?, cur: Double? = null, target: Double? = null,
        ) {
            val earned = at != null
            out += AchievementState(
                id, title, desc, sec, earned, at,
                cur?.let { if (earned) maxOf(it, target ?: it) else it }, target,
            )
        }

        // ---- Регулярность ----
        add("first_step", "Первый шаг", "Первая сохранённая тренировка", AchSection.REGULARITY,
            all.firstOrNull()?.start)

        val perfect = perfectWeeks(days, input.schedule)
        val plannedNow = plannedDays(input.schedule)
        val curWeek = weekStart(input.now.atZone(z).toLocalDate())
        val curClosed = plannedNow.count { dow ->
            closes(days, curWeek.with(TemporalAdjusters.nextOrSame(dow)), input.schedule.getValue(dow)) != null
        }
        add("week_perfect", "Неделя без пропусков", "Все запланированные дни недели закрыты тренировкой",
            AchSection.REGULARITY, perfect.values.minOrNull(),
            curClosed.toDouble(), plannedNow.size.toDouble().coerceAtLeast(1.0))

        val weeks = perfect.keys.toList()
        var streak = 0
        var bestWeekStreak = 0
        var monthAt: Instant? = null
        var twoMonthsAt: Instant? = null
        for (i in weeks.indices) {
            streak = if (i > 0 && weeks[i - 1].plusWeeks(1) == weeks[i]) streak + 1 else 1
            bestWeekStreak = maxOf(bestWeekStreak, streak)
            if (streak >= 4 && monthAt == null) monthAt = perfect.getValue(weeks[i])
            if (streak >= 8 && twoMonthsAt == null) twoMonthsAt = perfect.getValue(weeks[i])
        }
        add("month_rhythm", "Месяц в ритме", "4 недели подряд без пропусков", AchSection.REGULARITY,
            monthAt, bestWeekStreak.coerceAtMost(4).toDouble(), 4.0)
        add("two_months", "Два месяца в ритме", "8 недель подряд без пропусков", AchSection.REGULARITY,
            twoMonthsAt, bestWeekStreak.coerceAtMost(8).toDouble(), 8.0)
        add("post_run_10", "Комплекс после бега", "10 блоков упражнений после бега", AchSection.REGULARITY,
            if (input.postRunBlocks >= 10) input.now else null, input.postRunBlocks.coerceAtMost(10).toDouble(), 10.0)

        var fiveAt: Instant? = null
        var bestDays = 0
        all.groupBy { weekStart(it.date) }.forEach { (_, ws) ->
            val seen = HashSet<LocalDate>()
            for (w in ws) {
                if (seen.add(w.date) && seen.size == 5) {
                    val cur = fiveAt
                    if (cur == null || w.start < cur) fiveAt = w.start
                }
            }
            bestDays = maxOf(bestDays, seen.size)
        }
        add("five_of_seven", "5 из 7", "Тренировки в 5 разных днях за календарную неделю",
            AchSection.REGULARITY, fiveAt, bestDays.coerceAtMost(5).toDouble(), 5.0)

        var backAt: Instant? = null
        for (i in 1 until all.size) {
            // Не меньше 10 полных дней без тренировок между ними: разница дат больше 10.
            if (ChronoUnit.DAYS.between(all[i - 1].date, all[i].date) > RETURN_DAYS) {
                backAt = all[i].start
                break
            }
        }
        add("comeback", "Возвращение", "Тренировка после 10 и больше дней без тренировок", AchSection.REGULARITY, backAt)

        add("early_bird", "Ранняя пташка", "Тренировка, начатая до 9:00", AchSection.REGULARITY,
            all.firstOrNull { it.start.atZone(z).hour < EARLY_HOUR }?.start)

        // ---- Рекорды ----
        add("new_weight", "Новый вес", "Побит максимум веса в любом упражнении", AchSection.RECORDS,
            gym.firstOrNull { it.recordsCount >= 1 }?.start)
        add("hat_trick", "Хет-трик", "3 рекорда за одну тренировку зала", AchSection.RECORDS,
            gym.firstOrNull { it.recordsCount >= 3 }?.start)

        run {
            var prev: Int? = null
            var s = 0
            var best = 0
            var at: Instant? = null
            for (r in runs) {
                if (r.kind != RunKind.INTERVAL) continue
                val p = r.fastAvgPaceSecPerKm ?: continue
                val pv = prev
                s = if (pv != null && p < pv) s + 1 else 0
                prev = p
                best = maxOf(best, s)
                if (s >= 3 && at == null) at = r.start
            }
            add("faster", "Быстрее", "Средний темп ускорений лучше прошлой интервальной 3 раза подряд",
                AchSection.RECORDS, at, best.coerceAtMost(3).toDouble(), 3.0)
        }

        add("ten_km", "10 км", "Спокойный бег от 10 км с пульсом до 150", AchSection.RECORDS,
            runs.firstOrNull {
                it.kind == RunKind.EASY && it.km >= 10.0 && (it.avgPulse ?: Int.MAX_VALUE) <= EVEN_PULSE
            }?.start)
        add("interval_girl", "Все интервалы", "Интервалы 8 × 400/400 выполнены полностью", AchSection.RECORDS,
            runs.firstOrNull {
                it.kind == RunKind.INTERVAL && it.completed && it.intervalReps >= 8 && it.fastRepMeters >= 400 && it.recoverMeters >= 400
            }?.start)

        val full = gym.filter { it.completionPercent >= 100 }
        add("full_workout", "Полная тренировка", "100% выполнения тренировки зала 5 раз", AchSection.RECORDS,
            full.getOrNull(4)?.start, full.size.toDouble().coerceAtMost(5.0), 5.0)

        // ---- Объём ----
        val byMonth = runs.groupBy { YearMonth.from(it.start.atZone(z)) }.values
        add("km_month", "50 км за месяц", "50 км бега за календарный месяц", AchSection.VOLUME,
            crossing(byMonth, 50.0),
            byMonth.maxOfOrNull { g -> g.sumOf { it.km } }?.coerceAtMost(50.0) ?: 0.0, 50.0)
        val byWeek = runs.groupBy { weekStart(it.start.atZone(z).toLocalDate()) }.values
        add("half_marathon", "Полумарафон по кусочкам", "21,1 км бега за календарную неделю", AchSection.VOLUME,
            crossing(byWeek, HALF_KM),
            byWeek.maxOfOrNull { g -> g.sumOf { it.km } }?.coerceAtMost(HALF_KM) ?: 0.0, HALF_KM)

        run {
            var sum = 0.0
            var at: Instant? = null
            for (g in gym) {
                sum += g.tonnageKg
                if (sum >= TONS_KG && at == null) at = g.start
            }
            add("hundred_tons", "100 тонн", "Суммарно поднято 100 000 кг", AchSection.VOLUME,
                at, sum.coerceAtMost(TONS_KG), TONS_KG)
        }
        run {
            var sum = 0.0
            var at: Instant? = null
            for (s in steppers) {
                sum += s.minutes
                if (sum >= STEPPER_MIN && at == null) at = s.start
            }
            add("stepper_10h", "10 часов на степпере", "Суммарно 10 часов на степпере", AchSection.VOLUME,
                at, sum.coerceAtMost(STEPPER_MIN), STEPPER_MIN)
        }
        add("fifty_workouts", "50 тренировок", "50 тренировок любого типа", AchSection.VOLUME,
            all.getOrNull(49)?.start, all.size.toDouble().coerceAtMost(50.0), 50.0)

        // ---- Степпер и тело ----
        add("stepper_plan", "План степпера пройден", "Пройден весь 4-недельный план", AchSection.STEPPER_BODY,
            steppers.firstOrNull { it.planFinished }?.start)

        run {
            var s = 0
            var best = 0
            var at: Instant? = null
            for (r in runs) {
                if (r.kind != RunKind.EASY) continue
                s = if ((r.avgPulse ?: Int.MAX_VALUE) <= EVEN_PULSE) s + 1 else 0
                best = maxOf(best, s)
                if (s >= 5 && at == null) at = r.start
            }
            add("even_pulse", "Ровный пульс", "5 спокойных пробежек подряд с пульсом до 150",
                AchSection.STEPPER_BODY, at, best.coerceAtMost(5).toDouble(), 5.0)
        }

        run {
            var count = 0
            var startDate: LocalDate? = null
            var bestSpan = 0L
            var at: Instant? = null
            for (w in all) {
                val k = w.knee ?: continue
                if (k !in 0..2) {
                    count = 0
                    startDate = null
                    continue
                }
                val sd = startDate ?: w.date
                startDate = sd
                count++
                val span = ChronoUnit.DAYS.between(sd, w.date) + 1
                if (count >= 6) bestSpan = maxOf(bestSpan, span)
                if (count >= 6 && span >= 30 && at == null) at = w.start
            }
            add("no_pain", "Без боли", "30 дней подряд все тренировки с коленом 0–2 (минимум 6 тренировок)",
                AchSection.STEPPER_BODY, at, bestSpan.coerceAtMost(30).toDouble(), 30.0)
        }

        run {
            var s = 0
            var best = 0
            var at: Instant? = null
            for (g in gym) {
                s = if (g.stretchDone) s + 1 else 0
                best = maxOf(best, s)
                if (s >= 10 && at == null) at = g.start
            }
            add("stretch_master", "Растяжка-мастер", "Растяжка отмечена 10 тренировок зала подряд",
                AchSection.STEPPER_BODY, at, best.coerceAtMost(10).toDouble(), 10.0)
        }

        val photos = all.filter { it.hasPhoto }
        add("photo_report", "Фотоотчёт", "10 тренировок с фото", AchSection.STEPPER_BODY,
            photos.getOrNull(9)?.start, photos.size.toDouble().coerceAtMost(10.0), 10.0)
        add("first_photo", "Первый кадр", "Первое фото с тренировки", AchSection.STEPPER_BODY, photos.firstOrNull()?.start)

        run {
            fun streak(n: Int): Pair<Instant?, Int> {
                var s = 0
                var best = 0
                var at: Instant? = null
                for (w in all) {
                    s = if (w.pulse != null) s + 1 else 0
                    best = maxOf(best, s)
                    if (s >= n && at == null) at = w.start
                }
                return at to best
            }
            val (at5, best5) = streak(5)
            val (at20, best20) = streak(20)
            add("pulse_5", "Пульс под контролем", "Пульс внесён у 5 тренировок подряд", AchSection.STEPPER_BODY,
                at5, best5.coerceAtMost(5).toDouble(), 5.0)
            add("pulse_20", "Пульс — привычка", "Пульс внесён у 20 тренировок подряд", AchSection.STEPPER_BODY,
                at20, best20.coerceAtMost(20).toDouble(), 20.0)
        }

        run {
            fun week(f: StepperFact) = weekStart(f.start.atZone(z).toLocalDate())
            val weeksWith = steppers.map(::week).distinct().sorted()
            var s = 0
            var best = 0
            var at: Instant? = null
            for (i in weeksWith.indices) {
                s = if (i > 0 && weeksWith[i - 1].plusWeeks(1) == weeksWith[i]) s + 1 else 1
                best = maxOf(best, s)
                if (s >= 3 && at == null) at = steppers.filter { week(it) == weeksWith[i] }.minOf { it.start }
            }
            add("stepper_weeks", "Степпер три недели подряд", "Блок степпера в трёх календарных неделях подряд",
                AchSection.STEPPER_BODY, at, best.coerceAtMost(3).toDouble(), 3.0)
        }
        add("stepper_10_blocks", "10 блоков степпера", "Десять сделанных блоков степпера", AchSection.STEPPER_BODY,
            steppers.getOrNull(9)?.start, steppers.size.toDouble().coerceAtMost(10.0), 10.0)

        return out
    }

    private fun plannedDays(s: Map<DayOfWeek, DayPlan>) = s.filterValues { it != DayPlan.REST }.keys.toList()

    /** Moment the day was first closed by a fitting workout, else null. */
    private fun closes(all: List<W>, date: LocalDate, plan: DayPlan): Instant? =
        all.firstOrNull {
            it.date == date && when (plan) {
                DayPlan.GYM -> it.kind == Kind.GYM
                DayPlan.RUN -> it.kind == Kind.RUN
                DayPlan.RUN_OR_STEPPER -> it.kind == Kind.RUN || it.kind == Kind.STEPPER
                DayPlan.STEPPER -> it.kind == Kind.STEPPER
                DayPlan.REST -> false
            }
        }?.start

    private fun perfectWeeks(all: List<W>, schedule: Map<DayOfWeek, DayPlan>): Map<LocalDate, Instant> {
        val planned = plannedDays(schedule)
        if (planned.isEmpty()) return emptyMap()
        val res = sortedMapOf<LocalDate, Instant>()
        for (ws in all.map { weekStart(it.date) }.distinct()) {
            val times = planned.map { closes(all, ws.with(TemporalAdjusters.nextOrSame(it)), schedule.getValue(it)) }
            if (times.all { it != null }) res[ws] = times.maxOf { it!! }
        }
        return res
    }

    /** Earliest moment any group's running km sum reaches [target]. */
    private fun crossing(groups: Collection<List<RunFact>>, target: Double): Instant? =
        groups.mapNotNull { g ->
            var s = 0.0
            g.sortedBy { it.start }.firstOrNull { s += it.km; s >= target - 1e-9 }?.start
        }.minOrNull()
}
