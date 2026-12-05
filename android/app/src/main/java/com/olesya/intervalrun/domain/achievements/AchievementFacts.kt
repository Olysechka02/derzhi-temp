package com.olesya.intervalrun.domain.achievements

import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ExerciseKind
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.domain.gym.SessionPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperBlock
import com.olesya.intervalrun.domain.gym.stepper.StepperPlan
import com.olesya.intervalrun.domain.gym.stepper.MAX_BASE_LEVEL
import com.olesya.intervalrun.domain.gym.stepper.MAX_INTERVALS
import com.olesya.intervalrun.domain.gym.stepper.MAX_PEAK
import com.olesya.intervalrun.domain.gym.stepper.MAX_STEADY
import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.isSpeed
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.domain.result.fastStats
import java.time.Instant

/** Сохранённые записи базы → факты для [Achievements.evaluate] (без android). */
object AchievementFacts {
    /** Ускорение «пройдено полностью» — с запасом в 1 м на округление GPS. */
    private const val FULL_REP_SLACK_M = 1.0

    /**
     * Сохранённая пробежка из истории. Незасчитанная (<80%), но сохранённая — тоже тренировка (она в истории),
     * поэтому counted = true; черновики и удалённые сюда не попадают.
     */
    fun run(w: DoneWorkout): RunFact {
        val kind = when (w.type) {
            WorkoutType.INTERVAL -> RunKind.INTERVAL
            WorkoutType.EASY -> RunKind.EASY
            else -> RunKind.OTHER
        }
        val plan = w.plan
        // Ускорения 80 % и 100 % (план интервалов правок 5) — оба должны быть пройдены полностью.
        val plannedFast = plan?.segments()?.filter { it.kind.isSpeed }.orEmpty()
        val fullFast = w.results.count { r ->
            r.segment.kind.isSpeed && when (val a = r.segment.amount) {
                is Amount.Meters -> r.meters >= a.m - FULL_REP_SLACK_M
                is Amount.Seconds -> r.seconds >= a.s
            }
        }
        return RunFact(
            start = Instant.ofEpochMilli(w.startedAtMs),
            kind = kind,
            km = w.meters / 1000.0,
            fastAvgPaceSecPerKm = if (kind == RunKind.INTERVAL) fastStats(w.results)?.avgPaceSecPerKm else null,
            avgPulse = w.pulseAvg,
            knee = w.knee,
            counted = true,
            completed = kind == RunKind.INTERVAL && plannedFast.isNotEmpty() && fullFast >= plannedFast.size,
            hasPhoto = w.photoUri != null,
            intervalReps = plan?.intervalReps ?: plannedFast.size,
            fastRepMeters = plan?.fastMeters ?: 0,
            recoverMeters = plan?.recoverMeters ?: 0,
        )
    }

    /** Сохранённая тренировка зала с подходами. */
    data class GymSessionData(
        val startedAtMs: Long,
        val plan: SessionPlan,
        val sets: List<GymSet>,
        val stretchDone: Boolean,
        val hasPhoto: Boolean,
        val avgPulse: Int? = null,
    )

    /**
     * Тренировки зала по времени: процент, поднятый вес и число рекордов против всех прежних (как на итоге:
     * максимум веса в упражнении с весом больше прежнего; впервые сделанное — не рекорд).
     */
    fun gym(sessions: List<GymSessionData>, catalog: (String) -> CatalogExercise?): List<GymFact> {
        val best = HashMap<String, Double>()
        return sessions.sortedBy { it.startedAtMs }.map { s ->
            val maxToday = s.sets
                .filter { catalog(it.exerciseId)?.kind == ExerciseKind.WEIGHTED && it.weight != null }
                .groupBy { it.exerciseId }
                .mapValues { (_, list) -> list.maxOf { it.weight!! } }
            val records = maxToday.count { (id, w) -> best[id]?.let { w > it + 1e-9 } == true }
            maxToday.forEach { (id, w) -> best[id] = maxOf(best[id] ?: w, w) }
            GymFact(
                start = Instant.ofEpochMilli(s.startedAtMs),
                completionPercent = GymRules.percent(GymRules.completion(s.plan, s.sets)),
                recordsCount = records,
                tonnageKg = GymRules.volumeKg(s.sets, catalog),
                stretchDone = s.stretchDone,
                hasPhoto = s.hasPhoto,
                avgPulse = s.avgPulse,
            )
        }
    }

    /** Планы недель для любого базового уровня: достижения не зависят от того, на каком уровне сопротивления она идёт. */
    private val WEEK_PLANS: Set<StepperPlan> = buildSet {
        for (b in 1..MAX_BASE_LEVEL) for (w in 0 until StepperPlan.WEEKS) add(StepperPlan.forWeek(w, b))
    }
    private val WEEK4_PLANS: Set<StepperPlan> = (1..MAX_BASE_LEVEL).map { StepperPlan.forWeek(StepperPlan.WEEKS - 1, it) }.toSet()

    /** Планы авто-прогрессии после цикла: все сочетания уровней и числа пиков, кроме самой недели 4. */
    private val POST_PLANS: Set<StepperPlan> = buildSet {
        for (b in 1..MAX_BASE_LEVEL) for (s in 7..MAX_STEADY) for (p in 9..MAX_PEAK) for (n in 8..MAX_INTERVALS) {
            add(StepperPlan.postCycle(s, p, n, b))
        }
        removeAll(WEEK4_PLANS)
    }

    /**
     * Сделанные блоки степпера (пропуски отбрасываются). «План пройден» — у блока, после которого она вышла
     * в «после плана»: последний блок перед первым блоком не из 4 недель; если такого ещё нет, а прогрессия
     * уже после плана ([progress]), — последний блок.
     */
    fun steppers(
        blocks: List<StepperBlock>,
        progress: StepperProgress,
        /** Время старта блоков, у которых есть фото. */
        photoStarts: Set<Long> = emptySet(),
    ): List<StepperFact> {
        val done = blocks.filter { !it.skipped }.sortedWith(compareBy({ it.startedAtMs }, { it.id }))
        // Своя программа (правки 6) — не шаг плана: её блоки в поиске «кто прошёл план» не участвуют.
        val auto = done.indices.filter { done[it].plan in WEEK_PLANS || done[it].plan in POST_PLANS }
        val firstPost = auto.indexOfFirst { done[it].plan in POST_PLANS }
        // Сама прогрессия выходит «после плана» только с недели 4: блок перед выходом должен быть её блоком.
        // Неделя, поставленная руками на второй неделе, план пройденным не делает.
        fun week4(i: Int) = done[i].plan in WEEK4_PLANS
        val candidate = when {
            firstPost > 0 -> auto[firstPost - 1]
            // Первый же блок уже после плана — кто его прошёл, не видно: не выдаём.
            firstPost == 0 -> -1
            progress.manual == null && progress.weekIndex >= StepperPlan.WEEKS -> auto.lastOrNull() ?: -1
            else -> -1
        }
        val finisher = if (candidate >= 0 && week4(candidate)) candidate else -1
        return done.mapIndexed { i, b ->
            StepperFact(
                start = Instant.ofEpochMilli(b.startedAtMs),
                minutes = b.actualSeconds / 60.0,
                planFinished = i == finisher,
                // Правки 7: степпер — отдельная активность, и старые блоки из тренировок зала считаются отдельными тренировками.
                standalone = true,
                hasPhoto = b.startedAtMs in photoStarts,
                avgPulse = b.avgPulse,
            )
        }
    }
}
