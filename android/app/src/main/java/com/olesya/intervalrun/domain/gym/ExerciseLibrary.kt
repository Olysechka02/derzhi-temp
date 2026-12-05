package com.olesya.intervalrun.domain.gym

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Запись библиотеки упражнений (assets/exercise_library.json, ~400 штук, из free-exercise-db с русскими
 * названиями и подсказками по технике). [image] — id картинки (assets/exercises/<image>_0/1.webp (у lib_… — webp; у добавленных правками 6 — jpg без префикса));
 * null у записей, которые уже есть в приложении ([inApp]): у них остаются свои названия и картинки.
 */
@Serializable
data class LibraryEntry(
    val id: String,
    val name: String,
    val group: String,
    val secondary: List<String> = emptyList(),
    val equipment: String,
    val kind: ExerciseKind,
    val step: Double? = null,
    val cues: List<String> = emptyList(),
    val image: String? = null,
    val inApp: Boolean = false,
)

/**
 * Инвентарь упражнения — метка, по которой домен отбирает упражнения ([CatalogExercise.equipmentTag]).
 * [label] — как он записан в библиотеке и в фильтре; [noMachine] — можно делать без тренажёров: свой вес
 * (коврик), резинка или гантель.
 */
enum class Equipment(val label: String, val noMachine: Boolean) {
    BODYWEIGHT("Свой вес", true),
    DUMBBELL("Гантели", true),
    BARBELL("Штанга", false),
    MACHINE("Тренажёр", false),
    CABLE("Блок", false),
    KETTLEBELL("Гиря", false),
    BAND("Резинка", true),
    PULLUP_BAR("Турник", false),
    BENCH("Скамья", false),
    OTHER("Другое", false),
    ;

    companion object {
        /** Метка по названию инвентаря из библиотеки; незнакомое название — null. */
        fun of(label: String?): Equipment? = entries.firstOrNull { it.label == label }
    }
}

/** Описание упражнения из библиотеки: группа мышц, вспомогательные, инвентарь, подсказки по технике. */
data class ExerciseDetails(
    val group: String,
    val secondary: List<String>,
    val equipment: String,
    val cues: List<String>,
) {
    /** Инвентарь как метка; null — название не из библиотеки. */
    val equipmentTag: Equipment? get() = Equipment.of(equipment)
}

/** Инвентарь упражнения каталога; null — своё упражнение без описания из библиотеки. */
val CatalogExercise.equipmentTag: Equipment? get() = details?.equipmentTag

/** Упражнение делается без тренажёров (свой вес, резинка, гантель) — для блока после пробежки и фильтра библиотеки. */
val CatalogExercise.noMachine: Boolean get() = equipmentTag?.noMachine == true

/**
 * Что заложить из библиотеки: [newExercises] — новые строки каталога (вставляются, только если такого id
 * ещё нет); [details] — описание для упражнений, которые уже есть в приложении (id каталога → описание).
 */
data class LibrarySeed(
    val newExercises: List<CatalogExercise>,
    val details: Map<String, ExerciseDetails>,
)

object ExerciseLibrary {
    /** Группы мышц библиотеки в порядке фильтра. */
    val GROUPS = listOf(
        "Ягодицы", "Ноги — квадрицепс", "Ноги — задняя поверхность", "Икры", "Спина", "Грудь", "Плечи",
        "Бицепс", "Трицепс", "Предплечья", "Пресс", "Всё тело", "Кардио", "Растяжка",
    )

    /** Инвентарь в порядке фильтра. */
    val EQUIPMENT = Equipment.entries.map { it.label }

    /**
     * Упражнения без тренажёров, добавленные правками 6 (free-exercise-db, Unlicense): названия, подсказки и
     * техника есть, картинок пока нет — исходных снимков набора в проекте нет, показывается значок группы мышц.
     */
    val FIELD6_NO_MACHINE: Set<String> = setOf(
        "flutter_kicks", "rear_leg_raises", "side_leg_raises", "floor_glute_ham_raise", "platform_hamstring_slides",
        "split_squats", "hip_flexion_with_band", "band_good_morning_pull_through", "pelvic_tilt_into_bridge",
        "hyperextensions_with_no_hyperextension_bench", "3_4_sit_up", "bent_knee_hip_raise", "bottoms_up", "butt_ups",
        "cocoons", "crunch_hands_overhead", "elbow_to_knee", "leg_pull_in", "seated_leg_tucks", "tuck_crunch",
        "spider_crawl", "oblique_crunches", "incline_push_up_medium", "incline_push_up_wide",
        "incline_push_up_close_grip", "push_ups_with_feet_elevated", "pushups_close_and_wide_hand_positions",
        "clock_push_up", "isometric_wipers", "body_up", "body_tricep_press", "standing_towel_triceps_extension",
        "close_grip_push_up_off_of_a_dumbbell", "band_skull_crusher", "internal_rotation_with_band",
        "hip_circles_prone", "standing_pelvic_tilt", "all_fours_quad_stretch", "calf_stretch_elbows_against_wall",
        "dynamic_back_stretch", "knee_circles", "iron_crosses_stretch", "lying_glute", "seated_glute",
        "standing_hip_flexors", "windmills", "leg_up_hamstring_stretch", "middle_back_stretch",
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): List<LibraryEntry> = json.decodeFromString(ListSerializer(LibraryEntry.serializer()), text)

