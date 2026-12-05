package com.olesya.intervalrun.ui.gym

import com.olesya.intervalrun.ui.summary.openMore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.olesya.intervalrun.data.GymSession
import com.olesya.intervalrun.data.GymSummary
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.GymSeed
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.gym.STEPPER_ID
import com.olesya.intervalrun.domain.gym.SessionPlan
import com.olesya.intervalrun.domain.gym.stepper.Feel
import com.olesya.intervalrun.domain.gym.stepper.StepperBlock
import com.olesya.intervalrun.domain.gym.stepper.StepperPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.domain.gym.stepper.StepperRunner
import com.olesya.intervalrun.domain.gym.stepper.StepperText
import com.olesya.intervalrun.ui.history.HISTORY_LIST_TAB
import com.olesya.intervalrun.ui.history.HistoryScreen
import com.olesya.intervalrun.ui.history.stepperRowTag
import com.olesya.intervalrun.ui.history.gymRowTag
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import com.olesya.intervalrun.domain.gym.stepper.planFor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class StepperScreensTest {
    @get:Rule
    val rule = createComposeRule()

    private val zone = ZoneId.of("Europe/Moscow")
    private val start = ZonedDateTime.of(2026, 10, 23, 18, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val w2 = StepperPlan.forWeek(1)
    private val catalog = GymSeed.catalog.associateBy { it.id }
    private val plan = SessionPlan(
        "legs", "Ноги и ягодицы",
        items = listOf(PlanItem("glute_bridge", 4, reps = 12, weight = 24.0)),
        abs = listOf(PlanItem("plank", 2, seconds = 60)),
        stretch = emptyList(),
    )
    private val session = GymSession(7, plan, start, null, finished = false, saved = false)

    private fun block(feel: Feel? = null, pulse: Int? = null, answered: Boolean = false, skipped: Boolean = false) = StepperBlock(
        id = 5, sessionId = 7, startedAtMs = start, endedAtMs = start + 22 * 60_000L, plan = w2,
        actual = w2.segments.map { it.seconds }.let { s -> s.dropLast(2) + listOf(0, 0) }, feel = feel, avgPulse = pulse,
        pulseUnknown = false, skipped = skipped, answered = answered,
    )

    @Test
    fun runningPlateShowsLevelRemainingAndRepeat() {
        val runner = StepperRunner(w2, start)
        val snap = runner.snapshot(start + (4 * 60 + 5 * 60 + 2 * 60 + 60 + 24) * 1000L) // второй пик, 0:36 осталось
        rule.setContent {
            IntervalTheme { StepperScreen(w2, "неделя 2", snap, onBack = {}, onStart = {}, onPause = {}, onResume = {}, onFinish = {}) }
        }
        rule.onNodeWithText("8").assertIsDisplayed()
        rule.onNodeWithText("0:36").assertIsDisplayed()
        rule.onNodeWithText("2 из 5 · дальше ур. 6").assertIsDisplayed()
        rule.onNodeWithText("ПИК · УРОВЕНЬ").assertIsDisplayed()
    }

    @Test
    fun readyStateStarts() {
        var started = 0
        rule.setContent {
            IntervalTheme { StepperScreen(w2, "неделя 2", null, onBack = {}, onStart = { started++ }, onPause = {}, onResume = {}, onFinish = {}) }
        }
        rule.onNodeWithText("27 мин").assertIsDisplayed()
        rule.onNodeWithText("ровно ур. 6 · пики ур. 8 × 5").assertIsDisplayed()
        rule.onNodeWithTag(STEPPER_START_TAG).performClick()
        assertEquals(1, started)
    }

    @Test
    fun afterBlockRequiresPulseAndFeelAndPreviewsNext() {
        val answers = mutableListOf<Triple<Feel?, Int?, Boolean>>()
        rule.setContent {
            IntervalTheme {
                StepperAfterScreen(block(), StepperProgress(successStreak = 1), readOnly = false, onAnswer = { f, p, u -> answers += Triple(f, p, u) }, onLeave = {})
            }
        }
        rule.onNodeWithTag(com.olesya.intervalrun.ui.summary.summaryNumberTag(0)).assertIsDisplayed() // 22 мин
        rule.onNodeWithTag(STEPPER_NEXT_TAG).assertIsNotEnabled()
        rule.onNodeWithTag(STEPPER_PULSE_TAG).performTextInput("148")
        rule.onNodeWithTag(STEPPER_NEXT_TAG).assertIsNotEnabled()
        rule.onNodeWithTag(stepperFeelTag(Feel.NORMAL)).performClick()
        rule.onNodeWithTag(STEPPER_NEXT_TAG).assertIsEnabled()
        rule.onNodeWithText("Пульс 148 — отлично. В следующий раз: неделя 2", substring = true).assertIsDisplayed()
        rule.onNodeWithTag(STEPPER_NEXT_TAG).performClick()
        assertEquals(listOf<Triple<Feel?, Int?, Boolean>>(Triple(Feel.NORMAL, 148, false)), answers)
    }

    @Test
    fun unknownPulseAndOutOfRange() {
        val answers = mutableListOf<Triple<Feel?, Int?, Boolean>>()
        rule.setContent {
            IntervalTheme {
                StepperAfterScreen(block(), StepperProgress(), readOnly = false, onAnswer = { f, p, u -> answers += Triple(f, p, u) }, onLeave = {})
            }
        }
        rule.onNodeWithTag(STEPPER_PULSE_TAG).performTextInput("230")
        rule.onNodeWithTag(stepperFeelTag(Feel.HARD)).performClick()
        rule.onNodeWithTag(STEPPER_NEXT_TAG).assertIsNotEnabled()
        rule.onNodeWithTag(STEPPER_UNKNOWN_TAG).performClick()
        // Правки 6: «Без пульса» + «Тяжело» — нейтрально: блок без пульса неудачей не бывает.
        rule.onNodeWithText("Без пульса блок не идёт ни в плюс, ни в минус.", substring = true).assertIsDisplayed()
        rule.onNodeWithTag(STEPPER_NEXT_TAG).performClick()
        assertEquals(listOf<Triple<Feel?, Int?, Boolean>>(Triple(Feel.HARD, null, true)), answers)
    }

    @Test
    fun shortBlockShowsNoteAndNeutralPreview() {
        val short = block().copy(actual = w2.segments.map { 0 }.toMutableList().also { it[0] = 240; it[1] = 300 })
        rule.setContent {
            IntervalTheme { StepperAfterScreen(short, StepperProgress(successStreak = 1), readOnly = false, onAnswer = { _, _, _ -> }, onLeave = {}) }
        }
        rule.onNodeWithTag(STEPPER_SHORT_NOTE_TAG).assertIsDisplayed()
        rule.onNodeWithTag(STEPPER_PULSE_TAG).performTextInput("130")
        rule.onNodeWithTag(stepperFeelTag(Feel.EASY)).performClick()
        rule.onNodeWithText("Блок короче 80% — план степпера повторим. В следующий раз: тот же план", substring = true).assertIsDisplayed()
    }

    @Test
    fun skippedBlockIsReadOnly() {
        rule.setContent {
            IntervalTheme { StepperAfterScreen(block(skipped = true), StepperProgress(), readOnly = false, onAnswer = { _, _, _ -> }, onLeave = {}) }
        }
        rule.onNodeWithText("Степпер пропущен — пульс не нужен, план степпера не менялся.").assertIsDisplayed()
        rule.onNodeWithText("Готово").assertIsDisplayed()
    }

    /** Правки 6: с вопроса о пульсе не уйти молча — только пульс или явное «Без пульса». */
    @Test
    fun pulseQuestionCannotBeLeftWithoutPulseOrExplicitNoPulse() {
        var left = 0
        val answers = mutableListOf<Triple<Feel?, Int?, Boolean>>()
        rule.setContent {
            IntervalTheme {
                StepperAfterScreen(block(), StepperProgress(), readOnly = false, onAnswer = { f, p, u -> answers += Triple(f, p, u) }, onLeave = { left++ })
            }
        }
        rule.onNodeWithTag(STEPPER_BACK_TAG).performClick()
        rule.onNodeWithText("Сначала пульс").assertIsDisplayed()
        rule.onNodeWithText("Внести пульс").performClick()
        assertEquals(0, left)
        assertTrue(answers.isEmpty())
        rule.onNodeWithTag(STEPPER_BACK_TAG).performClick()
        rule.onNodeWithTag(STEPPER_LEAVE_CONFIRM_TAG).performClick()
        // «Без пульса» — это ответ (блок записан без пульса), а не уход без ответа.
        assertEquals(listOf<Triple<Feel?, Int?, Boolean>>(Triple(null, null, true)), answers)
        assertEquals(0, left)
    }

    /** Правки 6: у прошедшего блока без пульса — «Внести пульс»; средний обязателен, максимальный — по желанию. */
    @Test
    fun pastBlockGetsPulseFromHistory() {
        val saved = mutableListOf<Pair<Int, Int?>>()
        rule.setContent {
            IntervalTheme {
                StepperAfterScreen(
                    block(), StepperProgress(), readOnly = true, onAnswer = { _, _, _ -> }, onLeave = {}, zone = zone,
                    onEditPulse = { a, m -> saved += a to m },
                )
            }
        }
        rule.onNodeWithText("не внесён").assertIsDisplayed()
        rule.onNodeWithTag(PULSE_CHIP_TAG).assertTextEquals("Внести пульс").performClick()
        rule.onNodeWithTag(PULSE_SAVE_TAG).assertIsNotEnabled()
        rule.onNodeWithTag(PULSE_AVG_TAG).performTextInput("148")
        rule.onNodeWithTag(PULSE_MAX_TAG).performTextInput("120")
        rule.onNodeWithTag(PULSE_SAVE_TAG).assertIsNotEnabled()
        rule.onNodeWithTag(PULSE_MAX_TAG).performTextReplacement("171")
        rule.onNodeWithTag(PULSE_SAVE_TAG).performClick()
        assertEquals(listOf<Pair<Int, Int?>>(148 to 171), saved)
    }

    /** Правки 6: программа степпера — неделя до 12-й, свой блок с живым итогом, «Сбросить к авто». */
    @Test
    fun stepperProgramEditorChangesBlockShowsLiveTotalAndResets() {
        var progress by androidx.compose.runtime.mutableStateOf(com.olesya.intervalrun.domain.gym.stepper.setWeek(4))
        rule.setContent {
            IntervalTheme {
                StepperProgramScreen(
                    progress = progress, onBack = {},
                    onSetWeek = { progress = com.olesya.intervalrun.domain.gym.stepper.setWeek(it) },
                    onSaveManual = { progress = com.olesya.intervalrun.domain.gym.stepper.withManual(progress, it) },
                    onReset = { progress = com.olesya.intervalrun.domain.gym.stepper.resetToAuto(progress) },
                )
            }
        }
        rule.onNodeWithTag(STEPPER_PROGRAM_STAGE_TAG).assertTextEquals("НЕДЕЛЯ 4")
        rule.onNodeWithTag(STEPPER_PROGRAM_TOTAL_TAG).assertTextEquals("Итого 31 мин")
        // Неделя 5 ставится прямо отсюда.
        rule.onNodeWithTag(stepperProgramPlusTag("week")).performClick()
        rule.onNodeWithTag(STEPPER_PROGRAM_STAGE_TAG).assertTextEquals("НЕДЕЛЯ 5")
        rule.onNodeWithTag(STEPPER_PROGRAM_SAVE_TAG).assertIsNotEnabled()
        // Свой блок: на пик меньше и на минуту короче — итог сразу.
        rule.onNodeWithTag(stepperProgramMinusTag("peaks")).performScrollTo().performClick()
        rule.onNodeWithTag(stepperProgramValueTag("peaks")).assertTextEquals("7")
        rule.onNodeWithTag(stepperProgramMinusTag("total")).performScrollTo().performClick()
        rule.onNodeWithTag(STEPPER_PROGRAM_TOTAL_TAG).assertTextEquals("Итого 30 мин")
        rule.onNodeWithTag(STEPPER_PROGRAM_STAGE_TAG).assertTextEquals("СВОЯ ПРОГРАММА")
        rule.onNodeWithTag(STEPPER_PROGRAM_SAVE_TAG).performClick()
        assertEquals(7, progress.manual!!.peaks)
        assertEquals(30 * 60, planFor(progress).totalSeconds)
        assertEquals("своя программа", StepperText.stage(progress))
        rule.onNodeWithTag(STEPPER_PROGRAM_RESET_TAG).performClick()
        assertEquals(com.olesya.intervalrun.domain.gym.stepper.setWeek(5), progress)
        rule.onNodeWithTag(STEPPER_PROGRAM_STAGE_TAG).assertTextEquals("НЕДЕЛЯ 5")
    }

    @Test
    fun answeredOrHistoryBlockIsReadOnly() {
        var left = 0
        rule.setContent {
            IntervalTheme {
                StepperAfterScreen(block(Feel.EASY, 140, answered = true), StepperProgress(), readOnly = true, onAnswer = { _, _, _ -> }, onLeave = { left++ }, zone = zone)
            }
        }
        rule.onNodeWithText("140 средний").assertIsDisplayed()
        rule.onNodeWithText("Как было: легко").assertIsDisplayed()
        rule.onNodeWithTag(STEPPER_BACK_TAG).performClick()
        assertEquals(1, left)
    }

    /** Правки 7: ни строки степпера в тренировке, ни его блока в итоге зала — даже у старой тренировки с отметкой степпера. */
    @Test
    fun gymWorkoutAndSummaryShowNoStepper() {
        val sets = listOf(GymSet("glute_bridge", 0, 24.0, 12, null, start), GymSet(STEPPER_ID, 0, null, null, 1320, start))
        val summary = GymSummary(
            session.copy(finished = true, saved = true, endedAtMs = start + 3600_000L), sets,
            completion = GymRules.completion(plan, sets), records = emptyList(), volumeKg = 240.0,
        )
        rule.setContent { IntervalTheme { GymSummaryScreen(summary, catalog, fromHistory = false, onSave = {}, onLeave = {}, zone = zone) } }
        rule.openMore(GYM_SUMMARY_LIST_TAG)
        rule.onNodeWithText("Степпер", substring = true).assertDoesNotExist()
        rule.onNodeWithText("степпер").assertDoesNotExist()
    }

    /** Правки 7: в календаре у дня с залом и степпером (в том числе старым блоком из тренировки) две точки, есть легенда; тап — оба занятия. */
    @Test
    fun calendarDayWithGymAndStepperHasTwoDotsAndLegend() {
        val day = java.time.LocalDate.of(2026, 10, 23)
        val gym = com.olesya.intervalrun.data.GymHistoryItem(6, "Ноги и ягодицы", start, 91 * 60, 0.92)
        var opened = -1L
        rule.setContent {
            IntervalTheme {
                HistoryScreen(
                    runs = emptyList(), onBack = {}, onOpenRun = {}, zone = zone, today = day,
                    gym = listOf(gym), stepper = listOf(block(Feel.NORMAL, 148, answered = true)), // блок с sessionId = 7: из старой тренировки
                    onOpenStepper = { opened = it },
                )
            }
        }
        rule.onNodeWithTag(com.olesya.intervalrun.ui.history.dayDotTag(day, "GYM"), useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(com.olesya.intervalrun.ui.history.dayDotTag(day, "STEPPER"), useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(com.olesya.intervalrun.ui.history.dayDotTag(day, "RUN"), useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(com.olesya.intervalrun.ui.history.HISTORY_LEGEND_TAG).assertIsDisplayed()
        rule.onNodeWithTag(com.olesya.intervalrun.ui.history.dayTag(day)).performClick()
        rule.onNodeWithTag(com.olesya.intervalrun.ui.history.DAY_SHEET_TAG).assertIsDisplayed()
        rule.onNodeWithTag(gymRowTag(6)).assertIsDisplayed()
        rule.onNodeWithTag(stepperRowTag(5)).assertIsDisplayed()
    }

    @Test
    fun historyShowsStandaloneStepper() {
        var opened = -1L
        val solo = block(Feel.NORMAL, 148, answered = true).copy(sessionId = null)
        rule.setContent {
            IntervalTheme {
                HistoryScreen(runs = emptyList(), onBack = {}, onOpenRun = {}, zone = zone, stepper = listOf(solo), onOpenStepper = { opened = it })
            }
        }
        rule.onNodeWithTag(HISTORY_LIST_TAB).performClick()
        rule.onNodeWithTag(stepperRowTag(5)).assertIsDisplayed()
        rule.onNodeWithText("22 мин · пульс 148", substring = true).assertIsDisplayed()
        rule.onNodeWithTag(stepperRowTag(5)).performClick()
        assertEquals(5L, opened)
    }

    /** Тап по отрезку полоски — подсказка (2 с); долгое нажатие на будущем — вопрос и переход; на текущем — только подсказка. */
    @Test
    fun stripTipAndConfirmedJump() {
        val runner = StepperRunner(w2, start)
        val snap = runner.snapshot(start + 30_000L)
        val jumps = mutableListOf<Int>()
        rule.setContent {
            IntervalTheme {
                StepperScreen(w2, "неделя 2", snap, onBack = {}, onStart = {}, onPause = {}, onResume = {}, onFinish = {}, onJump = { jumps += it })
            }
        }
        val first = w2.segments.first()
        rule.onNodeWithTag(STEPPER_STRIP_TAG).performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.02f, centerY)) }
        rule.onNodeWithText("Уровень ${first.level} · ${StepperText.span(first.seconds)} · сейчас").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(2_500)
        rule.onNodeWithTag(STEPPER_TIP_TAG).assertDoesNotExist()
        // Долгое нажатие на текущем — без вопроса.
        rule.onNodeWithTag(STEPPER_STRIP_TAG).performTouchInput { longClick(androidx.compose.ui.geometry.Offset(width * 0.02f, centerY)) }
        rule.onNodeWithTag(STEPPER_JUMP_CONFIRM_TAG).assertDoesNotExist()
        // Короткий тап по будущему — только подсказка, отрезок не меняется.
        val last = w2.segments.lastIndex
        rule.onNodeWithTag(STEPPER_STRIP_TAG).performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.99f, centerY)) }
        rule.onNodeWithTag(STEPPER_JUMP_CONFIRM_TAG).assertDoesNotExist()
        assertEquals(emptyList<Int>(), jumps)
        rule.onNodeWithTag(STEPPER_STRIP_TAG).performTouchInput { longClick(androidx.compose.ui.geometry.Offset(width * 0.99f, centerY)) }
        rule.onNodeWithText(StepperText.jumpQuestion(w2, last)).assertIsDisplayed()
        rule.onNodeWithTag(STEPPER_JUMP_CONFIRM_TAG).performClick()
        assertEquals(listOf(last), jumps)
    }
}
