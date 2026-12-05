package com.olesya.intervalrun.ui.hr

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.olesya.intervalrun.domain.gym.stepper.Feel
import com.olesya.intervalrun.domain.gym.stepper.StepperBlock
import com.olesya.intervalrun.domain.gym.stepper.StepperPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.domain.hr.HrChip
import com.olesya.intervalrun.domain.hr.SeenDevice
import com.olesya.intervalrun.hr.HrPrefs
import com.olesya.intervalrun.ui.gym.STEPPER_LEAVE_CONFIRM_TAG
import com.olesya.intervalrun.ui.gym.STEPPER_NEXT_TAG
import com.olesya.intervalrun.ui.gym.STEPPER_PULSE_TAG
import com.olesya.intervalrun.ui.gym.STEPPER_BACK_TAG
import com.olesya.intervalrun.ui.gym.STEPPER_WATCH_PULSE_TAG
import com.olesya.intervalrun.ui.gym.StepperAfterScreen
import com.olesya.intervalrun.ui.gym.stepperFeelTag
import com.olesya.intervalrun.ui.setup.HR_CONNECT_TAG
import com.olesya.intervalrun.ui.setup.HR_FORGET_TAG
import com.olesya.intervalrun.ui.setup.HR_STATUS_TAG
import com.olesya.intervalrun.ui.setup.HrSettingsScreen
import com.olesya.intervalrun.ui.setup.hrFoundTag
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class HrScreensTest {
    @get:Rule
    val rule = createComposeRule()

    private val w1 = StepperPlan.forWeek(1)

    private fun block(avg: Int? = null, max: Int? = null) = StepperBlock(
        id = 5, sessionId = 7, startedAtMs = 0, endedAtMs = 22 * 60_000L, plan = w1,
        actual = w1.segments.map { it.seconds }, feel = null, avgPulse = avg,
        pulseUnknown = false, skipped = false, answered = false, maxPulse = max,
    )

    private data class Answer(val feel: Feel?, val pulse: Int?, val unknown: Boolean)

    @Test
    fun stepperWithWatchPulseAsksOnlyFeel() {
        var answer: Answer? = null
        rule.setContent {
            IntervalTheme {
                StepperAfterScreen(block(145, 150), StepperProgress(), readOnly = false, onAnswer = { f, p, u -> answer = Answer(f, p, u) }, onLeave = {})
            }
        }
        rule.onNodeWithTag(STEPPER_WATCH_PULSE_TAG).assertTextContains("Пульс с часов: средний 145, макс 150")
        rule.onNodeWithTag(STEPPER_PULSE_TAG).assertDoesNotExist()
        rule.onNodeWithTag(stepperFeelTag(Feel.EASY)).performScrollTo().performClick()
        rule.onNodeWithTag(STEPPER_NEXT_TAG).performClick()
        assertEquals(Answer(Feel.EASY, 145, false), answer)
    }

    @Test
    fun leavingWithWatchPulseKeepsPulse() {
        var answer: Answer? = null
        rule.setContent {
            IntervalTheme {
                StepperAfterScreen(block(145, 150), StepperProgress(), readOnly = false, onAnswer = { f, p, u -> answer = Answer(f, p, u) }, onLeave = {})
            }
        }
        rule.onNodeWithTag(STEPPER_BACK_TAG).performClick()
        rule.onNodeWithText("Не отмечать").assertIsDisplayed()
        rule.onNodeWithTag(STEPPER_LEAVE_CONFIRM_TAG).performClick()
        assertEquals(Answer(null, 145, false), answer)
    }

    @Test
    fun littlePulseIsPrefilledSuggestion() {
        var answer: Answer? = null
        rule.setContent {
            IntervalTheme {
                StepperAfterScreen(
                    block(), StepperProgress(), readOnly = false, onAnswer = { f, p, u -> answer = Answer(f, p, u) }, onLeave = {},
                    suggestedPulse = 138,
                )
            }
        }
        rule.onNodeWithTag(STEPPER_WATCH_PULSE_TAG).assertDoesNotExist()
        rule.onNodeWithTag(STEPPER_PULSE_TAG).assertTextContains("138")
        rule.onNodeWithTag(stepperFeelTag(Feel.NORMAL)).performScrollTo().performClick()
        rule.onNodeWithTag(STEPPER_NEXT_TAG).performClick()
        assertEquals(Answer(Feel.NORMAL, 138, false), answer)
    }

    @Test
    fun chipStates() {
        rule.setContent {
            IntervalTheme {
                androidx.compose.foundation.layout.Column {
                    HrLiveChip(chip = HrChip.Hidden)
                    HrLiveChip(chip = HrChip.Bpm(148))
                }
            }
        }
        rule.onNodeWithTag(HR_CHIP_TAG).assertTextContains("♥ 148")
    }

    @Test
    fun settingsListPickAndForget() {
        var picked: SeenDevice? = null
        var connect = 0
        rule.setContent {
            IntervalTheme {
                HrSettingsScreen(
                    device = null, status = "Bluetooth выключен — включи его в шторке", chip = HrChip.Hidden, scanning = false,
                    found = listOf(SeenDevice("AA:BB", "COROS PACE 3", -58, advertisesHr = true)), message = null,
                    onBack = {}, onConnect = { connect++ }, onPick = { picked = it }, onForget = {},
                )
            }
        }
        rule.onNodeWithTag(HR_STATUS_TAG).assertTextContains("Bluetooth выключен — включи его в шторке")
        rule.onNodeWithTag(HR_CONNECT_TAG).assertTextContains("Подключить часы").performClick()
        assertEquals(1, connect)
        rule.onNodeWithText("COROS PACE 3  ♥ пульс").assertIsDisplayed()
        rule.onNodeWithText("сильный сигнал · нажми, чтобы запомнить").assertIsDisplayed()
        rule.onNodeWithTag(hrFoundTag("AA:BB")).performClick()
        assertEquals("AA:BB", picked?.address)
        rule.onNodeWithText("3. Выбери Broadcast HR — часы начнут транслировать пульс.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settingsEmptyListHintAndShowAllSwitch() {
        var showAll: Boolean? = null
        rule.setContent {
            IntervalTheme {
                HrSettingsScreen(
                    device = null, status = null, chip = HrChip.Hidden, scanning = false, found = emptyList(), message = null,
                    onBack = {}, onConnect = {}, onPick = {}, onForget = {}, scanned = true, onShowAll = { showAll = it },
                )
            }
        }
        rule.onNodeWithTag(com.olesya.intervalrun.ui.setup.HR_EMPTY_TAG)
            .assertTextContains("Проверь, что на часах включена трансляция пульса и они не подключены к другому приложению")
        rule.onNode(androidx.compose.ui.test.isToggleable()).performClick()
        assertEquals(true, showAll)
    }

    @Test
    fun settingsProbingAndNoHrMessage() {
        rule.setContent {
            IntervalTheme {
                HrSettingsScreen(
                    device = null, status = null, chip = HrChip.Hidden, scanning = false,
                    found = listOf(SeenDevice("CC:DD", "Наушники", -50, advertisesHr = false)),
                    message = "Это устройство не передаёт пульс", onBack = {}, onConnect = {}, onPick = {}, onForget = {},
                    showAll = true, probing = "CC:DD",
                )
            }
        }
        rule.onNodeWithText("Это устройство не передаёт пульс").assertIsDisplayed()
        rule.onNodeWithText("сильный сигнал · проверяю, есть ли пульс…").assertIsDisplayed()
    }

    @Test
    fun settingsRememberedShowsLivePulse() {
        var forgot = false
        rule.setContent {
            IntervalTheme {
                HrSettingsScreen(
                    device = HrPrefs.Device("AA:BB", "COROS PACE 3"), status = null, chip = HrChip.Bpm(148), scanning = false,
                    found = emptyList(), message = null, onBack = {}, onConnect = {}, onPick = {}, onForget = { forgot = true },
                )
            }
        }
        rule.onNodeWithTag(HR_CHIP_TAG).assertTextContains("♥ 148")
        rule.onNodeWithText("Пульс идёт — всё работает").assertIsDisplayed()
        rule.onNodeWithTag(HR_CONNECT_TAG).assertTextContains("Подключить другие часы")
        rule.onNodeWithTag(HR_FORGET_TAG).performClick()
        assertEquals(true, forgot)
    }
}
