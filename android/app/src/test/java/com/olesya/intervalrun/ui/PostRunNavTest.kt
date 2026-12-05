package com.olesya.intervalrun.ui

import android.content.Context
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.lightPlan
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.run.SegmentResult
import com.olesya.intervalrun.run.RunController
import com.olesya.intervalrun.ui.exercises.EX_CONFIRM_FINISH_TAG
import com.olesya.intervalrun.ui.exercises.EX_DONE_TAG
import com.olesya.intervalrun.ui.exercises.EX_FINISH_TAG
import com.olesya.intervalrun.ui.exercises.EX_HOME_TAG
import com.olesya.intervalrun.ui.exercises.POST_RUN_START_TAG
import com.olesya.intervalrun.ui.home.ExerciseLog
import com.olesya.intervalrun.ui.run.PostRunFlow
import com.olesya.intervalrun.ui.setup.SetupPrefs
import com.olesya.intervalrun.ui.summary.SAVE_TAG
import com.olesya.intervalrun.ui.theme.IntervalTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Правки 5, пункт 10: после любого финиша — комплекс из плана (круги → после кругов → растяжка) → итог,
 * какой бы кнопкой ни уходила и засчитана ли тренировка. Каждый путь финиша — свой тест.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class PostRunNavTest {
    @get:Rule
    val rule = createComposeRule()

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val app get() = ctx as IntervalApp

    @Before
    fun setUp() {
        SetupPrefs.markDone(ctx)
        com.olesya.intervalrun.ui.onboarding.OnboardingPrefs.markDone(ctx) // вход с нуля пройден: тест про другое
        RunController.onRunFinished(-1L)
    }

    @After
    fun tearDown() {
        RunController.onRunFinished(-1L)
    }

    /** Законченная тренировка (план пройден целиком: засчитана и сохранена сама). */
    private fun finished(plan: WorkoutPlan): Long = runBlocking {
        val repo = app.repository
        repo.ensureSeeded()
        val id = repo.startRun(null, plan)
        val results = plan.segments().map { s ->
            val m = (s.amount as? com.olesya.intervalrun.domain.model.Amount.Meters)?.m?.toDouble() ?: 0.0
            val sec = (s.amount as? com.olesya.intervalrun.domain.model.Amount.Seconds)?.s ?: 600
            SegmentResult(s, m, sec)
        }
        repo.finishRun(id, results, results.sumOf { it.meters }, results.sumOf { it.seconds })
        id
    }

    private fun waitTag(tag: String) =
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun waitHome() =
        rule.waitUntil(10_000) { rule.onAllNodesWithText("История").fetchSemanticsNodes().isNotEmpty() }

    private fun finishComplexAndGoToSummary() {
        rule.onNodeWithTag(EX_DONE_TAG).performClick() // одно упражнение — в журнал по ходу
        rule.onNodeWithTag(EX_FINISH_TAG).performClick()
        rule.onNodeWithTag(EX_CONFIRM_FINISH_TAG).performClick()
        waitTag(EX_HOME_TAG)
        rule.onNodeWithTag(EX_HOME_TAG).assertTextEquals("К итогу").performClick()
        waitTag(SAVE_TAG)
    }

    /** Закончила, пока активности не было (HyperOS её убил, а сервис дописал итог): при запуске — комплекс, потом итог. */
    @Test
    fun finishedWhileTheAppWasGoneOpensExercisesThenSummary() {
        val id = finished(easyPlan(6.0))
        assertTrue(runBlocking { app.repository.finishedRun(id)!!.saved }) // засчитана — сохранена без «Сохранить»
        rule.setContent { IntervalTheme { AppNavHost() } }
        waitTag(POST_RUN_START_TAG) // первый экран блока: ничего не идёт, пока не нажато «Начать»
        rule.onNodeWithTag(POST_RUN_START_TAG).performClick()
        waitTag(EX_DONE_TAG)
        rule.onNodeWithTag("ex_round").assertTextEquals("Круг 1 из 3")
        finishComplexAndGoToSummary()
        // Отметка «итог показан» пишется в фоне после появления итога — ждём её, а не ловим гонку.
        rule.waitUntil(10_000) { !runBlocking { app.repository.isSummaryPending(id) } }
        assertTrue(PostRunFlow.exercisesDone(ctx, id))
        assertEquals(1, ExerciseLog.load(ctx).sumOf { it.sets })
    }

    /** «Стоп» на экране бега (и дописанный при восстановлении итог — тот же сигнал сервиса): комплекс, потом итог. */
    @Test
    fun stopWhileTheAppIsOpenOpensExercisesThenSummary() {
        rule.setContent { IntervalTheme { AppNavHost() } }
        waitHome()
        val id = finished(easyPlan(6.0))
        rule.runOnIdle { RunController.onRunFinished(id) }
        waitTag(POST_RUN_START_TAG)
        rule.onNodeWithTag(POST_RUN_START_TAG).performClick()
        waitTag(EX_DONE_TAG)
        finishComplexAndGoToSummary()
        // Отметка «итог показан» пишется в фоне после появления итога — ждём её, а не ловим гонку.
        rule.waitUntil(10_000) { !runBlocking { app.repository.isSummaryPending(id) } }
    }

    /** Лёгкая — без комплекса в плане: сразу итог. */
    @Test
    fun lightRunGoesStraightToSummary() {
        val id = finished(lightPlan())
        rule.setContent { IntervalTheme { AppNavHost() } }
        waitTag(SAVE_TAG)
        assertTrue(rule.onAllNodesWithTag(EX_DONE_TAG).fetchSemanticsNodes().isEmpty())
        // «Итог увиден» пишется в фоне сразу после показа итога — ждём запись, а не угадываем момент.
        rule.waitUntil(10_000) { !runBlocking { app.repository.isSummaryPending(id) } }
        assertFalse(runBlocking { app.repository.isSummaryPending(id) })
    }

    /** Комплекс уже пройден, а итог не открылся (процесс умер между ними) — при запуске сразу итог. */
    @Test
    fun exercisesAlreadyDoneReopenOnlyTheSummary() {
        val id = finished(easyPlan(6.0))
        PostRunFlow.markExercisesDone(ctx, id)
        rule.setContent { IntervalTheme { AppNavHost() } }
        waitTag(SAVE_TAG)
        assertTrue(rule.onAllNodesWithTag(EX_DONE_TAG).fetchSemanticsNodes().isEmpty())
    }

    /** Итог уже был — ни при запуске, ни повторным сигналом сервиса поток не открывается снова. */
    @Test
    fun shownSummaryNeverReopens() {
        val id = finished(easyPlan(6.0))
        runBlocking { app.repository.markSummaryShown(id) }
        RunController.onRunFinished(id)
        rule.setContent { IntervalTheme { AppNavHost() } }
        waitHome()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag(EX_DONE_TAG).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithTag(SAVE_TAG).fetchSemanticsNodes().isEmpty())
    }
}
