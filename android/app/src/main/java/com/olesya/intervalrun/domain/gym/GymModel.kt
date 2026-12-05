package com.olesya.intervalrun.domain.gym

import kotlinx.serialization.Serializable

/** Как считается упражнение: вес × повторы, только повторы, или время. */
enum class ExerciseKind { WEIGHTED, BODYWEIGHT, TIMED }

/** Группа мышц — по ней рисуется иконка-заглушка вместо картинки упражнения. */
enum class MuscleGroup { BACK, CHEST, SHOULDERS, ARMS, LEGS, GLUTES, CORE }

/**
 * Упражнение общего каталога. История и рекомендация считаются по нему, а не по программе.
 * [weightStep] — прибавка веса: 2,5 кг для блоков, тренажёров и штанги, 1 кг для гантелей.
 * [imageId] — картинка из free-exercise-db: assets/exercises/<id>_0.jpg и _1.jpg; null — иконка группы мышц.
 */
data class CatalogExercise(
    val id: String,
    val name: String,
    val kind: ExerciseKind,
    val weightStep: Double,
    val muscle: MuscleGroup,
    val restSec: Int = DEFAULT_REST_SEC,
    val imageId: String? = null,
    /** Группа, инвентарь и подсказки по технике из библиотеки; null — своё упражнение без описания. */
    val details: ExerciseDetails? = null,
    /** Потолок веса (самая тяжёлая гантель и т. п.); выше рекомендация не идёт — растут повторы, потом подходы. */
    val maxWeight: Double? = null,
) {
    companion object {
        const val DEFAULT_REST_SEC = 90
    }
}

/**
 * Строка программы: подходы × (повторы или секунды) × вес. [weight] — на одну гантель; null — без веса.
 * [restSec] — отдых после подхода; null — из каталога.
 */
@Serializable
data class PlanItem(
    val exerciseId: String,
    val sets: Int,
    val reps: Int? = null,
    val seconds: Int? = null,
    val weight: Double? = null,
    val restSec: Int? = null,
)

/** Поза растяжки — только для показа, в процент не входит. */
@Serializable
data class StretchItem(val name: String, val seconds: Int)

/**
 * Программа зала: упражнения и растяжка. [abs] — устаревшая часть «Пресс»: с правок 7 программы её не имеют
 * (упражнения пресса стали обычными, см. GymRepository.normalizePrograms), поле осталось для чтения старых данных.
 * [target] — группы мышц, выбранные в редакторе (пусто — по умолчанию, см. [TargetGroup.of]).
 */
@Serializable
data class GymProgram(
    val id: String,
    val name: String,
    val items: List<PlanItem>,
    val abs: List<PlanItem>,
    val stretch: List<StretchItem>,
    val targets: List<TargetGroup> = emptyList(),
) {
    /** Главная выбранная группа (первая); null — по умолчанию. Для силуэта на карточке. */
    val target: TargetGroup? get() = targets.firstOrNull()
}

/**
 * Id отметки «степпер сделан» в подходах СТАРЫХ тренировок зала (до правок 7 степпер был частью тренировки).
 * Степпер теперь отдельная активность; такие подходы в итоге, проценте и счётчиках зала не участвуют.
 */
const val STEPPER_ID = "stepper"

/**
 * План конкретной тренировки — снимок программы с рекомендациями на момент старта.
 * Хранится с сессией: процент и итог не меняются, если программу потом поправят.
 */
@Serializable
data class SessionPlan(
    val programId: String,
    val programName: String,
    val items: List<PlanItem>,
    val abs: List<PlanItem>,
    val stretch: List<StretchItem>,
    /** «Как считаю» рекомендацию по id упражнения (одна строка); нет ключа — по программе. */
    val why: Map<String, String> = emptyMap(),
    /**
     * В тренировке были страницы разминки и заминки (правки 5) — итог показывает их строки. Импорт и тренировки,
     * начатые до этого, — false: данных нет, строк нет.
     */
    val phases: Boolean = false,
) {
    /** Все упражнения по порядку экрана. */
    val all: List<PlanItem> get() = items + abs

    /** Старый пресс становится обычными упражнениями в конце (правки 7); порядок экрана тот же, подходы и история целы. */
    fun flattened(): SessionPlan = if (abs.isEmpty()) this else copy(items = items + abs, abs = emptyList())
    val plannedSets: Int get() = all.sumOf { it.sets }
}

/** Один записанный подход. [index] — номер подхода в упражнении за эту тренировку (с 0). */
data class GymSet(
    val exerciseId: String,
    val index: Int,
    val weight: Double?,
    val reps: Int?,
    val seconds: Int?,
    val atMs: Long,
    val comment: String? = null,
    val id: Long = 0,
)

/** Прошлая тренировка глазами одного упражнения: программа, что было в плане и какие подходы сделаны. */
data class ExerciseAttempt(val plan: PlanItem, val sets: List<GymSet>, val programId: String = "")

/** Рекомендация на сегодня и одна строка «как считаю» ([why] null — впервые, по программе). */
data class Recommendation(val item: PlanItem, val why: String? = null)

/** Новый максимум веса в упражнении. */
data class GymRecord(val exerciseId: String, val weight: Double, val previous: Double)
