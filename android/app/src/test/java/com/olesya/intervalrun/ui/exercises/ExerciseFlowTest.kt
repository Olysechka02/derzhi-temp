package com.olesya.intervalrun.ui.exercises

import com.olesya.intervalrun.domain.exercise.Exercises
import com.olesya.intervalrun.domain.model.ExerciseSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseFlowTest {
    private val session = Exercises.session(Exercises.initial(ExerciseSet.STRENGTH))

    @Test fun stepsAreRoundsThenFinishersThenStretch() {
        val steps = buildSteps(session)
        val c = session.circuit.size
        assertEquals(c * session.rounds + session.finishers.size + session.stretch.size, steps.size)
        assertEquals(Phase.CIRCUIT, steps.first().phase)
        assertEquals(1, steps.first().round)
        assertEquals(session.rounds, steps[c * session.rounds - 1].round)
        assertEquals(Phase.FINISHER, steps[c * session.rounds].phase)
        assertEquals(Phase.STRETCH, steps.last().phase)
    }

    @Test fun countedOnlyWhenAllCircuitStepsDone() {
        val steps = buildSteps(session)
        val firstAfter = steps.indexOfFirst { it.phase != Phase.CIRCUIT }
        assertTrue(roundsCompleted(steps, firstAfter, emptySet()))
        assertFalse(roundsCompleted(steps, firstAfter - 1, emptySet()))
        assertFalse(roundsCompleted(steps, firstAfter, setOf(2)))
        // пропуск финишера/растяжки не мешает
        assertTrue(roundsCompleted(steps, steps.size, setOf(firstAfter, steps.lastIndex)))
    }

    @Test fun restOnlyBetweenRounds() {
        val steps = buildSteps(session)
        val c = session.circuit.size
        // Перед вторым кругом — отдых; перед первым, внутри круга и перед финишером — нет.
        assertFalse(restBefore(steps, 0))
        assertFalse(restBefore(steps, 1))
        assertTrue(restBefore(steps, c))
        assertFalse(restBefore(steps, c + 1))
        assertFalse(restBefore(steps, c * session.rounds))
        assertFalse(restBefore(steps, steps.size))
        assertEquals(60, CIRCUIT_REST_SEC)
    }

    @Test fun circuitSetsCountDoneNotSkipped() {
        val steps = buildSteps(session)
        val c = session.circuit.size
        assertEquals(0, circuitSetsDone(steps, 0, emptySet()))
        assertEquals(c + 1, circuitSetsDone(steps, c + 1, emptySet()))
        assertEquals(c, circuitSetsDone(steps, c + 1, setOf(1)))
        // «После кругов» — тоже подходы (правки 6), растяжка — нет.
        assertEquals(c * session.rounds + session.finishers.size, circuitSetsDone(steps, steps.size, emptySet()))
    }
}
