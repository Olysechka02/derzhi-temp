package com.olesya.intervalrun.ui.plan

import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.PlanItem
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.lightPlan
import com.olesya.intervalrun.domain.plan.QueueItem

/** Пределы полей редактора. */
object PlanLimits {
    val REPS = 1..12
    val FAST_M = 100..1000
    val RECOVER_M = 100..1000
    val WARMUP_MIN = 0..20
    val COOLDOWN_MIN = 0..20
    val EASY_TENTHS = 10..210 // км × 10
    val LIGHT_MIN = 10..90
    const val METERS_STEP = 100
    const val LIGHT_STEP = 5
}

fun Int.stepped(delta: Int, range: IntRange): Int = (this + delta).coerceIn(range)

/** Редактируемые поля тренировки. Дистанция бега — в десятых долях километра, чтобы не копить ошибку double. */
data class PlanDraft(
    val type: WorkoutType,
    val reps: Int = 4,
    val fastM: Int = 400,
    val recoverM: Int = 400,
    val warmupMin: Int = 10,
    val cooldownMin: Int = 5,
    val easyTenths: Int = 60,
    val lightMin: Int = 30,
    val exercises: ExerciseSet? = null,
    val note: String? = null,
)

private fun WorkoutPlan.minutesOf(kind: BlockKind): Int {
    val b = items.filterIsInstance<PlanItem.Block>().firstOrNull { it.kind == kind }
    return ((b?.amount as? Amount.Seconds)?.s ?: 0) / 60
}

fun WorkoutPlan.toDraft(): PlanDraft = PlanDraft(
    type = type,
    reps = (intervalReps ?: 4).coerceIn(PlanLimits.REPS),
    fastM = (fastMeters ?: 400).coerceIn(PlanLimits.FAST_M),
    recoverM = (recoverMeters ?: 400).coerceIn(PlanLimits.RECOVER_M),
    warmupMin = minutesOf(BlockKind.WARMUP).coerceIn(PlanLimits.WARMUP_MIN),
    cooldownMin = minutesOf(BlockKind.COOLDOWN).coerceIn(PlanLimits.COOLDOWN_MIN),
    easyTenths = Math.round((easyTargetKm ?: 6.0) * 10).toInt().coerceIn(PlanLimits.EASY_TENTHS),
    lightMin = (((items.firstOrNull() as? PlanItem.Block)?.amount as? Amount.Seconds)?.s?.div(60) ?: 30)
        .coerceIn(PlanLimits.LIGHT_MIN),
    exercises = exercises,
    note = note,
)

/** Собирает план из полей; поля-подсказки (reps/fast/recover/easyTargetKm) согласованы с блоками. */
fun PlanDraft.toPlan(): WorkoutPlan = when (type) {
    WorkoutType.INTERVAL -> {
        val base = intervalPlan(reps, fastM, recoverM)
        val repeat = base.items.filterIsInstance<PlanItem.Repeat>().single()
        val items = buildList<PlanItem> {
            if (warmupMin > 0) add(PlanItem.Block(BlockKind.WARMUP, Amount.Seconds(warmupMin * 60)))
            add(repeat)
            if (cooldownMin > 0) add(PlanItem.Block(BlockKind.COOLDOWN, Amount.Seconds(cooldownMin * 60)))
        }
        base.copy(items = items, exercises = exercises, note = note ?: base.note)
    }
    WorkoutType.EASY -> easyPlan(easyTenths / 10.0).copy(exercises = exercises, note = note)
    WorkoutType.LIGHT -> lightPlan().copy(
        items = listOf(PlanItem.Block(BlockKind.EASY, Amount.Seconds(lightMin * 60))),
        exercises = exercises,
        note = note,
    )
    WorkoutType.FREE -> error("Свободный бег не редактируется")
}

/** План по умолчанию для нового элемента выбранного типа. */
fun defaultPlan(type: WorkoutType): WorkoutPlan = when (type) {
    WorkoutType.INTERVAL -> intervalPlan(4, 400, 400)
    WorkoutType.EASY -> easyPlan(6.0)
    WorkoutType.LIGHT -> lightPlan()
    WorkoutType.FREE -> error("Свободный бег не добавляется в план")
}

/** Сохранённая правка: план заменён, элемент помечен как ручной. */
fun applyEdit(item: QueueItem, plan: WorkoutPlan): QueueItem = item.copy(plan = plan, manual = true)

/** Новый элемент вставляется после последнего невыполненного (или в конец, если все выполнены). */
fun insertAfterId(items: List<QueueItem>): Long? =
    (items.lastOrNull { it.doneWorkoutId == null } ?: items.lastOrNull())?.id
