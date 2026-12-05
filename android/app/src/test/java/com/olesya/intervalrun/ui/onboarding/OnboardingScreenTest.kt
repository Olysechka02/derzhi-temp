package com.olesya.intervalrun.ui.onboarding

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.olesya.intervalrun.domain.address.Address
import com.olesya.intervalrun.domain.calories.Sex
import com.olesya.intervalrun.domain.onboarding.OnboardingDraft
import com.olesya.intervalrun.domain.onboarding.OnboardingFlow
import com.olesya.intervalrun.domain.onboarding.Pursuit
import com.olesya.intervalrun.domain.start.GymPlace
import com.olesya.intervalrun.domain.start.Level
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Шесть экранов входа с нуля: все пути, «Назад» с сохранением ответов, пропуск профиля. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h1200dp-xhdpi")
class OnboardingScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var draft by mutableStateOf(OnboardingDraft())
    private var finished = 0

    private fun show(initial: OnboardingDraft = OnboardingDraft()) {
        draft = initial
        finished = 0
        rule.setContent {
            IntervalTheme {
                OnboardingScreen(draft, onDraft = { draft = it }, onFinish = { finished++ }, today = LocalDate.of(2026, 11, 29))
            }
        }
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    private fun next() = tap(ONB_NEXT_TAG)

    private fun progress() = rule.onNodeWithTag(ONB_PROGRESS_TAG)

    private fun finishAbout(address: Address = Address.FEMININE) {
        tap(addressTag(address))
        next()
        tap(ONB_UNDERSTOOD_TAG)
        next()
    }

    @Test
    fun helloExplainsAndLocalData() {
        show()
        rule.onNodeWithText("Данные хранятся только на твоём телефоне.").assertIsDisplayed()
        progress().assertTextContains("Шаг 1 из 6", substring = true)
        rule.onNodeWithTag(ONB_BACK_TAG).assertDoesNotExistCompat()
        next()
        progress().assertTextContains("Шаг 2 из 6", substring = true)
    }

    @Test
    fun singleActivityRunBeginnerWalksSixStepsToHome() {
        show()
        next()
        rule.onNodeWithTag(ONB_NEXT_TAG).assertIsNotEnabled() // ни одной тренировки — дальше нельзя
        tap(pursuitTag(Pursuit.RUN))
        rule.onNodeWithTag(ONB_NEXT_TAG).assertIsEnabled()
        next()
        progress().assertTextContains("Шаг 3 из 6", substring = true)
        rule.onNodeWithTag(ONB_NEXT_TAG).assertIsNotEnabled() // уровень не выбран
        tap(levelCardTag(Level.BEGINNER))
        next()
        progress().assertTextContains("Шаг 4 из 6", substring = true)
        tap(addressTag(Address.MASCULINE))
        next() // вес, дата и пол пропущены
        progress().assertTextContains("Шаг 5 из 6", substring = true)
        rule.onNodeWithTag(ONB_NEXT_TAG).assertIsNotEnabled() // без «Понятно» дальше нельзя
        tap(ONB_UNDERSTOOD_TAG)
        next()
        progress().assertTextContains("Шаг 6 из 6", substring = true)
        rule.onNodeWithTag("${ONB_WEEK_TAG}_0").assertIsDisplayed()
        rule.onNodeWithTag("${ONB_WEEK_TAG}_2").assertExistsCompat()
        tap(ONB_FINISH_TAG)
        assertEquals(1, finished)
        assertEquals(Level.BEGINNER, draft.runLevel)
        assertNull(draft.weight.takeIf { it.isNotBlank() })
        assertEquals(Address.MASCULINE, draft.address)
    }

    @Test
    fun allThreeActivitiesWithEachQuestion() {
        show()
        next()
        Pursuit.entries.forEach { tap(pursuitTag(it)) }
        next()
        // Бег: средний, 4 раза в неделю.
        progress().assertTextContains("Уровень · бег", substring = true)
        tap(levelCardTag(Level.INTERMEDIATE))
        tap(daysTag(Pursuit.RUN, 4))
        next()
        // Зал: продвинутый, без тренажёров, 2 раза.
        progress().assertTextContains("Уровень · зал", substring = true)
        tap(levelCardTag(Level.ADVANCED))
        rule.onNodeWithTag(ONB_NEXT_TAG).assertIsNotEnabled() // место не выбрано
        tap(gymPlaceTag(GymPlace.NO_MACHINE))
        tap(daysTag(Pursuit.GYM, 2))
        next()
        // Степпер: средний, уровень числом.
        progress().assertTextContains("Уровень · степпер", substring = true)
        tap(levelCardTag(Level.INTERMEDIATE))
        rule.onNodeWithTag(ONB_NEXT_TAG).assertIsNotEnabled() // ни числа, ни «Не знаю»
        rule.onNodeWithTag(STEPPER_BASE_TAG).performTextInput("7")
        rule.waitForIdle()
        next()
        finishAbout()
        assertEquals(Level.INTERMEDIATE, draft.runLevel)
        assertEquals(4, draft.runDays)
        assertEquals(Level.ADVANCED, draft.gymLevel)
        assertEquals(GymPlace.NO_MACHINE, draft.gymPlace)
        assertEquals(2, draft.gymDays)
        assertEquals("7", draft.stepperBase)
        assertFalse(draft.stepperUnknown)
        // Готово: бег (две тренировки недели), зал (две программы и строка недели), степпер.
        rule.onNodeWithText("Зал · Спина и бицепс").assertExistsCompat()
        rule.onNodeWithText("Степпер").assertExistsCompat()
    }

    @Test
    fun stepperDontKnowMakesTheFirstWorkoutATrial() {
        show(OnboardingDraft(page = "LEVEL:STEPPER", pursuits = setOf(Pursuit.STEPPER)))
        tap(levelCardTag(Level.ADVANCED))
        rule.onNodeWithTag(STEPPER_BASE_TAG).performTextInput("9")
        tap(STEPPER_UNKNOWN_TAG) // «Не знаю» сбрасывает число
        assertTrue(draft.stepperUnknown)
        assertEquals("", draft.stepperBase)
        rule.onNodeWithText(OnboardingFlow.STEPPER_UNKNOWN_HINT).assertExistsCompat()
        next()
        finishAbout()
        rule.onNodeWithText("Степпер · пробный блок").assertExistsCompat()
        // Ввод числа снимает «Не знаю».
    }

    @Test
    fun typingANumberClearsDontKnow() {
        show(OnboardingDraft(page = "LEVEL:STEPPER", pursuits = setOf(Pursuit.STEPPER), stepperLevel = Level.BEGINNER, stepperUnknown = true))
        rule.onNodeWithTag(STEPPER_BASE_TAG).performTextInput("6")
        rule.waitForIdle()
        assertFalse(draft.stepperUnknown)
        assertEquals("6", draft.stepperBase)
    }

    @Test
    fun profileCanBeSkippedOrFilledAndBadValuesBlock() {
        show(OnboardingDraft(page = "ABOUT", pursuits = setOf(Pursuit.RUN), runLevel = Level.BEGINNER))
        rule.onNodeWithTag(ONB_NEXT_TAG).assertIsNotEnabled() // обращения нет
        // По одной строке «зачем» у каждого поля.
        rule.onNodeWithText(OnboardingFlow.WHY_WEIGHT).assertExistsCompat()
        rule.onNodeWithText(OnboardingFlow.WHY_BIRTH).assertExistsCompat()
        rule.onNodeWithText(OnboardingFlow.WHY_SEX).assertExistsCompat()
        rule.onNodeWithText(OnboardingFlow.WHY_ADDRESS).assertExistsCompat()
        tap(addressTag(Address.FEMININE))
        rule.onNodeWithTag(ONB_NEXT_TAG).assertIsEnabled()
        rule.onNodeWithTag(ONB_WEIGHT_TAG).performTextInput("5")
        rule.waitForIdle()
        rule.onNodeWithTag(ONB_NEXT_TAG).assertIsNotEnabled() // 5 кг — не вес
        rule.onNodeWithTag(ONB_WEIGHT_TAG).performTextInput("5")
        rule.waitForIdle()
        assertEquals("55", draft.weight)
        rule.onNodeWithTag(ONB_NEXT_TAG).assertIsEnabled()
        rule.onNodeWithTag(ONB_BIRTH_TAG).performTextInput("15.03.2002")
        tap(sexTag(Sex.FEMALE))
        rule.waitForIdle()
        assertEquals("15.03.2002", draft.birth)
        assertEquals(Sex.FEMALE, draft.sex)
        next()
        progress().assertTextContains("Шаг 5 из 6", substring = true)
    }

    @Test
    fun noAddressIsPreselected() {
        show(OnboardingDraft(page = "ABOUT", pursuits = setOf(Pursuit.RUN)))
        Address.entries.forEach { a ->
            rule.onNodeWithTag(addressTag(a))
            assertNull(draft.address)
        }
    }

    @Test
    fun backKeepsEveryAnswerOnEveryScreen() {
        show()
        next()
        tap(pursuitTag(Pursuit.RUN)); tap(pursuitTag(Pursuit.GYM))
        next()
        tap(levelCardTag(Level.ADVANCED)); tap(daysTag(Pursuit.RUN, 2))
        next()
        tap(levelCardTag(Level.INTERMEDIATE)); tap(gymPlaceTag(GymPlace.GYM)); tap(daysTag(Pursuit.GYM, 4))
        next()
        tap(addressTag(Address.MASCULINE))
        rule.onNodeWithTag(ONB_WEIGHT_TAG).performTextInput("70")
        next()
        tap(ONB_UNDERSTOOD_TAG)
        // Обратно до самого начала: ни один ответ не пропал.
        repeat(5) { tap(ONB_BACK_TAG) }
        progress().assertTextContains("Шаг 1 из 6", substring = true)
        assertEquals(setOf(Pursuit.RUN, Pursuit.GYM), draft.pursuits)
        assertEquals(Level.ADVANCED, draft.runLevel)
        assertEquals(2, draft.runDays)
        assertEquals(Level.INTERMEDIATE, draft.gymLevel)
        assertEquals(GymPlace.GYM, draft.gymPlace)
        assertEquals(4, draft.gymDays)
        assertEquals("70", draft.weight)
        assertEquals(Address.MASCULINE, draft.address)
        assertTrue(draft.understood)
        // И снова вперёд: выбранное на экранах отмечено.
        next(); next()
        rule.onNodeWithTag(levelCardTag(Level.ADVANCED)).assertIsSelected()
        rule.onNodeWithTag(daysTag(Pursuit.RUN, 2)).assertIsSelected()
        tap(ONB_BACK_TAG)
        rule.onNodeWithTag(pursuitTag(Pursuit.GYM)).assertExistsCompat()
        progress().assertTextContains("Шаг 2 из 6", substring = true)
    }

    @Test
    fun untickingAnActivityDropsItsScreen() {
        show()
        next()
        tap(pursuitTag(Pursuit.RUN)); tap(pursuitTag(Pursuit.STEPPER))
        next()
        tap(levelCardTag(Level.BEGINNER))
        tap(ONB_BACK_TAG)
        tap(pursuitTag(Pursuit.STEPPER)) // сняла степпер
        next()
        next()
        // После бега сразу «О тебе»: экрана степпера больше нет.
        progress().assertTextContains("Шаг 4 из 6", substring = true)
        rule.onNodeWithTag(ONB_PROGRESS_TAG).assertTextEquals("Шаг 4 из 6 · О тебе")
    }

    @Test
    fun noExclamationMarksAnywhereOnTheScreens() {
        val d = OnboardingDraft(
            pursuits = Pursuit.entries.toSet(), runLevel = Level.BEGINNER, gymLevel = Level.BEGINNER, gymPlace = GymPlace.GYM,
            stepperLevel = Level.BEGINNER, stepperBase = "5", address = Address.FEMININE, understood = true,
        )
        show(d)
        listOf("HELLO", "PURSUITS", "LEVEL:RUN", "LEVEL:GYM", "LEVEL:STEPPER", "ABOUT", "IMPORTANT", "DONE").forEach { key ->
            draft = d.copy(page = key)
            rule.waitForIdle()
            rule.onNodeWithText("!", substring = true).assertDoesNotExistCompat()
        }
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExistCompat() = assertDoesNotExist()
private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsCompat() = assertExists()
