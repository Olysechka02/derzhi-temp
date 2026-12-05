package com.olesya.intervalrun.domain.gym

import com.olesya.intervalrun.domain.gym.ExerciseKind.BODYWEIGHT
import com.olesya.intervalrun.domain.gym.ExerciseKind.TIMED
import com.olesya.intervalrun.domain.gym.ExerciseKind.WEIGHTED
import com.olesya.intervalrun.domain.gym.MuscleGroup.ARMS
import com.olesya.intervalrun.domain.gym.MuscleGroup.BACK
import com.olesya.intervalrun.domain.gym.MuscleGroup.CHEST
import com.olesya.intervalrun.domain.gym.MuscleGroup.CORE
import com.olesya.intervalrun.domain.gym.MuscleGroup.GLUTES
import com.olesya.intervalrun.domain.gym.MuscleGroup.LEGS
import com.olesya.intervalrun.domain.gym.MuscleGroup.SHOULDERS

/**
 * Каталог упражнений (общий для обеих сборок). Программы владельца живут отдельно — [PersonalSeed] (только сборка personal).
 * Каталог в базе дополняется только новыми упражнениями: правки пользователя не переписываются.
 */
object GymSeed {
    /** Шаг прибавки: блок, тренажёр, штанга, блин. */
    private const val MACHINE = 2.5

    /** Шаг прибавки: гантели. */
    private const val DUMBBELL = 1.0

    /** Потолок веса для плие с одной гантелью, кг. */
    const val HEAVIEST_DUMBBELL = 25.0

    const val PLIE_CHEST = "plie_chest"
    const val PLIE_HANG = "plie_hang"

    /** Прежнее общее плие (до 28.10.2026 история двух программ смешивалась). */
    const val PLIE_OLD = "plie_squat"

    private fun plieDetails(hold: String) = ExerciseDetails(
        "Ягодицы", listOf("Ноги — квадрицепс", "Ноги — задняя поверхность"), "Гантели",
        listOf("Носки развёрнуты, колени разводи по линии носков", hold, "Спина прямая, вниз до параллели"),
    )

