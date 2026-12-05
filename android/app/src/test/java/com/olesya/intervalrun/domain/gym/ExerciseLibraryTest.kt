package com.olesya.intervalrun.domain.gym

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Библиотека упражнений: разбор ассета, раскладка на каталог (без дублей), картинки, поиск и фильтры. */
class ExerciseLibraryTest {
    private val assets = File("src/main/assets")
    private val entries by lazy { ExerciseLibrary.parse(File(assets, "exercise_library.json").readText()) }
    private val seed by lazy { ExerciseLibrary.seed(entries) }

    @Test
    fun parsesAllEntries() {
        assertEquals(446, entries.size) // 398 + 48 без тренажёров (правки 6)
        assertEquals(446, entries.map { it.id }.toSet().size)
        assertTrue(entries.all { it.group in ExerciseLibrary.GROUPS && it.equipment in ExerciseLibrary.EQUIPMENT })
    }

    @Test
    fun inAppEntriesLandOnExistingRowsWithoutDuplicates() {
        val seedIds = GymSeed.catalog.map { it.id }.toSet()
        // Все 30 упражнений сида получают описание; их названия и картинки не меняются.
        assertEquals(seedIds, seed.details.keys)
        assertTrue(seed.newExercises.none { it.id in seedIds })
        // Картинка сида «hip_thrust» — у «Ягодичного моста»: подсказки библиотеки ложатся на него.
        assertEquals("Ягодицы", seed.details.getValue("glute_bridge").group)
        assertTrue(seed.details.getValue("glute_bridge").cues.first().startsWith("Лопатки на скамье"))
        // «Сгибание ног» (сидя у Олеси) и «Сгибание ног сидя» — обе с подсказками тренажёра сидя.
        assertEquals(seed.details.getValue("seated_leg_curl"), seed.details.getValue("leg_curl"))
        assertEquals("Тренажёр", seed.details.getValue("leg_curl").equipment)
        // Ни одна запись библиотеки не повторяет название упражнения сида.
        val names = GymSeed.catalog.map { CatalogSearch.normalize(it.name) }.toSet()
        assertTrue(seed.newExercises.none { CatalogSearch.normalize(it.name) in names })
    }

    @Test
    fun otherEntriesBecomeNewCatalogExercises() {
        // 368 новых + «Сгибание ног (лёжа)»: его картинку сид больше не использует (у неё тренажёр сидя).
        assertEquals(417, seed.newExercises.size)
        val lying = seed.newExercises.single { it.id == "lying_leg_curl" }
        assertEquals("Сгибание ног (лёжа)", lying.name)
        assertEquals(2.5, lying.weightStep, 0.0)
        val step = seed.newExercises.single { it.id == "step_up_with_knee_raise" }
        assertEquals(ExerciseKind.BODYWEIGHT, step.kind)
        assertEquals(1.0, step.weightStep, 0.0)
        assertEquals(MuscleGroup.GLUTES, step.muscle)
        assertEquals(listOf("Ноги — задняя поверхность", "Ноги — квадрицепс"), step.details?.secondary)
        assertEquals(2, step.details?.cues?.size)
        assertTrue(seed.newExercises.all { it.restSec == CatalogExercise.DEFAULT_REST_SEC && it.details != null })
        assertTrue(seed.newExercises.none { ProgramEdit.isCustom(it.id) })
    }

    @Test
    fun everyNewExerciseHasBothWebpFrames() {
        val dir = File(assets, "exercises")
        // У добавленных правками 6 — jpg free-exercise-db без префикса lib_ (проверяет NoMachineLibraryTest).
        assertTrue(seed.newExercises.filter { it.id in ExerciseLibrary.FIELD6_NO_MACHINE }.all { it.imageId == it.id })
        for (e in seed.newExercises.filter { it.id !in ExerciseLibrary.FIELD6_NO_MACHINE }) {
            val id = e.imageId
            assertTrue("${e.id} has no image", id != null && id.startsWith("lib_"))
            for (f in 0..1) assertTrue("missing ${id}_$f.webp", File(dir, "${id}_$f.webp").isFile)
        }
        val size = dir.listFiles()!!.filter { it.name.endsWith(".webp") }.sumOf { it.length() }
        assertTrue("library images $size bytes", size <= 12L * 1024 * 1024)
    }

    @Test
    fun alreadyExistingIdsAreNeverSeededAgain() {
        val custom = CatalogExercise("custom_1", "Жим ногами", ExerciseKind.WEIGHTED, 5.0, MuscleGroup.LEGS)
        val one = listOf(
            LibraryEntry("custom_1", "Чужое", "Спина", emptyList(), "Блок", ExerciseKind.WEIGHTED, 2.5),
            LibraryEntry("plank", "Планка", "Пресс", emptyList(), "Свой вес", ExerciseKind.TIMED, inApp = true),
        )
        val s = ExerciseLibrary.seed(one, GymSeed.catalog + custom)
        assertTrue(s.newExercises.isEmpty())
        assertEquals(setOf("plank"), s.details.keys)
    }

