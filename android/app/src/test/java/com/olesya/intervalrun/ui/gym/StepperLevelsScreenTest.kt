package com.olesya.intervalrun.ui.gym

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.olesya.intervalrun.domain.gym.stepper.PulseLimits
import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.domain.gym.stepper.StepperRunner
import com.olesya.intervalrun.domain.gym.stepper.StepperTrial
import com.olesya.intervalrun.domain.gym.stepper.setWeek
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Программа степпера»: базовый уровень, «Подобрать уровень», пороги пульса; «Хватит» в пробном блоке. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class StepperLevelsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun baseLevelFindLevelAndLimitsAreEditable() {
        var progress by mutableStateOf(StepperProgress())
        var limits by mutableStateOf(PulseLimits(149, 155))
        var manual by mutableStateOf(false)
        var finds = 0
        rule.setContent {
            IntervalTheme {
                StepperProgramScreen(
                    progress = progress, onBack = {}, onSetWeek = {}, onSaveManual = {}, onReset = {},
                    onSetBase = { progress = progress.copy(baseLevel = it) },
                    onFindLevel = { finds++ },
                    limits = limits, limitsManual = manual,
                    onSetLimits = { limits = it; manual = true },
                    onResetLimits = { limits = PulseLimits(149, 155); manual = false },
                )
            }
        }
        rule.onNodeWithTag(stepperProgramValueTag("base")).performScrollTo().assertTextEquals("Уровень 6")
        rule.onNodeWithTag(stepperProgramPlusTag("base")).performScrollTo().performClick()
        rule.onNodeWithTag(stepperProgramValueTag("base")).assertTextEquals("Уровень 7")
        rule.onNodeWithTag(stepperProgramMinusTag("base")).performClick()
        rule.onNodeWithTag(stepperProgramMinusTag("base")).performClick()
        rule.onNodeWithTag(stepperProgramValueTag("base")).assertTextEquals("Уровень 5")
        rule.onNodeWithTag(STEPPER_PROGRAM_FIND_TAG).performScrollTo().performClick()
        assertEquals(1, finds)
        // Пороги: расчёт, потом вручную, потом «Сбросить к расчёту».
        rule.onNodeWithTag(stepperProgramValueTag("pulseok")).performScrollTo().assertTextEquals("149")
        rule.onNodeWithTag(stepperProgramValueTag("pulsefail")).assertTextEquals("155")
        rule.onNodeWithTag(STEPPER_PROGRAM_LIMITS_RESET_TAG).performScrollTo().assertIsNotEnabled()
        rule.onNodeWithTag(stepperProgramPlusTag("pulseok")).performScrollTo().performClick()
        rule.onNodeWithTag(stepperProgramValueTag("pulseok")).assertTextEquals("150")
        rule.onNodeWithTag(STEPPER_PROGRAM_LIMITS_NOTE_TAG).assertTextEquals("Пороги заданы вручную.")
        rule.onNodeWithTag(STEPPER_PROGRAM_LIMITS_RESET_TAG).assertIsEnabled().performClick()
        rule.onNodeWithTag(stepperProgramValueTag("pulseok")).assertTextEquals("149")
    }

    @Test
    fun trialBlockShowsEnoughButtonInsteadOfHoldToFinish() {
        var done = 0
        val now = 1_000_000L
        val runner = StepperRunner(StepperTrial.plan, now)
        runner.tick(now + 1000)
        val snap = runner.snapshot(now + 1000)
        rule.setContent {
            IntervalTheme {
                StepperScreen(
                    plan = StepperTrial.plan, stage = "", snapshot = snap, onBack = {}, onStart = {}, startEnabled = true,
                    onPause = {}, onResume = {}, onFinish = { done++ },
                    progress = setWeek(1), onSetWeek = {},
                )
            }
        }
        rule.onNodeWithTag(STEPPER_ENOUGH_TAG).performClick()
        assertEquals(1, done)
        rule.onNodeWithTag(STEPPER_FINISH_TAG).assertDoesNotExistCompat()
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExistCompat() {
        assertTrue(runCatching { assertExists() }.isFailure)
    }
}
