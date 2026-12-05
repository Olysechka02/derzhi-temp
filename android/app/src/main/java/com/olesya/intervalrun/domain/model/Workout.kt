package com.olesya.intervalrun.domain.model

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
enum class WorkoutType { INTERVAL, EASY, LIGHT, FREE }

@Serializable
enum class BlockKind {
    WARMUP, EASY,
    /** Ускорение 80 % (в старых планах — просто «Ускорение»). */
    FAST,
    WALK, COOLDOWN,
    /** Ускорение 100 % — в полную силу (план интервалов из её старого приложения, правки 5). */
    SPRINT,
}

/** Ускорение любой силы: 80 % ([BlockKind.FAST]) или 100 % ([BlockKind.SPRINT]). */
val BlockKind.isSpeed: Boolean get() = this == BlockKind.FAST || this == BlockKind.SPRINT

@Serializable
enum class ExerciseSet { STRENGTH, KNEE }

@Serializable
sealed interface Amount {
    @Serializable
    data class Meters(val m: Int) : Amount

    @Serializable
    data class Seconds(val s: Int) : Amount
}

@Serializable
sealed interface PlanItem {
    @Serializable
    data class Block(val kind: BlockKind, val amount: Amount) : PlanItem

    @Serializable
    data class Repeat(val times: Int, val items: List<Block>) : PlanItem
}

@Serializable
data class WorkoutPlan(
    val type: WorkoutType,
    val items: List<PlanItem>,
    val exercises: ExerciseSet?,
    val easyTargetKm: Double? = null,
    val intervalReps: Int? = null,
    val fastMeters: Int? = null,
    val recoverMeters: Int? = null,
    val note: String? = null,
    /** Ускорение / восстановление по времени (лесенка интервалов с 30-секундных ускорений). */
    val fastSeconds: Int? = null,
    val recoverSeconds: Int? = null,
    /**
     * Номер занятия плана интервалов (IntervalPlan, с 1 = «Неделя 1 · День 1»; в её старом приложении это была «Неделя 6»);
     * null — план вне него (старые «N × 400/400», лесенка правок 4, ручные). Поле «intervalStage» лесенки
     * из старых JSON просто игнорируется (ignoreUnknownKeys).
     */
    val intervalSession: Int? = null,
    /**
     * Номер занятия бега с ходьбой для начального уровня (1..24, `RunWalk`); null — обычный план. Такое занятие —
     * [WorkoutType.EASY] без километража: движок очереди сам ведёт его по номеру (засчитано — следующее, нет — то же).
     */
    val runWalkSession: Int? = null,
    /**
     * Стартовое занятие выбранного уровня (спокойный бег 4 км, интервалы 6 × 200 м): движок очереди его не
     * пересчитывает, пока оно не выполнено; дальше всё идёт по обычной прогрессии.
     */
    val fixed: Boolean = false,
)

/** Название типа занятия: у бега с ходьбой — своё, у остальных по типу. */
fun WorkoutPlan.typeTitle(): String =
    if (runWalkSession != null) "Бег с ходьбой" else when (type) {
        WorkoutType.INTERVAL -> "Интервалы"
        WorkoutType.EASY -> "Спокойный бег"
        WorkoutType.LIGHT -> "Лёгкая"
        WorkoutType.FREE -> "Без плана"
    }

data class Segment(
    val index: Int,
    val kind: BlockKind,
    val amount: Amount,
    val repIndex: Int?,
    val repTotal: Int?,
)

fun WorkoutPlan.segments(): List<Segment> {
    val out = mutableListOf<Segment>()
    for (item in items) {
        when (item) {
            is PlanItem.Block -> out += Segment(out.size, item.kind, item.amount, null, null)
            is PlanItem.Repeat -> for (rep in 1..item.times) {
                for (b in item.items) {
                    out += Segment(out.size, b.kind, b.amount, rep, item.times)
                }
            }
        }
    }
    return out
}

fun WorkoutPlan.estimatedMinutes(easyPaceSecPerKm: Int = 450, fastPaceSecPerKm: Int = 330): Int {
    val seconds = segments().sumOf { seg ->
        when (val a = seg.amount) {
            is Amount.Seconds -> a.s.toDouble()
            is Amount.Meters -> {
                val pace = if (seg.kind.isSpeed) fastPaceSecPerKm else easyPaceSecPerKm
                a.m / 1000.0 * pace
            }
        }
    }
    return (seconds / 60.0).roundToInt()
}

fun WorkoutPlan.shortLabel(): String {
    intervalSession?.let { return com.olesya.intervalrun.domain.plan.IntervalPlan.weekDayLabel(it) }
    runWalkSession?.let { return com.olesya.intervalrun.domain.start.RunWalk.label(it) }
    val reps = intervalReps
    val fast = fastMeters
    val recover = recoverMeters
    if (type == WorkoutType.INTERVAL && reps != null && fast != null && recover != null) {
        return "$reps × $fast/$recover"
    }
    val fastS = fastSeconds
    val recoverS = recoverSeconds
    if (type == WorkoutType.INTERVAL && reps != null && fastS != null && recoverS != null) {
        return "$reps × $fastS с/$recoverS с"
    }
    easyTargetKm?.let { km ->
        val text = if (km % 1.0 == 0.0) km.toInt().toString() else km.toString().replace('.', ',')
        return "$text км"
    }
    return "${estimatedMinutes()} мин"
}

internal const val INTERVAL_NOTE = "Ускорение — не спринт, примерно 80% усилия"

fun intervalPlan(reps: Int, fastM: Int, recoverM: Int): WorkoutPlan = WorkoutPlan(
    type = WorkoutType.INTERVAL,
    items = listOf(
        PlanItem.Block(BlockKind.WARMUP, Amount.Seconds(600)),
        PlanItem.Repeat(
            reps,
            listOf(
                PlanItem.Block(BlockKind.FAST, Amount.Meters(fastM)),
                PlanItem.Block(BlockKind.EASY, Amount.Meters(recoverM)),
            ),
        ),
        PlanItem.Block(BlockKind.COOLDOWN, Amount.Seconds(300)),
    ),
    exercises = ExerciseSet.STRENGTH,
    intervalReps = reps,
    fastMeters = fastM,
    recoverMeters = recoverM,
    note = INTERVAL_NOTE,
)

fun easyPlan(km: Double): WorkoutPlan = WorkoutPlan(
    type = WorkoutType.EASY,
    items = listOf(PlanItem.Block(BlockKind.EASY, Amount.Meters((km * 1000).roundToInt()))),
    exercises = ExerciseSet.KNEE,
    easyTargetKm = km,
)

fun lightPlan(): WorkoutPlan = WorkoutPlan(
    type = WorkoutType.LIGHT,
    items = listOf(PlanItem.Block(BlockKind.EASY, Amount.Seconds(1800))),
    exercises = null,
)
