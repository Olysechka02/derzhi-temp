package com.olesya.intervalrun.domain.onboarding

import com.olesya.intervalrun.domain.address.Address
import com.olesya.intervalrun.domain.calories.Sex
import com.olesya.intervalrun.domain.start.GymPlace
import com.olesya.intervalrun.domain.start.Level
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class OnboardingFlowTest {
    private val today = LocalDate.of(2026, 11, 29)

    private fun steps(p: Set<Pursuit>) = OnboardingFlow.pages(p).map { it.key }

    @Test
    fun sixStepsAndOneLevelScreenPerChosenActivity() {
        assertEquals(listOf("HELLO", "PURSUITS", "LEVEL:GYM", "ABOUT", "IMPORTANT", "DONE"), steps(setOf(Pursuit.GYM)))
        assertEquals(
            listOf("HELLO", "PURSUITS", "LEVEL:RUN", "LEVEL:GYM", "LEVEL:STEPPER", "ABOUT", "IMPORTANT", "DONE"),
            steps(Pursuit.entries.toSet()),
        )
        // Счётчик шагов всегда из шести, экраны уровня — один шаг «Уровень».
        val d = OnboardingDraft(pursuits = Pursuit.entries.toSet(), page = "LEVEL:STEPPER")
        assertEquals(3, OnboardingFlow.progress(d).first)
        assertEquals("Уровень · степпер", OnboardingFlow.progress(d).second)
        assertEquals(6, OnboardingFlow.progress(d.copy(page = "DONE")).first)
        assertEquals(6, OnboardingFlow.STEPS)
    }

    @Test
    fun atLeastOneActivityIsRequired() {
        val d = OnboardingDraft(page = "PURSUITS")
        assertFalse(OnboardingFlow.canAdvance(d, today))
        assertEquals(d, OnboardingFlow.next(d, today))
        assertTrue(OnboardingFlow.canAdvance(d.copy(pursuits = setOf(Pursuit.RUN)), today))
    }

    @Test
    fun levelScreensNeedTheirAnswers() {
        val run = OnboardingDraft(pursuits = setOf(Pursuit.RUN), page = "LEVEL:RUN")
        assertFalse(OnboardingFlow.canAdvance(run, today))
        assertTrue(OnboardingFlow.canAdvance(run.copy(runLevel = Level.BEGINNER), today))

        val gym = OnboardingDraft(pursuits = setOf(Pursuit.GYM), page = "LEVEL:GYM", gymLevel = Level.INTERMEDIATE)
        assertFalse("нужно ещё и место", OnboardingFlow.canAdvance(gym, today))
        assertTrue(OnboardingFlow.canAdvance(gym.copy(gymPlace = GymPlace.NO_MACHINE), today))

        val st = OnboardingDraft(pursuits = setOf(Pursuit.STEPPER), page = "LEVEL:STEPPER", stepperLevel = Level.ADVANCED)
        assertFalse("ни числа, ни «Не знаю»", OnboardingFlow.canAdvance(st, today))
        assertTrue(OnboardingFlow.canAdvance(st.copy(stepperBase = "6"), today))
        assertTrue(OnboardingFlow.canAdvance(st.copy(stepperUnknown = true), today))
        assertFalse("0 и 21 не уровни", OnboardingFlow.canAdvance(st.copy(stepperBase = "0"), today))
        assertFalse(OnboardingFlow.canAdvance(st.copy(stepperBase = "21"), today))
    }

    @Test
    fun aboutIsSkippableExceptAddressWithNoDefault() {
        val d = OnboardingDraft(page = "ABOUT", pursuits = setOf(Pursuit.RUN))
        assertNull("обращение не выбрано заранее", d.address)
        assertFalse(OnboardingFlow.canAdvance(d, today))
        assertTrue("вес, дата, пол пропущены", OnboardingFlow.canAdvance(d.copy(address = Address.MASCULINE), today))
        val ok = d.copy(address = Address.FEMININE, weight = "62,5", birth = "15.03.2002", sex = Sex.FEMALE)
        assertTrue(OnboardingFlow.canAdvance(ok, today))
        assertFalse("кривой вес не пускает", OnboardingFlow.canAdvance(ok.copy(weight = "5"), today))
        assertFalse("дата из будущего", OnboardingFlow.canAdvance(ok.copy(birth = "01.01.2030"), today))
    }

    @Test
    fun disclaimerNeedsTheCheckbox() {
        val d = OnboardingDraft(page = "IMPORTANT", pursuits = setOf(Pursuit.RUN))
        assertFalse(OnboardingFlow.canAdvance(d, today))
        assertTrue(OnboardingFlow.canAdvance(d.copy(understood = true), today))
        assertFalse("на последнем экране «Дальше» нет, есть «На главную»", OnboardingFlow.canAdvance(d.copy(page = "DONE"), today))
    }

    @Test
    fun forwardAndBackKeepAnswersAndFollowTheChosenActivities() {
        var d = OnboardingDraft(pursuits = setOf(Pursuit.RUN, Pursuit.GYM), runLevel = Level.ADVANCED, runDays = 4, gymLevel = Level.BEGINNER, gymPlace = GymPlace.GYM)
        d = OnboardingFlow.next(d, today) // HELLO -> PURSUITS
        d = OnboardingFlow.next(d, today) // -> LEVEL:RUN
        assertEquals("LEVEL:RUN", d.page)
        d = OnboardingFlow.next(d, today)
        assertEquals("LEVEL:GYM", d.page)
        d = OnboardingFlow.back(d)
        d = OnboardingFlow.back(d)
        assertEquals("PURSUITS", d.page)
        assertEquals(Level.ADVANCED, d.runLevel)
        assertEquals(4, d.runDays)
        assertEquals(GymPlace.GYM, d.gymPlace)
        assertEquals("назад с первого экрана некуда", "HELLO", OnboardingFlow.back(OnboardingFlow.back(d)).page)
    }

    @Test
    fun droppedActivityScreenFallsBackToChoice() {
        val d = OnboardingDraft(page = "LEVEL:STEPPER", pursuits = setOf(Pursuit.RUN))
        assertEquals("PURSUITS", OnboardingFlow.current(d).key)
    }

    @Test
    fun draftSurvivesSaveAndLoad() {
        val d = OnboardingDraft(
            page = "LEVEL:STEPPER", pursuits = setOf(Pursuit.RUN, Pursuit.STEPPER), runLevel = Level.INTERMEDIATE, runDays = 2,
            stepperLevel = Level.ADVANCED, stepperUnknown = true, weight = "70", birth = "01.02.1990", sex = Sex.MALE,
            address = Address.MASCULINE, understood = true,
        )
        assertEquals(d, OnboardingFlow.decode(OnboardingFlow.encode(d)))
        assertNull(OnboardingFlow.decode(null))
        assertNull(OnboardingFlow.decode("{не json"))
    }

    @Test
    fun levelCardsAreThreePerActivityWithPlainTexts() {
        Pursuit.entries.forEach { p ->
            val cards = OnboardingFlow.cards(p)
            assertEquals(listOf(Level.BEGINNER, Level.INTERMEDIATE, Level.ADVANCED), cards.map { it.level })
            cards.forEach { c ->
                assertTrue(c.forWhom.isNotBlank() && c.first.isNotBlank())
                assertFalse("без восклицательных знаков: ${c.forWhom} ${c.first}", "!" in c.forWhom + c.first)
            }
        }
        val texts = listOf(OnboardingFlow.IMPORTANT_TEXT, OnboardingFlow.HELLO_LINES.joinToString(), OnboardingFlow.WHY_WEIGHT, OnboardingFlow.WHY_BIRTH, OnboardingFlow.WHY_SEX, OnboardingFlow.WHY_ADDRESS)
        texts.forEach { t -> assertFalse(t, "!" in t) }
        // Тексты уровней без рода: в них нет прошедшего времени на «-ла» / «-л» в адрес человека.
        val all = Pursuit.entries.flatMap { OnboardingFlow.cards(it) }.joinToString(" ") { it.forWhom + " " + it.first }
        listOf("пробовала", "занималась", "бегала", "ходила", "делала").forEach { assertFalse(it, it in all) }
    }

    @Test
    fun firstWeekListsRunGymAndStepper() {
        val run = OnboardingDraft(pursuits = setOf(Pursuit.RUN), runLevel = Level.BEGINNER)
        val runLines = OnboardingFlow.firstWeek(run)
        assertEquals(3, runLines.size)
        assertTrue(runLines.all { it.title.startsWith("Бег") })
        assertTrue(runLines.first().detail.contains("Неделя 1"))

        val run2 = OnboardingFlow.firstWeek(OnboardingDraft(pursuits = setOf(Pursuit.RUN), runLevel = Level.INTERMEDIATE, runDays = 2))
        assertEquals("две пробежки в неделю", 2, run2.size)

        val gym = OnboardingFlow.firstWeek(
            OnboardingDraft(pursuits = setOf(Pursuit.GYM), gymLevel = Level.INTERMEDIATE, gymPlace = GymPlace.NO_MACHINE, gymDays = 3),
        )
        assertEquals(listOf("Зал · Верх", "Зал · Низ", "Зал · в неделю"), gym.map { it.title })
        assertEquals("3 тренировки, программы идут по очереди", gym.last().detail)

        val known = OnboardingFlow.firstWeek(OnboardingDraft(pursuits = setOf(Pursuit.STEPPER), stepperLevel = Level.INTERMEDIATE, stepperBase = "6"))
        assertEquals("Степпер", known.single().title)
        assertTrue(known.single().detail.startsWith("неделя 2"))

        val unknown = OnboardingFlow.firstWeek(OnboardingDraft(pursuits = setOf(Pursuit.STEPPER), stepperLevel = Level.ADVANCED, stepperUnknown = true))
        assertEquals("Степпер · пробный блок", unknown.single().title)

        val all = OnboardingFlow.firstWeek(
            OnboardingDraft(
                pursuits = Pursuit.entries.toSet(), runLevel = Level.ADVANCED, runDays = 3, gymLevel = Level.BEGINNER, gymPlace = GymPlace.GYM,
                stepperLevel = Level.BEGINNER, stepperBase = "5",
            ),
        )
        assertTrue(all.any { it.title.startsWith("Бег") } && all.any { it.title.startsWith("Зал") } && all.any { it.title.startsWith("Степпер") })
        assertNotNull(all)
    }
}
