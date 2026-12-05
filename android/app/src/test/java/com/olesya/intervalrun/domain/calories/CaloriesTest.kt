package com.olesya.intervalrun.domain.calories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class CaloriesTest {
    private val now = LocalDate.of(2026, 11, 28)

    @Test
    fun keytel_female_by_hand() {
        // (-20.4022 + 0.4472*150 - 0.1263*60 + 0.074*30) / 4.184 = 9.8757 ккал/мин; x 40 мин = 395.03
        assertEquals(395.03, Calories.keytel(Sex.FEMALE, 30, 60.0, 150, 40.0), 0.05)
    }

    @Test
    fun keytel_male_by_hand() {
        // (-55.0969 + 0.6309*150 + 0.1988*70 + 0.2017*30) / 4.184 = 14.2224 ккал/мин; x 40 = 568.9
        assertEquals(568.9, Calories.keytel(Sex.MALE, 30, 70.0, 150, 40.0), 0.1)
    }

    @Test
    fun keytel_unknown_sex_is_mean_of_both() {
        val f = Calories.keytel(Sex.FEMALE, 30, 65.0, 140, 30.0)
        val m = Calories.keytel(Sex.MALE, 30, 65.0, 140, 30.0)
        assertEquals((f + m) / 2, Calories.keytel(null, 30, 65.0, 140, 30.0), 1e-9)
    }

    @Test
    fun keytel_never_negative() {
        assertEquals(0.0, Calories.keytel(Sex.MALE, 20, 50.0, 60, 30.0), 1e-9)
    }

    @Test
    fun met_formula() {
        assertEquals(240.0, Calories.met(60.0, 4.0, 3600), 1e-9)
        assertEquals(300.0, Calories.met(60.0, 10.0, 1800), 1e-9)
    }

    @Test
    fun run_met_follows_speed() {
        assertEquals(10.0, Calories.runMet(360), 1e-9) // 6:00/км = 10 км/ч
        assertEquals(6.0, Calories.runMet(900), 1e-9) // очень медленно: нижняя граница
        assertEquals(16.0, Calories.runMet(150), 1e-9) // очень быстро: верхняя граница
        assertEquals(Calories.RUN_MET_DEFAULT, Calories.runMet(null), 1e-9)
    }

    @Test
    fun round_to_ten() {
        assertEquals(400, Calories.roundTo10(395.03))
        assertEquals(340, Calories.roundTo10(341.0))
        assertEquals(350, Calories.roundTo10(345.0))
        assertEquals(0, Calories.roundTo10(4.9))
    }

    @Test
    fun age_from_birth_date() {
        assertEquals(24, Calories.age(LocalDate.of(2002, 3, 15), now))
        assertEquals(22, Calories.age(LocalDate.of(2003, 11, 29), now)) // день рождения завтра
        assertEquals(Calories.AGE_DEFAULT, Calories.age(null, now))
    }

    @Test
    fun no_weight_no_estimate() {
        val e = Calories.estimate(Profile(null, null, null), Activity.RUN, 1800, avgPulse = 150, paceSecPerKm = 360, today = now)
        assertNull(e)
    }

    @Test
    fun with_pulse_uses_keytel() {
        val p = Profile(60.0, LocalDate.of(1996, 11, 28), Sex.FEMALE) // ровно 30 лет
        assertEquals(400, Calories.estimate(p, Activity.RUN, 2400, avgPulse = 150, paceSecPerKm = null, today = now))
    }

    @Test
    fun without_pulse_uses_met() {
        val p = Profile(60.0, null, null)
        // бег 6:00/км, 30 мин: MET 10 x 60 x 0,5 = 300
        assertEquals(300, Calories.estimate(p, Activity.RUN, 1800, avgPulse = null, paceSecPerKm = 360, today = now))
        // зал 60 мин: MET 4,0 x 60 x 1 = 240
        assertEquals(240, Calories.estimate(p, Activity.GYM, 3600, avgPulse = null, paceSecPerKm = null, today = now))
        // степпер ровно 30 мин: MET 8,0 x 60 x 0,5 = 240; с пиками 9,0 = 270
        assertEquals(240, Calories.estimate(p, Activity.STEPPER, 1800, null, null, today = now))
        assertEquals(270, Calories.estimate(p, Activity.STEPPER_PEAKS, 1800, null, null, today = now))
    }

    @Test
    fun implausible_pulse_falls_back_to_met() {
        val p = Profile(60.0, null, null)
        assertEquals(240, Calories.estimate(p, Activity.GYM, 3600, avgPulse = 300, paceSecPerKm = null, today = now))
    }

    @Test
    fun zero_duration_is_null() {
        assertNull(Calories.estimate(Profile(60.0, null, null), Activity.GYM, 0, null, null, today = now))
    }

    @Test
    fun text_formats() {
        assertEquals("≈ 340 ккал", Calories.text(340))
        assertEquals("Укажи вес в настройках", Calories.text(null))
    }

    @Test
    fun profile_validation() {
        assertEquals(65.5, Calories.parseWeight("65,5")!!, 1e-9)
        assertNull(Calories.parseWeight("5"))
        assertNull(Calories.parseWeight("abc"))
        assertNull(Calories.parseWeight("400"))
        assertEquals(LocalDate.of(2002, 3, 15), Calories.parseBirth("15.03.2002", now))
        assertNull(Calories.parseBirth("31.02.2002", now))
        assertNull(Calories.parseBirth("15.03.2099", now))
    }
}
