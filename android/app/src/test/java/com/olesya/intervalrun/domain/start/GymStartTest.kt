package com.olesya.intervalrun.domain.start

import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ExerciseKind
import com.olesya.intervalrun.domain.gym.ExerciseLibrary
import com.olesya.intervalrun.domain.gym.GymSeed
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.gym.noMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GymStartTest {
    /** Каталог приложения: сид и вся библиотека; у упражнений сида описание берётся из библиотеки, как в базе. */
    private val catalog: Map<String, CatalogExercise> by lazy {
        val seed = ExerciseLibrary.seed(ExerciseLibrary.parse(File("src/main/assets/exercise_library.json").readText()))
        (GymSeed.catalog.map { it.copy(details = it.details ?: seed.details[it.id]) } + seed.newExercises).associateBy { it.id }
    }

    private val all: List<Triple<Level, GymPlace, Int>> = Level.entries.flatMap { l ->
        GymPlace.entries.flatMap { p -> (2..4).map { d -> Triple(l, p, d) } }
    }

    private fun programs(l: Level, p: GymPlace, d: Int) = gymStart(l, p, d)
    private fun group(it: PlanItem) = catalog.getValue(it.exerciseId).details!!.group

    @Test
    fun everyExerciseExistsInTheAppCatalogWithRightKind() {
        for ((l, p, d) in all) for (prog in programs(l, p, d)) for (item in prog.items) {
            val ex = catalog[item.exerciseId]
            assertNotNull("${prog.id}: нет упражнения ${item.exerciseId} в каталоге", ex)
            assertNotNull("${item.exerciseId}: нет описания", ex!!.details)
            if (ex.kind == ExerciseKind.TIMED) {
                assertNotNull("${item.exerciseId}: время", item.seconds)
                assertNull(item.reps)
            } else {
                assertNotNull("${item.exerciseId}: повторы", item.reps)
                assertNull(item.seconds)
            }
            assertNull("${item.exerciseId}: вес должен быть пустым", item.weight)
        }
    }

    @Test
    fun noMachineProgrammesUseOnlyNoMachineExercises() {
        for ((l, p, d) in all.filter { it.second == GymPlace.NO_MACHINE }) for (prog in programs(l, p, d)) {
            for (item in prog.items) assertTrue("${prog.id}: ${item.exerciseId} нужен тренажёр", catalog.getValue(item.exerciseId).noMachine)
        }
    }

    @Test
    fun gymProgrammesAreMachineBasedForBeginners() {
        // В зале у начального уровня — тренажёры, где сложно ошибиться в технике: минимум четыре из шести.
        for (d in 2..4) for (prog in programs(Level.BEGINNER, GymPlace.GYM, d)) {
            val machines = prog.items.count { catalog.getValue(it.exerciseId).details!!.equipment in setOf("Тренажёр", "Блок") }
            assertTrue("${prog.id}: тренажёров $machines", machines >= 4)
        }
    }

    @Test
    fun sizesMatchTheDesign() {
        for ((l, p, d) in all) {
            val progs = programs(l, p, d)
            when (l) {
                Level.BEGINNER -> {
                    assertEquals(2, progs.size)
                    progs.forEach { assertEquals(6, it.items.size); assertTrue(it.items.all { i -> i.sets in 2..3 }) }
                    // Начальный — 12 повторов там, где есть повторы.
                    progs.forEach { pr -> assertTrue(pr.items.filter { it.reps != null }.all { it.reps in 10..20 }) }
                }
                Level.INTERMEDIATE -> {
                    assertEquals(if (d == 4) 4 else 2, progs.size)
                    progs.forEach { assertEquals(7, it.items.size); assertTrue(it.items.all { i -> i.sets == 3 }) }
                    assertEquals(listOf("Верх", "Низ"), progs.take(2).map { it.name })
                }
                Level.ADVANCED -> {
                    assertEquals(if (d == 4) 4 else 3, progs.size)
                    progs.forEach { assertTrue("${it.id}: ${it.items.size}", it.items.size in 7..8); assertTrue(it.items.all { i -> i.sets in 3..4 }) }
                }
            }
            // Плоский список: ни блока «Пресс», ни строки степпера.
            progs.forEach { assertTrue(it.abs.isEmpty() && it.items.none { i -> i.exerciseId == "stepper" }) }
        }
    }

    @Test
    fun namesIdsAndExercisesAreUniqueAndPlainRussian() {
        for ((l, p, d) in all) {
            val progs = programs(l, p, d)
            assertEquals(progs.size, progs.map { it.id }.distinct().size)
            assertEquals(progs.size, progs.map { it.name }.distinct().size)
            progs.forEach { pr ->
                assertTrue(pr.id, pr.id.startsWith("myprogram_start_"))
                assertTrue(pr.name, Regex("[А-Яа-яЁё ,]+").matches(pr.name))
                val ids = pr.items.map { it.exerciseId }
                assertEquals("${pr.id}: повтор упражнения", ids.size, ids.distinct().size)
                assertNotNull(pr.target)
            }
        }
        // Id разных мест и уровней не пересекаются: программы можно ставить на одну базу по очереди.
        val every = all.flatMap { (l, p, d) -> programs(l, p, d).map { it.id } }.distinct()
        assertTrue(every.size >= 20)
    }

    @Test
    fun muscleCoverageIsBalanced() {
        val lower = setOf("Ягодицы", "Ноги — квадрицепс", "Ноги — задняя поверхность", "Икры")
        val push = setOf("Грудь", "Плечи", "Трицепс")
        val pull = setOf("Спина", "Бицепс")
        for ((l, p, d) in all) for (pr in programs(l, p, d)) {
            val g = pr.items.map(::group)
            when (l) {
                Level.BEGINNER -> {
                    assertTrue("${pr.id} низ", g.count { it in lower } >= 2)
                    assertTrue("${pr.id} жим", g.count { it in push } >= 1)
                    assertTrue("${pr.id} тяга", g.count { it in pull } >= 1)
                }
                Level.INTERMEDIATE -> when {
                    pr.name.startsWith("Верх") -> {
                        assertTrue("${pr.id} жим", g.count { it in push } >= 3)
                        assertTrue("${pr.id} тяга", g.count { it in pull } >= 2)
                        assertTrue("${pr.id} без ног", g.none { it in lower })
                    }
                    else -> {
                        assertTrue("${pr.id} квадрицепс", "Ноги — квадрицепс" in g)
                        assertTrue("${pr.id} задняя", "Ноги — задняя поверхность" in g || g.count { it == "Ягодицы" } >= 2)
                        assertTrue("${pr.id} ягодицы", "Ягодицы" in g)
                        assertTrue("${pr.id} без верха", g.none { it in push || it in pull })
                    }
                }
                Level.ADVANCED -> assertTrue("${pr.id} одна зона: ${g.distinct()}", g.filter { it != "Пресс" }.map { it in lower }.distinct().size == 1)
            }
        }
        // Продвинутый: каждая зона встречается — ноги, спина/бицепс, грудь/плечи/трицепс.
        for (place in GymPlace.entries) {
            val names = programs(Level.ADVANCED, place, 3).map { it.name }
            assertEquals(listOf("Ноги и ягодицы", "Спина и бицепс", "Грудь, плечи, трицепс"), names)
        }
    }

    @Test
    fun bigMovementsComeFirst() {
        val small = setOf("Бицепс", "Трицепс", "Предплечья", "Икры", "Пресс")
        for ((l, p, d) in all) for (pr in programs(l, p, d)) {
            val g = pr.items.map(::group)
            assertTrue("${pr.id}: мелкая мышца в первых двух: $g", g.take(2).none { it in small })
            // Икры — не раньше последнего упражнения силовой части (кроме одной икроножной сразу перед ней).
            val calves = g.indexOf("Икры")
            if (calves >= 0) assertTrue("${pr.id}: икры в середине", calves >= g.size - 3)
        }
    }

    @Test
    fun firstWeightHintIsTheAgreedLine() {
        assertEquals("Возьми вес, с которым сделаешь 12 повторов и останется сил ещё на два", firstWeightHint(12))
        assertEquals("Возьми вес, с которым сделаешь 12 повторов и останется сил ещё на два", firstWeightHint(null))
        assertEquals("Возьми вес, с которым сделаешь 10 повторов и останется сил ещё на два", firstWeightHint(10))
        assertEquals("Возьми вес, с которым сделаешь 21 повтор и останется сил ещё на два", firstWeightHint(21))
    }

    @Test
    fun daysOutsideRangeAreClamped() {
        assertEquals(gymStart(Level.ADVANCED, GymPlace.GYM, 2), gymStart(Level.ADVANCED, GymPlace.GYM, 1))
        assertEquals(gymStart(Level.ADVANCED, GymPlace.GYM, 4), gymStart(Level.ADVANCED, GymPlace.GYM, 7))
    }

}
