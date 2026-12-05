package com.olesya.intervalrun.domain.start

import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.PlanItem
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.lightPlan
import com.olesya.intervalrun.domain.plan.IntervalPlan

/**
 * Бег с ходьбой для начального уровня: 8 недель по 3 занятия, от «1 мин бега, 2 мин ходьбы × 8» до 30 минут бега
 * подряд. Каждое занятие — 5 мин ходьбы, основная часть, 5 мин ходьбы (как у плана интервалов).
 *
 * Правило: занятие выполнено (бега пройдено не меньше 50 % от плана, см. `isCounted`) — следующее; не выполнено —
 * то же ещё раз. Колено и пульс здесь не учитываются: это знакомство с бегом, а не прогрессия.
 * После 24-го занятия очередь продолжается как у среднего уровня (`runStart(Level.INTERMEDIATE)`).
 */
object RunWalk {
    const val WEEKS = 8
    const val PER_WEEK = 3
    const val SESSIONS = WEEKS * PER_WEEK
    const val WALK_SEC = 300

    /** Неделя программы: минуты бега и ходьбы в повторе и число повторов; неделя 8 — один бег на 30 минут. */
    private data class Week(val runMin: Int, val walkMin: Int, val reps: Int)

    private val WEEK_TABLE = listOf(
        Week(1, 2, 8),
        Week(2, 2, 6),
        Week(3, 2, 5),
        Week(5, 2, 4),
        Week(8, 2, 3),
        Week(12, 2, 2),
        Week(15, 2, 2),
        Week(30, 0, 1),
    )

    fun weekOf(n: Int): Int = (n.coerceIn(1, SESSIONS) - 1) / PER_WEEK + 1
    fun dayOf(n: Int): Int = (n.coerceIn(1, SESSIONS) - 1) % PER_WEEK + 1

    fun label(n: Int): String = "Бег с ходьбой · Неделя ${weekOf(n)} · День ${dayOf(n)}"

    /** Занятие [n] (1..[SESSIONS]; вне границ — ближайшее). */
    fun session(n: Int): WorkoutPlan {
        val k = n.coerceIn(1, SESSIONS)
        val w = WEEK_TABLE[weekOf(k) - 1]
        fun sec(min: Int) = Amount.Seconds(min * 60)
        val main: List<PlanItem> = if (w.walkMin == 0) {
            listOf(PlanItem.Block(BlockKind.EASY, sec(w.runMin)))
        } else {
            listOf(
                PlanItem.Repeat(
                    w.reps,
                    listOf(PlanItem.Block(BlockKind.EASY, sec(w.runMin)), PlanItem.Block(BlockKind.WALK, sec(w.walkMin))),
                ),
            )
        }
        return WorkoutPlan(
            type = WorkoutType.EASY,
            items = listOf(PlanItem.Block(BlockKind.WALK, Amount.Seconds(WALK_SEC))) + main +
                PlanItem.Block(BlockKind.WALK, Amount.Seconds(WALK_SEC)),
            exercises = ExerciseSet.KNEE,
            note = if (w.walkMin == 0) NOTE_LAST else NOTE,
            runWalkSession = k,
        )
    }

    /** Минут бега в занятии (без ходьбы). */
    fun runMinutes(n: Int): Int = WEEK_TABLE[weekOf(n) - 1].let { it.runMin * it.reps }

    const val NOTE = "Бежим в таком темпе, чтобы можно было говорить. Ходьба — отдых, не пропускай её."
    const val NOTE_LAST = "30 минут бега подряд в разговорном темпе. Если тяжело — замедлись, но не переходи на шаг."
}

/** Спокойный бег 4 км среднего уровня: старт дальше обычная прогрессия километража. */
private fun intermediateEasy(): WorkoutPlan = easyPlan(4.0).copy(fixed = true)

/** Интервалы 6 × 200 м среднего уровня: ходьба 5 мин, 6 × (200 м быстро, 200 м спокойно), ходьба 5 мин. */
private fun intermediateIntervals(): WorkoutPlan = WorkoutPlan(
    type = WorkoutType.INTERVAL,
    items = listOf(
        PlanItem.Block(BlockKind.WALK, Amount.Seconds(IntervalPlan.WALK_SEC)),
        PlanItem.Repeat(6, listOf(PlanItem.Block(BlockKind.FAST, Amount.Meters(200)), PlanItem.Block(BlockKind.EASY, Amount.Meters(200)))),
        PlanItem.Block(BlockKind.WALK, Amount.Seconds(IntervalPlan.WALK_SEC)),
    ),
    exercises = ExerciseSet.STRENGTH,
    intervalReps = 6,
    fastMeters = 200,
    recoverMeters = 200,
    note = IntervalPlan.NOTE,
    fixed = true,
)

/**
 * Первые занятия бега выбранного уровня (то, что кладётся в очередь на пустой базе), неделя в составе [runsPerWeek]
 * (2, 3 или 4; по умолчанию 3) — «спокойный + интервальная» / «спокойный, интервальная, спокойный» / то же и
 * лёгкая (необязательная, как сейчас). Все занятия недели, кроме лёгкой, обязательные. Дальше движок очереди
 * держит ту же композицию (`ProgressionEngine.rebuild` с тем же [runsPerWeek]).
 * Средний: спокойный 4 км и интервалы 6 × 200 м, дальше обычная прогрессия. Продвинутый: нынешний старт Олеси
 * (интервалы — занятие 1 плана, спокойный 6 км), но в составе недели; сама её очередь из `StarterQueue.initial()`
 * остаётся прежней. Начальный — три первых занятия бега с ходьбой при любом [runsPerWeek] (остальные движок
 * добавляет сам, а после 24-го занятия продолжает как средний уровень).
 */
fun runStart(level: Level, runsPerWeek: Int = 3): List<WorkoutPlan> {
    val runs = runsPerWeek.coerceIn(2, 4)
    fun week(easy: WorkoutPlan, intervals: WorkoutPlan, secondEasy: WorkoutPlan): List<WorkoutPlan> = buildList {
        add(easy)
        add(intervals)
        if (runs >= 3) add(secondEasy)
        if (runs == 4) add(lightPlan())
    }
    return when (level) {
        Level.ADVANCED -> week(easyPlan(6.0), IntervalPlan.session(1), easyPlan(6.4))
        Level.INTERMEDIATE -> week(intermediateEasy(), intermediateIntervals(), easyPlan(4.4))
        Level.BEGINNER -> (1..RunWalk.PER_WEEK).map(RunWalk::session)
    }
}