    /** Иконка-заглушка (пока картинка грузится) по группе библиотеки. */
    fun muscleOf(group: String): MuscleGroup = when (group) {
        "Спина" -> MuscleGroup.BACK
        "Грудь" -> MuscleGroup.CHEST
        "Плечи" -> MuscleGroup.SHOULDERS
        "Бицепс", "Трицепс", "Предплечья" -> MuscleGroup.ARMS
        "Ягодицы" -> MuscleGroup.GLUTES
        "Ноги — квадрицепс", "Ноги — задняя поверхность", "Икры", "Кардио" -> MuscleGroup.LEGS
        else -> MuscleGroup.CORE
    }

    private fun LibraryEntry.details() = ExerciseDetails(group, secondary, equipment, cues)

    /**
     * Запись [inApp] ложится на упражнения сида, у которых картинка по умолчанию — её id (их может быть
     * несколько: «Сгибание ног» и «Сгибание ног сидя»); их названия, картинки и правки не меняются.
     * Остальные — новые упражнения каталога; шаг веса у упражнений без веса — 1 (как у сида).
     */
    fun seed(entries: List<LibraryEntry>, catalog: List<CatalogExercise> = GymSeed.catalog): LibrarySeed {
        val byImage = catalog.filter { it.imageId != null }.groupBy { it.imageId!! }
        val taken = catalog.map { it.id }.toSet()
        val details = mutableMapOf<String, ExerciseDetails>()
        val fresh = mutableListOf<CatalogExercise>()
        for (e in entries) {
            val mapped = byImage[e.id].orEmpty()
            if (mapped.isNotEmpty()) {
                mapped.forEach { details.putIfAbsent(it.id, e.details()) }
                continue
            }
            if (e.id in taken || e.id.startsWith(ProgramEdit.CUSTOM_PREFIX)) continue
            fresh += CatalogExercise(
                id = e.id,
                name = e.name,
                kind = e.kind,
                weightStep = e.step ?: 1.0,
                muscle = muscleOf(e.group),
                imageId = e.image,
                details = e.details(),
            )
        }
        return LibrarySeed(fresh, details)
    }
}

/**
 * Выбор упражнения в редакторе: поиск по-русски (как [CatalogSearch]) и фильтры по группе мышц и инвентарю.
 * Свои упражнения (сид и созданные) — выше библиотечных.
 */
object ExercisePicker {
    fun isOwn(id: String): Boolean = GymSeed.exercise(id) != null || ProgramEdit.isCustom(id)

    /** Не предлагаются для новых строк (строка в каталоге остаётся ради истории): прежнее общее плие. */
    val HIDDEN = setOf(GymSeed.PLIE_OLD)

    fun filter(
        catalog: Collection<CatalogExercise>,
        query: String,
        group: String? = null,
        equipment: String? = null,
        /** Несколько групп сразу (правки 7): подходит упражнение любой из выбранных; пусто — без фильтра по группе. */
        groups: Set<String> = emptySet(),
    ): List<CatalogExercise> {
        val wanted = groups + listOfNotNull(group)
        val narrowed = catalog.filter { ex ->
            ex.id !in HIDDEN && (wanted.isEmpty() || ex.details?.group in wanted) && when (equipment) {
                null -> true
                NO_MACHINE -> ex.noMachine
                else -> ex.details?.equipment == equipment
            }
        }
        val words = CatalogSearch.normalize(query).split(Regex("[\\s,.«»()/-]+")).filter { it.isNotBlank() }
        val first = words.firstOrNull()
        return narrowed
            .map { it to CatalogSearch.normalize(it.name) }
            .filter { (_, name) -> words.all { it in name } }
            .sortedWith(
                compareBy<Pair<CatalogExercise, String>> { (_, name) -> if (first != null && name.startsWith(first)) 0 else 1 }
                    .thenBy { (ex, _) -> if (isOwn(ex.id)) 0 else 1 }
                    .thenBy { (_, name) -> name },
            )
            .map { it.first }
    }

    /** Группы, которые есть в каталоге, в порядке библиотеки. */
    fun groups(catalog: Collection<CatalogExercise>): List<String> = ordered(catalog.mapNotNull { it.details?.group }, ExerciseLibrary.GROUPS)

    /** Фильтр «Без тренажёров»: всё, что делается со своим весом, резинкой или гантелью ([noMachine]). */
    const val NO_MACHINE = "Без тренажёров"

    /** Инвентарь, который есть в каталоге, в порядке библиотеки; первым — «Без тренажёров». */
    fun equipment(catalog: Collection<CatalogExercise>): List<String> =
        (if (catalog.any { it.noMachine }) listOf(NO_MACHINE) else emptyList()) +
            ordered(catalog.mapNotNull { it.details?.equipment }, ExerciseLibrary.EQUIPMENT)

    private fun ordered(present: List<String>, order: List<String>): List<String> {
        val set = present.toSet()
        return order.filter { it in set } + (set - order.toSet()).sorted()
    }
}
