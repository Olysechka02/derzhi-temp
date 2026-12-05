package com.olesya.intervalrun.domain.gym

import com.olesya.intervalrun.domain.exercise.Exercises
import com.olesya.intervalrun.domain.model.ExerciseSet
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Правки 5, п. 12: у каждого упражнения её программ и круга после бега есть подробная техника. */
class ExerciseTechniqueTest {
    private val all = ExerciseTechniques.parse(File("src/main/assets/${ExerciseTechniques.FILE}").readText())

    private fun check(id: String) {
        val t = all[id]
        assertTrue("no technique for $id", t != null)
        t!!
        assertTrue("$id: steps", t.steps.size >= 3 && t.steps.all { it.isNotBlank() })
        assertTrue("$id: mistakes", t.mistakes.isNotEmpty())
        assertTrue("$id: breathing", t.breathing.isNotBlank())
        assertTrue("$id: muscles", t.muscles.isNotBlank())
    }

    @Test
    fun everyProgramExerciseHasTechnique() {
        GymSeed.programs.flatMap { it.items + it.abs }.map { it.exerciseId }.distinct().forEach(::check)
        // Прежнее общее плие — для старой истории.
        check(GymSeed.PLIE_OLD)
    }

    @Test
    fun everyPostRunCircuitExerciseHasTechnique() {
        ExerciseSet.entries.forEach { set ->
            var p = Exercises.initial(set)
            // Прогоняем прогрессию до конца запаса — так в круг попадут и запасные упражнения.
            val ids = mutableSetOf<String>()
            repeat(2000) {
                val s = Exercises.session(p)
                ids += (s.circuit + s.finishers + s.stretch).map { it.first.id }
                p = Exercises.afterBlockDone(p)
            }
            ids.forEach(::check)
        }
    }

    @Test
    fun noRussianTyposInKeysAndEveryEntryIsUsedOrKnown() {
        // Все ключи — id каталога или круга (нет «висящих» текстов с опечаткой в id).
        val circuit = ExerciseSet.entries.flatMap { set ->
            var p = Exercises.initial(set)
            (0 until 2000).flatMap {
                val s = Exercises.session(p)
                p = Exercises.afterBlockDone(p)
                (s.circuit + s.finishers + s.stretch).map { it.first.id }
            }
        }.toSet()
        val known = GymSeed.catalog.map { it.id }.toSet() + circuit + ExerciseLibrary.FIELD6_NO_MACHINE
        all.keys.forEach { assertTrue("unknown id $it", it in known) }
    }
}
