package com.olesya.intervalrun.ui.onboarding

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.domain.address.Address
import com.olesya.intervalrun.domain.address.Addressing
import com.olesya.intervalrun.domain.onboarding.Pursuit
import com.olesya.intervalrun.domain.start.GymPlace
import com.olesya.intervalrun.domain.start.Level
import com.olesya.intervalrun.ui.home.HomePrefs
import com.olesya.intervalrun.ui.home.HomeTab
import com.olesya.intervalrun.ui.setup.AddressPrefs
import com.olesya.intervalrun.ui.setup.ProfilePrefs
import com.olesya.intervalrun.ui.setup.SetupPrefs
import com.olesya.intervalrun.ui.setup.StepperPrefs
import com.olesya.intervalrun.ui.theme.IntervalTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Вход с нуля с хранилищем: черновик переживает смерть процесса, конец входа пишет всё разом и больше не показывается. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h1200dp-xhdpi")
class OnboardingRouteTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private var generation by mutableIntStateOf(0)
    private var finished = 0

    private fun show() {
        rule.setContent {
            IntervalTheme {
                // Новое «поколение» = новая композиция: так выглядит запуск после смерти процесса (в памяти ничего нет).
                key(generation) { OnboardingRoute(onFinished = { finished++ }) }
            }
        }
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    @Test
    fun processDeathResumesOnTheSameScreenWithAnswers() {
        show()
        tap(ONB_NEXT_TAG)
        tap(pursuitTag(Pursuit.GYM))
        tap(ONB_NEXT_TAG)
        tap(levelCardTag(Level.INTERMEDIATE))
        tap(gymPlaceTag(GymPlace.NO_MACHINE))
        tap(daysTag(Pursuit.GYM, 4))

        generation++ // процесс убит, приложение открыто заново
        rule.waitForIdle()

        rule.onNodeWithTag(ONB_PROGRESS_TAG).assertTextContains("Шаг 3 из 6", substring = true)
        rule.onNodeWithTag(levelCardTag(Level.INTERMEDIATE)).assertIsSelected()
        rule.onNodeWithTag(gymPlaceTag(GymPlace.NO_MACHINE)).assertIsSelected()
        rule.onNodeWithTag(daysTag(Pursuit.GYM, 4)).assertIsSelected()
        // Дальше можно идти как обычно, и ещё одна «смерть» на следующем экране снова возвращает на него.
        tap(ONB_NEXT_TAG)
        tap(addressTag(Address.MASCULINE))
        generation++
        rule.waitForIdle()
        rule.onNodeWithTag(ONB_PROGRESS_TAG).assertTextContains("Шаг 4 из 6", substring = true)
        rule.onNodeWithTag(addressTag(Address.MASCULINE)).assertIsSelected()
        assertTrue(OnboardingPrefs.needed(ctx, seedOwner = false))
    }

    @Test
    fun finishWritesEverythingOnceAndOnboardingNeverShowsAgain() {
        show()
        tap(ONB_NEXT_TAG)
        Pursuit.entries.forEach { tap(pursuitTag(it)) }
        tap(ONB_NEXT_TAG)
        tap(levelCardTag(Level.BEGINNER)) // бег
        tap(ONB_NEXT_TAG)
        tap(levelCardTag(Level.INTERMEDIATE)) // зал
        tap(gymPlaceTag(GymPlace.GYM))
        tap(daysTag(Pursuit.GYM, 3))
        tap(ONB_NEXT_TAG)
        tap(levelCardTag(Level.ADVANCED)) // степпер, «Не знаю»
        tap(STEPPER_UNKNOWN_TAG)
        tap(ONB_NEXT_TAG)
        tap(addressTag(Address.MASCULINE))
        tap(sexTag(com.olesya.intervalrun.domain.calories.Sex.MALE))
        tap(ONB_NEXT_TAG)
        tap(ONB_UNDERSTOOD_TAG)
        tap(ONB_NEXT_TAG)
        assertTrue(OnboardingPrefs.needed(ctx, seedOwner = false)) // пока не нажато «На главную»
        tap(ONB_FINISH_TAG)
        rule.waitUntil(10_000) { finished == 1 }

        val app = ctx as IntervalApp
        runBlocking {
            assertEquals(3, app.repository.queue().first().count { it.doneWorkoutId == null && it.plan.runWalkSession != null })
            assertEquals(listOf("Верх", "Низ"), app.gymRepository.programs().first().map { it.name })
            assertNotNull(app.gymRepository.stepperProgressFlow().first())
        }
        assertEquals(HomeTab.entries.toSet(), HomePrefs.enabledTabs(ctx))
        assertEquals(HomeTab.RUN, HomePrefs.tab(ctx))
        assertEquals(Address.MASCULINE, AddressPrefs.get(ctx))
        assertEquals(Address.MASCULINE, Addressing.current)
        assertEquals(com.olesya.intervalrun.domain.calories.Sex.MALE, ProfilePrefs.load(ctx).sex)
        assertTrue("первая тренировка степпера пробная", StepperPrefs.trialFirst(ctx))
        assertTrue(SetupPrefs.isDone(ctx))
        assertTrue(OnboardingPrefs.isDone(ctx))
        assertFalse(OnboardingPrefs.needed(ctx, seedOwner = false))
        assertEquals(null, OnboardingPrefs.draft(ctx))
        Addressing.current = Address.FEMININE
    }
}
