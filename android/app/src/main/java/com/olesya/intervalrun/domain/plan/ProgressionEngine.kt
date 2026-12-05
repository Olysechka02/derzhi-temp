package com.olesya.intervalrun.domain.plan

import com.olesya.intervalrun.domain.model.StarterQueue
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.lightPlan
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.domain.start.Level
import com.olesya.intervalrun.domain.start.RunWalk
import com.olesya.intervalrun.domain.start.runStart
import kotlin.math.max
import kotlin.math.min

/** Элемент очереди. doneWorkoutId != null — выполнен; выполненные и manual движок не трогает. */
data class QueueItem(val id: Long, val plan: WorkoutPlan, val manual: Boolean, val doneWorkoutId: Long?)

object ProgressionEngine {
    const val EASY_CAP_KM = 10.0
    private const val EASY_MIN_KM = 4.0
    private const val EASY_STEP_KM = 0.4
    private const val EASY_DROP_KM = 0.7
    private const val EASY_PULSE_LIMIT = 150

    private const val KNEE_OK = 2
    private const val KNEE_BAD = 5

    /** Сколько занятий бега с ходьбой держится впереди в очереди. */
    private const val RW_AHEAD = 3

    /**
     * Возвращает новую очередь: выполненные и manual не трогаются, автопредложения пересчитываются
     * на месте (id и позиция сохраняются), в хвосте ≥2 невыполненных INTERVAL и ≥2 EASY;
     * LIGHT вставляется после каждого добавленного EASY.
     */
    fun rebuild(queue: List<QueueItem>, history: List<DoneWorkout>, newId: () -> Long, runsPerWeek: Int? = null): List<QueueItem> {
        val walker = Walker(history)
        val out = ArrayList<QueueItem>(queue.size + 6)
        for (item in queue) {
            when {
                item.doneWorkoutId != null -> out += item
                // Своё и стартовое занятие выбранного уровня (4 км, 6 × 200 м) — как есть, пока не выполнено.
                item.manual || item.plan.fixed -> out += item.also { walker.observe(it.plan) }
                item.plan.type == WorkoutType.FREE -> out += item
                // Бег с ходьбой: номер занятия — по истории; после 24-го лишние ячейки убираются.
                item.plan.runWalkSession != null -> walker.nextRunWalk()?.let { k ->
                    val plan = RunWalk.session(k).also(walker::observe)
                    out += if (plan == item.plan) item else item.copy(plan = plan)
                }
                else -> {
                    val plan = walker.suggest(item.plan.type)
                    out += if (plan == item.plan) item else item.copy(plan = plan)
                }
            }
        }

        // Программа бега с ходьбой идёт: впереди всегда три занятия, пока не дойдёт до 24-го.
        var rwPending = out.count { it.doneWorkoutId == null && it.plan.runWalkSession != null }
        if (rwPending > 0 || queue.any { it.plan.runWalkSession != null } || history.any { it.plan?.runWalkSession != null }) {
            while (rwPending < RW_AHEAD) {
                val k = walker.nextRunWalk() ?: break
                out += QueueItem(newId(), RunWalk.session(k).also(walker::observe), manual = false, doneWorkoutId = null)
                rwPending++
            }
            // Пока программа идёт, интервалы и спокойный бег не добавляем: она ведёт сама.
            if (rwPending > 0) return out
            // Программа закончена, обычных занятий в очереди ещё не было — продолжаем как средний уровень.
            if (out.none { it.plan.type == WorkoutType.INTERVAL || (it.plan.type == WorkoutType.EASY && it.plan.runWalkSession == null) }) {
                runStart(Level.INTERMEDIATE, runsPerWeek ?: 3).forEach { p ->
                    out += QueueItem(newId(), p.also(walker::observe), manual = false, doneWorkoutId = null)
                }
            }
        }

        // Очередь, собранная выбором «сколько раз в неделю» (runStart): недели продолжаются в том же составе.
        if (runsPerWeek != null) return fillWeeks(out, walker, runsPerWeek.coerceIn(2, 4), newId)

        val pending = out.filter { it.doneWorkoutId == null }
        var intervals = pending.count { it.plan.type == WorkoutType.INTERVAL }
        var easies = pending.count { it.plan.type == WorkoutType.EASY }
        val lastMain = out.lastOrNull { it.plan.type == WorkoutType.INTERVAL || it.plan.type == WorkoutType.EASY }
        var nextType = if (lastMain?.plan?.type == WorkoutType.INTERVAL) WorkoutType.EASY else WorkoutType.INTERVAL
        while (intervals < 2 || easies < 2) {
            out += QueueItem(newId(), walker.suggest(nextType), manual = false, doneWorkoutId = null)
            if (nextType == WorkoutType.EASY) {
                out += QueueItem(newId(), lightPlan(), manual = false, doneWorkoutId = null)
                easies++
                nextType = WorkoutType.INTERVAL
            } else {
                intervals++
                nextType = WorkoutType.EASY
            }
        }
        return out
    }

