package com.olesya.intervalrun.ui.gym

import com.olesya.intervalrun.domain.gym.GymSet
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

class GymFormatTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val ms = ZonedDateTime.of(2026, 10, 7, 18, 57, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun dates() {
        assertEquals("среда, 7 октября", GymFormat.heroDate(ms, zone))
        assertEquals("Ср, 07.10.2026", GymFormat.dayHeader(ms, zone))
        assertEquals("18:57", GymFormat.time(ms, zone))
        assertEquals("пятница", GymFormat.weekday(DayOfWeek.FRIDAY))
    }

    @Test
    fun sets() {
        assertEquals("17,5 кг × 12 повт.", GymFormat.setText(GymSet("x", 0, 17.5, 12, null, 0)))
        assertEquals("15 повт.", GymFormat.setText(GymSet("x", 0, null, 15, null, 0)))
        assertEquals("60 с", GymFormat.setText(GymSet("x", 0, null, null, 60, 0)))
    }

    @Test
    fun words() {
        assertEquals("1 тренировка", GymFormat.workouts(1))
        assertEquals("3 тренировки", GymFormat.workouts(3))
        assertEquals("5 тренировок", GymFormat.workouts(5))
        assertEquals("11 тренировок", GymFormat.workouts(11))
        assertEquals("1:05", GymFormat.clock(65))
        assertEquals("+0:05", GymFormat.clock(-5))
    }
}
