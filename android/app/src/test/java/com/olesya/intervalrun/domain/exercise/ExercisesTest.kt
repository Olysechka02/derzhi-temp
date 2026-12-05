package com.olesya.intervalrun.domain.exercise

import com.olesya.intervalrun.domain.model.ExerciseSet
import org.junit.Test
import org.junit.Assert.assertEquals

class ExercisesTest {
    private fun advance(p: ExerciseProgress, n: Int) = (1..n).fold(p) { acc, _ -> Exercises.afterBlockDone(acc) }

    @Test
    fun strengthInitial() {
        val s = Exercises.session(Exercises.initial(ExerciseSet.STRENGTH))
        assertEquals(2, s.rounds)
        assertEquals(4, s.circuit.size)
        assertEquals(listOf(15, 15, 15, 15), s.circuit.map { it.second })
        assertEquals(60, s.finishers.single().second)
        assertEquals(listOf(30, 30, 30), s.stretch.map { it.second })
    }

    @Test
    fun bonusAfterFour() {
        val s = Exercises.session(advance(Exercises.initial(ExerciseSet.STRENGTH), 4))
        assertEquals(listOf(17, 17, 17, 17), s.circuit.map { it.second })
        assertEquals(70, s.finishers.single().second)
    }

    @Test
    fun roundAfterPlusTen() {
        val s = Exercises.session(advance(Exercises.initial(ExerciseSet.STRENGTH), 20))
        assertEquals(3, s.rounds)
        assertEquals(listOf(15, 15, 15, 15), s.circuit.map { it.second })
        assertEquals(110, s.finishers.single().second)
    }

    @Test
    fun newExerciseAfterCap() {
        val s = Exercises.session(advance(Exercises.initial(ExerciseSet.STRENGTH), 60))
        assertEquals(5, s.circuit.size)
        assertEquals("отжимания от скамейки узким хватом", s.circuit.last().first.name)
        assertEquals(2, s.rounds)
        assertEquals(listOf(15, 15, 15, 15, 15), s.circuit.map { it.second })
        assertEquals(60 + 150, s.finishers.single().second)
    }

    @Test
    fun reserveExhausted() {
        val p = advance(Exercises.initial(ExerciseSet.STRENGTH), 60 * 5 + 8)
        assertEquals(4, p.extraAdded)
        assertEquals(4, p.rounds)
        assertEquals(14, p.bonusReps)
        val s = Exercises.session(p)
        assertEquals(8, s.circuit.size)
        assertEquals(4, s.rounds)
        assertEquals(29, s.circuit.first().second)
    }

    @Test
    fun knee3Rounds() {
        val s = Exercises.session(Exercises.initial(ExerciseSet.KNEE))
        assertEquals(3, s.rounds)
        assertEquals(listOf(15, 10, 20, 10), s.circuit.map { it.second })
        assertEquals(30, s.finishers.single().second)
    }

    @Test
    fun kneeWallSitGrowsBySeconds() {
        val p = ExerciseProgress(ExerciseSet.KNEE, doneBlocks = 8, bonusReps = 4, rounds = 3, extraAdded = 4)
        val s = Exercises.session(p)
        assertEquals(8, s.circuit.size)
        assertEquals(30 + 12, s.circuit.last().second)
        assertEquals(10 + 4, s.circuit[4].second)
        assertEquals(30 + 20, s.finishers.single().second)
    }
}