    val catalog: List<CatalogExercise> = listOf(
        CatalogExercise("lat_pulldown", "Вертикальная тяга широким хватом к груди", WEIGHTED, MACHINE, BACK, imageId = "lat_pulldown_wide"),
        CatalogExercise("seated_row", "Горизонтальная тяга блока сидя узким хватом", WEIGHTED, MACHINE, BACK, imageId = "seated_cable_row"),
        CatalogExercise("romanian_deadlift", "Румынская становая тяга", WEIGHTED, MACHINE, LEGS, imageId = "romanian_deadlift"),
        CatalogExercise("plie_squat", "Приседания плие с гантелью", WEIGHTED, DUMBBELL, GLUTES, imageId = "plie_dumbbell_squat"),
        CatalogExercise(
            PLIE_CHEST, "Приседания плие с гантелью у груди", WEIGHTED, DUMBBELL, GLUTES, imageId = "plie_dumbbell_squat",
            details = plieDetails("Гантель у груди вертикально, локти вниз"), maxWeight = HEAVIEST_DUMBBELL,
        ),
        CatalogExercise(
            PLIE_HANG, "Приседания плие с гантелью в опущенных руках", WEIGHTED, DUMBBELL, GLUTES, imageId = "plie_dumbbell_squat",
            details = plieDetails("Гантель в опущенных руках висит вертикально между ног"), maxWeight = HEAVIEST_DUMBBELL,
        ),
        CatalogExercise("incline_db_press", "Жим гантелей на наклонной скамье (30°)", WEIGHTED, DUMBBELL, CHEST, imageId = "incline_db_press"),
        CatalogExercise("leg_curl", "Сгибание ног", WEIGHTED, MACHINE, LEGS, imageId = "seated_leg_curl"),
        CatalogExercise("hip_abduction", "Разведение ног сидя", WEIGHTED, MACHINE, GLUTES, imageId = "hip_abduction"),
        CatalogExercise("rope_pushdown", "Разгибание рук в блоке с верёвкой", WEIGHTED, MACHINE, ARMS, imageId = "triceps_rope_pushdown"),
        CatalogExercise("chest_fly_machine", "Сведение рук в тренажёре", WEIGHTED, MACHINE, CHEST, imageId = "pec_deck"),
        CatalogExercise("rear_delt_machine", "Разведение рук в тренажёре (задняя дельта)", WEIGHTED, MACHINE, SHOULDERS, imageId = "reverse_fly_machine"),
        CatalogExercise("db_curl", "Сгибание рук с гантелями сидя", WEIGHTED, DUMBBELL, ARMS, imageId = "seated_db_curl"),
        CatalogExercise("bench_dip", "Обратные отжимания от скамьи", BODYWEIGHT, DUMBBELL, ARMS, imageId = "bench_dips"),
        CatalogExercise("knee_pushup", "Отжимания на коленях, средний хват", BODYWEIGHT, DUMBBELL, CHEST, imageId = "knee_pushups"),
        CatalogExercise("wrist_curl", "Сгибание кисти с гантелью в упоре", WEIGHTED, DUMBBELL, ARMS, imageId = "wrist_curl"),
        CatalogExercise("hip_adduction", "Сведение ног сидя", WEIGHTED, MACHINE, LEGS, imageId = "hip_adduction"),
        CatalogExercise("seated_leg_curl", "Сгибание ног сидя", WEIGHTED, MACHINE, LEGS, imageId = "seated_leg_curl"),
        CatalogExercise("bulgarian_squat", "Болгарские приседания", WEIGHTED, DUMBBELL, LEGS, imageId = "split_squat"),
        CatalogExercise("db_shrug", "Шраги с гантелями", WEIGHTED, DUMBBELL, SHOULDERS, imageId = "db_shrug"),
        CatalogExercise("db_side_bend", "Боковые наклоны с гантелью", WEIGHTED, DUMBBELL, CORE, imageId = "db_side_bend"),
        CatalogExercise("glute_bridge", "Ягодичный мост с блином на скамье", WEIGHTED, MACHINE, GLUTES, imageId = "hip_thrust"),
        CatalogExercise("static_lunge", "Выпады на месте", WEIGHTED, DUMBBELL, LEGS, imageId = "static_lunge"),
        CatalogExercise("leg_extension", "Разгибание ног сидя", WEIGHTED, MACHINE, LEGS, imageId = "leg_extension"),
        CatalogExercise("glute_hyperext", "Гиперэкстензия на ягодицы", WEIGHTED, MACHINE, GLUTES, imageId = "hyperextension"),
        CatalogExercise("single_calf_raise", "Подъём одной ноги на носок", WEIGHTED, DUMBBELL, LEGS, imageId = "single_calf_raise"),
        CatalogExercise("russian_twist", "Русский твист", BODYWEIGHT, DUMBBELL, CORE, imageId = "russian_twist"),
        CatalogExercise("plank", "Планка", TIMED, DUMBBELL, CORE, imageId = "plank"),
        CatalogExercise("hanging_twist", "Повороты корпуса в висе на турнике", BODYWEIGHT, DUMBBELL, CORE, imageId = "hanging_knee_raise"),
        CatalogExercise("bicycle", "Велосипед", BODYWEIGHT, DUMBBELL, CORE, imageId = "air_bike"),
        CatalogExercise("scissors", "Ножницы", BODYWEIGHT, DUMBBELL, CORE, imageId = "scissor_kick"),
        CatalogExercise("seated_twist", "Скручивание корпуса сидя", TIMED, DUMBBELL, CORE, imageId = "crunch"),
    )

    /**
     * Сменённые картинки по умолчанию: (упражнение, прежняя, новая). В базе меняются, только если там всё
     * ещё прежняя. «Сгибание ног» у Олеси — тренажёр сидя (25.10.2026), а не лёжа.
     */
    val replacedImages: List<Triple<String, String, String>> = listOf(
        Triple("leg_curl", "lying_leg_curl", "seated_leg_curl"),
    )

    private val byId = catalog.associateBy { it.id }

    fun exercise(id: String): CatalogExercise? = byId[id]

    /** Программы владельца: в сборке personal — четыре заложенные программы, в open — пусто ([PersonalSeed]). */
    val programs: List<GymProgram> get() = PersonalSeed.programs


    fun program(id: String): GymProgram? = programs.firstOrNull { it.id == id }
}

/**
 * Плие разделено на два упражнения (28.10.2026): в программе general — гантель у груди, в legs — в
 * опущенных руках. Прежние записи общего плие раскладываются по программе, а у импорта — по дню недели
 * (пн — general, пт — legs), у других программ — не разносится. null — не разносить (остаётся прежнее упражнение).
 */
object PlieSplit {
    fun target(programId: String, day: java.time.DayOfWeek): String? = when (programId) {
        GymRules.GENERAL -> GymSeed.PLIE_CHEST
        GymRules.LEGS -> GymSeed.PLIE_HANG
        // По дню недели — только импорт без программы; руки, «забытое старое» и свои программы не трогаются.
        IMPORT_PROGRAM_ID -> when (day) {
            java.time.DayOfWeek.MONDAY -> GymSeed.PLIE_CHEST
            java.time.DayOfWeek.FRIDAY -> GymSeed.PLIE_HANG
            else -> null
        }
        else -> null
    }

    /** Программа импортированных тренировок без совпавшего названия (как в GymRepository). */
    const val IMPORT_PROGRAM_ID = "import"
}