    private val catalog by lazy { GymSeed.catalog.map { it.copy(details = seed.details[it.id]) } + seed.newExercises }

    @Test
    fun pickerSearchesAllWordsIgnoringCaseAndYo() {
        val found = ExercisePicker.filter(catalog, "СГИБАНИЕ НОГ")
        assertTrue(found.map { it.id }.containsAll(listOf("leg_curl", "seated_leg_curl", "lying_leg_curl")))
        // Свои упражнения — выше библиотечных.
        assertEquals(listOf("leg_curl", "seated_leg_curl"), found.take(2).map { it.id }.sorted())
        assertTrue(ExercisePicker.filter(catalog, "разведение ног").any { it.id == "hip_abduction" })
        assertTrue(ExercisePicker.filter(catalog, "жим ёлка нет такого").isEmpty())
        // Прежнее общее плие в выборе не предлагается (строка каталога — ради истории).
        assertEquals(catalog.count { it.id != GymSeed.PLIE_OLD }, ExercisePicker.filter(catalog, "").size)
        assertTrue(ExercisePicker.filter(catalog, "плие").none { it.id == GymSeed.PLIE_OLD })
        assertTrue(ExercisePicker.filter(catalog, "плие").map { it.id }.containsAll(listOf(GymSeed.PLIE_CHEST, GymSeed.PLIE_HANG)))
    }

    @Test
    fun pickerFiltersBySeveralGroupsAtOnce() {
        val glutes = ExercisePicker.filter(catalog, "", groups = setOf("Ягодицы"))
        val chest = ExercisePicker.filter(catalog, "", groups = setOf("Грудь"))
        val both = ExercisePicker.filter(catalog, "", groups = setOf("Ягодицы", "Грудь"))
        assertTrue(glutes.isNotEmpty() && chest.isNotEmpty())
        assertEquals((glutes + chest).map { it.id }.toSet(), both.map { it.id }.toSet())
        assertTrue(both.all { it.details?.group in setOf("Ягодицы", "Грудь") })
        // Пустой набор — без фильтра по группе.
        assertEquals(ExercisePicker.filter(catalog, "").size, ExercisePicker.filter(catalog, "", groups = emptySet()).size)
    }

    @Test
    fun targetToggleKeepsAtLeastOneAndFullBodyIsAlone() {
        val start = listOf(TargetGroup.FULL)
        assertEquals(listOf(TargetGroup.BACK), TargetGroup.toggle(start, TargetGroup.BACK))
        assertEquals(listOf(TargetGroup.BACK, TargetGroup.ARM), TargetGroup.toggle(listOf(TargetGroup.BACK), TargetGroup.ARM))
        assertEquals(listOf(TargetGroup.BACK), TargetGroup.toggle(listOf(TargetGroup.BACK, TargetGroup.ARM), TargetGroup.ARM))
        assertEquals(listOf(TargetGroup.BACK), TargetGroup.toggle(listOf(TargetGroup.BACK), TargetGroup.BACK)) // последнюю не снять
        assertEquals(listOf(TargetGroup.FULL), TargetGroup.toggle(listOf(TargetGroup.BACK, TargetGroup.ARM), TargetGroup.FULL))
        assertEquals(listOf(TargetGroup.BACK, TargetGroup.ARM), TargetGroup.decode(TargetGroup.encode(listOf(TargetGroup.BACK, TargetGroup.ARM))))
        assertEquals(listOf(TargetGroup.ARM), TargetGroup.decode("ARM")) // прежний формат — одно имя
        assertEquals(emptyList<TargetGroup>(), TargetGroup.decode(null))
        assertEquals(null, TargetGroup.encode(emptyList()))
    }

    @Test
    fun pickerFiltersByGroupAndEquipment() {
        val glutes = ExercisePicker.filter(catalog, "", group = "Ягодицы")
        assertTrue(glutes.isNotEmpty() && glutes.all { it.details?.group == "Ягодицы" })
        assertTrue(glutes.any { it.id == "glute_bridge" })
        val dumbbellGlutes = ExercisePicker.filter(catalog, "", group = "Ягодицы", equipment = "Гантели")
        assertTrue(dumbbellGlutes.all { it.details?.equipment == "Гантели" && it.details?.group == "Ягодицы" })
        assertTrue(dumbbellGlutes.size < glutes.size)
        // Своё упражнение без описания — только без фильтров.
        val custom = CatalogExercise("custom_1", "Жим ногами", ExerciseKind.WEIGHTED, 5.0, MuscleGroup.LEGS)
        assertFalse(ExercisePicker.filter(catalog + custom, "жим ногами", group = "Ноги — квадрицепс").any { it.id == "custom_1" })
        assertEquals("custom_1", ExercisePicker.filter(catalog + custom, "жим ногами").first().id)
        assertEquals(ExerciseLibrary.GROUPS, ExercisePicker.groups(catalog))
        assertEquals(listOf(ExercisePicker.NO_MACHINE) + ExerciseLibrary.EQUIPMENT, ExercisePicker.equipment(catalog))
        assertNull(custom.details)
    }
}