    /**
     * Состав недели при выборе «N пробежек в неделю»: 2 — спокойный + интервальная; 3 — спокойный, интервальная,
     * спокойный; 4 — то же и лёгкая (необязательная, как обычно) после недели. Следующий бег в очереди определяется
     * по двум последним: после интервальной — спокойный; после спокойного — интервальная, если до неё был спокойный
     * (или не было ничего), и спокойный новой недели, если до него стояла интервальная (третий бег недели).
     * Впереди держатся две недели.
     */
    private fun fillWeeks(out: ArrayList<QueueItem>, walker: Walker, runs: Int, newId: () -> Long): List<QueueItem> {
        fun isMain(i: QueueItem) = i.plan.runWalkSession == null && (i.plan.type == WorkoutType.EASY || i.plan.type == WorkoutType.INTERVAL)
        val perWeek = if (runs == 2) 2 else 3
        var pending = out.count { it.doneWorkoutId == null && isMain(it) }
        val mains = out.filter(::isMain).map { it.plan.type }.toMutableList()
        while (pending < perWeek * 2) {
            val last = mains.lastOrNull()
            val prev = mains.getOrNull(mains.size - 2)
            val next = when {
                last == null -> WorkoutType.EASY
                last == WorkoutType.INTERVAL -> WorkoutType.EASY
                runs >= 3 && prev == WorkoutType.INTERVAL -> WorkoutType.EASY
                else -> WorkoutType.INTERVAL
            }
            out += QueueItem(newId(), walker.suggest(next), manual = false, doneWorkoutId = null)
            mains += next
            pending++
            // Четвёртый бег недели — лёгкая: после третьего (спокойного, перед которым была интервальная).
            if (runs == 4 && next == WorkoutType.EASY && last == WorkoutType.INTERVAL) {
                out += QueueItem(newId(), lightPlan(), manual = false, doneWorkoutId = null)
            }
        }
        return out
    }

    fun nextEasyKm(baseKm: Double, knee: Int, pulseAvg: Int?): Double {
        val next = when {
            // Снижение никогда не превращается в рост, если база уже ниже 4,0.
            knee >= KNEE_BAD -> min(baseKm, max(EASY_MIN_KM, baseKm - EASY_DROP_KM))
            knee <= KNEE_OK && (pulseAvg == null || pulseAvg < EASY_PULSE_LIMIT) -> baseKm + EASY_STEP_KM
            else -> baseKm
        }
        return roundKm(min(EASY_CAP_KM, next))
    }

    /** max knee по всем типам с последней тренировки этого типа (включая её); без неё — по всей истории. */
    fun kneeFor(type: WorkoutType, history: List<DoneWorkout>): Int {
        val since = history.filter { it.type == type }.maxOfOrNull { it.startedAtMs }
        return history
            .filter { since == null || it.startedAtMs >= since }
            .maxOfOrNull { it.knee ?: 0 } ?: 0
    }

    private fun roundKm(x: Double) = Math.round(x * 10) / 10.0

    private fun starter(type: WorkoutType): WorkoutPlan = StarterQueue.initial().first { it.type == type }

    /**
     * Проход по очереди: помнит последнее невыполненное предложение каждого типа. Интервальные — занятия
     * [IntervalPlan]: первое невыполненное — по решению после последнего выполненного занятия
     * ([IntervalPlan.decide]); каждое следующее невыполненное — +1 (как будто предыдущее пройдено).
     */
    private class Walker(private val history: List<DoneWorkout>) {
        private var pendingEasyKm: Double? = null
        private var pendingSession: Int? = null
        private var pendingRunWalk: Int? = null

        /** Последняя выполненная тренировка типа; бег с ходьбой в спокойный бег не входит (у него своя программа). */
        private fun latestDone(type: WorkoutType) =
            history.filter { it.type == type && it.plan?.runWalkSession == null }.maxByOrNull { it.startedAtMs }

        /** Номер следующего занятия бега с ходьбой; null — программа закончена. */
        fun nextRunWalk(): Int? {
            val next = pendingRunWalk?.let { it + 1 } ?: run {
                val last = history.filter { it.plan?.runWalkSession != null }.maxByOrNull { it.startedAtMs }
                    ?: return@run 1
                val k = last.plan?.runWalkSession ?: 1
                if (last.counted) k + 1 else k
            }
            return next.takeIf { it <= RunWalk.SESSIONS }
        }

        /** Невыполненный элемент считается будущей засчитанной тренировкой (колено 0, пульс null). */
        fun observe(plan: WorkoutPlan) {
            when (plan.type) {
                WorkoutType.EASY -> {
                    plan.easyTargetKm?.let { pendingEasyKm = it }
                    plan.runWalkSession?.let { pendingRunWalk = it }
                }
                WorkoutType.INTERVAL -> plan.intervalSession?.let { pendingSession = it }
                else -> Unit
            }
        }

        fun suggest(type: WorkoutType): WorkoutPlan = when (type) {
            WorkoutType.EASY -> suggestEasy().also { observe(it) }
            WorkoutType.INTERVAL -> suggestInterval().also { observe(it) }
            else -> lightPlan()
        }

        private fun suggestEasy(): WorkoutPlan {
            pendingEasyKm?.let { return easyPlan(nextEasyKm(it, 0, null)) }
            val last = latestDone(WorkoutType.EASY)
            val km = last?.plan?.easyTargetKm ?: return starter(WorkoutType.EASY)
            val knee = kneeFor(WorkoutType.EASY, history)
            // Незасчитанная повторяется, но боль в колене (≥5) всё равно снижает объём.
            if (!last.counted) return if (knee >= KNEE_BAD) easyPlan(nextEasyKm(km, knee, null)) else last.plan
            return easyPlan(nextEasyKm(km, knee, last.pulseAvg))
        }

        private fun suggestInterval(): WorkoutPlan {
            pendingSession?.let { return IntervalPlan.session(it + 1) }
            // Последнее занятие плана; старые «N × 400/400», лесенка правок 4 и ручные не в счёт.
            val last = history
                .filter { it.type == WorkoutType.INTERVAL && it.plan?.intervalSession != null }
                .maxByOrNull { it.startedAtMs }
                ?: return IntervalPlan.session(1)
            return IntervalPlan.session(IntervalPlan.decide(last, history)?.next ?: 1)
        }
    }
}
