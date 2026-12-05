package com.olesya.intervalrun.ui.gym

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.olesya.intervalrun.domain.gym.stepper.StepperBlock
import com.olesya.intervalrun.domain.gym.stepper.StepperPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.ui.home.HomePrefs
import com.olesya.intervalrun.ui.home.HomeScreen
import com.olesya.intervalrun.ui.home.HomeTab
import com.olesya.intervalrun.ui.home.SECTION_GYM_TAG
import com.olesya.intervalrun.ui.home.SECTION_RUN_TAG
import com.olesya.intervalrun.ui.home.SECTION_STEPPER_TAG
import com.olesya.intervalrun.ui.home.STEPPER_NAV_PROGRAM_TAG
import com.olesya.intervalrun.ui.home.STEPPER_NAV_OWN_TAG
import com.olesya.intervalrun.ui.setup.MyWorkoutsBox
import com.olesya.intervalrun.ui.setup.myWorkoutsTag
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class StepperTabUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun block(id: Long, session: Long? = null, answered: Boolean = true, pulse: Int? = 148) = StepperBlock(
        id = id, sessionId = session, startedAtMs = 1_700_000_000_000L + id * 86_400_000L, endedAtMs = 1_700_000_900_000L,
        plan = StepperPlan.forWeek(0), actual = StepperPlan.forWeek(0).segments.map { it.seconds }, feel = null,
        avgPulse = pulse, pulseUnknown = false, skipped = false, answered = answered,
    )

    @Test
    fun threeTabsSwitchAndStepperTabWorksWithoutGym() {
        var tab by mutableStateOf(HomeTab.RUN)
        var started = 0
        var programTaps = 0
        var ownTaps = 0
        var opened: Long? = null
        rule.setContent {
            IntervalTheme {
                HomeScreen(
                    items = emptyList(), exerciseRounds = { null }, onStart = {}, onSkipLight = {}, onFreeRun = {},
                    onHistory = {}, onPlan = {}, onSettings = {},
                    gymTab = {},
                    tab = tab, onSelectTab = { tab = it },
                    onStepperProgram = { programTaps++ },
                    onStepperOwn = { ownTaps++ },
                    stepperTab = {
                        StepperHomeContent(
                            progress = StepperProgress(), blocks = listOf(block(2, session = 7), block(1)), running = false,
                            onStart = { started++ }, onProgram = { programTaps++ }, onOpenBlock = { opened = it },
                        )
                    },
                )
            }
        }
        rule.onNodeWithTag(SECTION_RUN_TAG).assertIsDisplayed()
        rule.onNodeWithTag(SECTION_GYM_TAG).assertIsDisplayed()
        rule.onNodeWithTag(SECTION_STEPPER_TAG).performClick()
        rule.waitForIdle()
        assertEquals(HomeTab.STEPPER, tab)
        rule.onNodeWithTag(STEPPER_TAB_PLAN_TAG).assertIsDisplayed()
        rule.onNodeWithText("Начать").assertIsDisplayed()
        rule.onNodeWithTag(STEPPER_TAB_START_TAG).performClick()
        assertEquals(1, started)
        rule.onNodeWithTag(STEPPER_TAB_PROGRAM_TAG).performClick()
        rule.onNodeWithTag(STEPPER_NAV_PROGRAM_TAG).performClick()
        assertEquals(2, programTaps)
        // Четвёртый пункт нижнего меню — свой блок степпера, по аналогии с «Без плана» и «Новая».
        rule.onNodeWithTag(STEPPER_NAV_OWN_TAG).assertIsDisplayed().performClick()
        assertEquals(1, ownTaps)
        rule.onNodeWithTag(stepperTabBlockTag(2)).performClick()
        assertEquals(2L, opened)
        // Блок, записанный до правок 7 внутри тренировки зала, — такая же отдельная запись, без пометки «в тренировке».
        rule.onNodeWithText("в тренировке", substring = true).assertDoesNotExist()
    }

    /** Правки 7: настройки — шестерёнка с подписью «Настройки» (прежний значок с лучами читался как смена темы). */
    @Test
    fun settingsIsAGearWithAccessibleName() {
        var taps = 0
        rule.setContent {
            IntervalTheme {
                HomeScreen(
                    items = emptyList(), exerciseRounds = { null }, onStart = {}, onSkipLight = {}, onFreeRun = {},
                    onHistory = {}, onPlan = {}, onSettings = { taps++ },
                )
            }
        }
        rule.onNodeWithContentDescription("Настройки").assertIsDisplayed().performClick()
        assertEquals(1, taps)
        // Шестерёнка — контур со 16 узлами зубцов и отверстием, а не круг с лучами.
        assertEquals("gear", com.olesya.intervalrun.ui.theme.AppIcons.Gear.name)
    }

    @Test
    fun disabledTabIsHiddenAndSingleTabHasNoSwitch() {
        rule.setContent {
            IntervalTheme {
                HomeScreen(
                    items = emptyList(), exerciseRounds = { null }, onStart = {}, onSkipLight = {}, onFreeRun = {},
                    onHistory = {}, onPlan = {}, onSettings = {},
                    gymTab = {}, stepperTab = {},
                    enabledTabs = setOf(HomeTab.RUN, HomeTab.STEPPER),
                )
            }
        }
        rule.onNodeWithTag(SECTION_GYM_TAG).assertDoesNotExistCompat()
        rule.onNodeWithTag(SECTION_STEPPER_TAG).assertIsDisplayed()
    }

    @Test
    fun runningBlockOffersContinueAndEmptyHistoryHasHint() {
        rule.setContent {
            IntervalTheme {
                StepperHomeContent(
                    progress = StepperProgress(), blocks = emptyList(), running = true,
                    onStart = {}, onProgram = {}, onOpenBlock = {},
                )
            }
        }
        rule.onNodeWithText("Продолжить").assertIsDisplayed()
        rule.onNodeWithText("Пока нет ни одного блока", substring = true).assertIsDisplayed()
    }

    @Test
    fun myWorkoutsKeepsLastTabOn() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        ctx.getSharedPreferences("home", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        rule.setContent { IntervalTheme { MyWorkoutsBox() } }
        HomeTab.entries.forEach { rule.onNodeWithTag(myWorkoutsTag(it)).assertIsOn() }
        rule.onNodeWithTag(myWorkoutsTag(HomeTab.RUN)).performClick()
        rule.onNodeWithTag(myWorkoutsTag(HomeTab.GYM)).performClick()
        rule.waitForIdle()
        assertEquals(setOf(HomeTab.STEPPER), HomePrefs.enabledTabs(ctx))
        rule.onNodeWithTag(myWorkoutsTag(HomeTab.STEPPER)).assertIsNotEnabled()
        rule.onNodeWithTag(myWorkoutsTag(HomeTab.STEPPER)).performClick()
        assertTrue(HomeTab.STEPPER in HomePrefs.enabledTabs(ctx))
        rule.onNodeWithTag(myWorkoutsTag(HomeTab.GYM)).performClick()
        assertEquals(setOf(HomeTab.GYM, HomeTab.STEPPER), HomePrefs.enabledTabs(ctx))
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExistCompat() = assertDoesNotExist()
