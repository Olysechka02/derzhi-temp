package com.olesya.intervalrun.domain.gym

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Правки 6, пункт 19: упражнения без тренажёров в библиотеке, метка инвентаря в домене, фильтр «Без тренажёров». */
class NoMachineLibraryTest {
    private val assets = File("src/main/assets")
    private val entries by lazy { ExerciseLibrary.parse(File(assets, "exercise_library.json").readText()) }
    private val technique by lazy { Json.parseToJsonElement(File(assets, "exercise_technique.json").readText()).jsonObject }

    /** Добавленные правками 6; картинки free-exercise-db (Unlicense) у них есть — см. [everyAddedExerciseHasTwoPictures]. */
    private val added by lazy { entries.filter { it.id in ExerciseLibrary.FIELD6_NO_MACHINE } }

    @Test
    fun equipmentTagIsQueryableFromDomain() {
        assertEquals(Equipment.BODYWEIGHT, Equipment.of("Свой вес"))
        assertEquals(Equipment.BAND, Equipment.of("Резинка"))
        assertEquals(Equipment.MACHINE, Equipment.of("Тренажёр"))
        assertNull(Equipment.of("что-то своё"))
        assertTrue(Equipment.BODYWEIGHT.noMachine && Equipment.BAND.noMachine && Equipment.DUMBBELL.noMachine)
        assertFalse(Equipment.MACHINE.noMachine || Equipment.CABLE.noMachine || Equipment.BARBELL.noMachine || Equipment.PULLUP_BAR.noMachine)
        // У каждой записи библиотеки инвентарь — одно из значений перечисления.
        entries.forEach { assertNotNull(it.id, Equipment.of(it.equipment)) }
        val seed = ExerciseLibrary.seed(entries)
        val bridge = seed.newExercises.first { it.id == "butt_lift_bridge" }
        assertEquals(Equipment.BODYWEIGHT, bridge.equipmentTag)
        assertTrue(bridge.noMachine)
        assertFalse(seed.newExercises.first { it.details?.equipment == "Тренажёр" }.noMachine)
        // Своё упражнение без описания — метки нет.
        assertNull(CatalogExercise("custom_1", "Своё", ExerciseKind.BODYWEIGHT, 1.0, MuscleGroup.CORE).equipmentTag)
    }

    @Test
    fun everyAddedExerciseHasTwoPictures() {
        added.forEach { e ->
            assertNotNull("${e.id}: image", e.image)
            // Без префикса lib_ — jpg, как у картинок сида (ExerciseImages: «<id>_<кадр>.jpg»).
            assertFalse(e.id, e.image!!.startsWith("lib_"))
            listOf(0, 1).forEach { frame ->
                val f = File(assets, "exercises/${e.image}_$frame.jpg")
                assertTrue("${f.name} есть и не пустой", f.isFile && f.length() > 1_000)
            }
        }
    }

    @Test
    fun atLeastFortyNewNoMachineExercisesWithRussianTexts() {
        assertTrue("added ${added.size}", added.size >= 40)
        assertEquals(ExerciseLibrary.FIELD6_NO_MACHINE.size, added.size)
        assertEquals(entries.size, entries.map { it.id }.distinct().size)
        val cyr = Regex("[А-Яа-яЁё]")
        added.forEach { e ->
            assertTrue(e.id, cyr.containsMatchIn(e.name))
            assertFalse(e.id, e.inApp)
            assertTrue(e.id, e.cues.size >= 2 && e.cues.all { cyr.containsMatchIn(it) })
            assertTrue("${e.id} ${e.equipment}", Equipment.of(e.equipment)?.noMachine == true)
            assertTrue(e.id, e.group in ExerciseLibrary.GROUPS)
            assertNull("${e.id}: своего веса нет — шага веса нет", e.step.takeIf { e.kind != ExerciseKind.WEIGHTED })
            val t = technique[e.id]?.jsonObject
            assertNotNull("technique ${e.id}", t)
            assertTrue(e.id, t!!.getValue("steps").jsonArray.size >= 3)
            assertTrue(e.id, t.getValue("mistakes").jsonArray.size >= 2)
            assertTrue(e.id, cyr.containsMatchIn(t.getValue("breathing").jsonPrimitive.content))
            assertTrue(e.id, cyr.containsMatchIn(t.getValue("muscles").jsonPrimitive.content))
        }
        // Все группы мышц, плюс бережные к коленям ноги/ягодицы/кор и мобильность.
        val groups = added.groupingBy { it.group }.eachCount()
        listOf("Ягодицы", "Ноги — задняя поверхность", "Ноги — квадрицепс", "Спина", "Грудь", "Плечи", "Трицепс", "Пресс", "Растяжка")
            .forEach { assertTrue("group $it", (groups[it] ?: 0) >= 1) }
        assertTrue((groups["Пресс"] ?: 0) >= 8)
        assertTrue((groups["Растяжка"] ?: 0) >= 8)
        // Инвентарь размечен точно: свой вес, резинка, одна гантель.
        assertTrue(added.any { it.equipment == "Резинка" })
        assertTrue(added.any { it.equipment == "Гантели" })
        assertTrue(added.count { it.equipment == "Свой вес" } >= 35)
    }

    @Test
    fun pickerHasNoMachineFilter() {
        val catalog = GymSeed.catalog + ExerciseLibrary.seed(entries).newExercises
        val list = ExercisePicker.equipment(catalog)
        assertEquals(ExercisePicker.NO_MACHINE, list.first())
        assertEquals("Без тренажёров", ExercisePicker.NO_MACHINE)
        val found = ExercisePicker.filter(catalog, "", equipment = ExercisePicker.NO_MACHINE)
        assertTrue(found.size >= 100)
        assertTrue(found.all { it.noMachine })
        assertTrue(found.any { it.id in ExerciseLibrary.FIELD6_NO_MACHINE })
        // Вместе с группой мышц.
        val glutes = ExercisePicker.filter(catalog, "", group = "Ягодицы", equipment = ExercisePicker.NO_MACHINE)
        assertTrue(glutes.isNotEmpty() && glutes.all { it.noMachine && it.details?.group == "Ягодицы" })
        // Обычный фильтр по инвентарю работает как раньше.
        assertTrue(ExercisePicker.filter(catalog, "", equipment = "Тренажёр").none { it.noMachine })
    }
}
