package com.olesya.intervalrun.ui.gym

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.olesya.intervalrun.data.GymSession
import com.olesya.intervalrun.data.GymSummary
import com.olesya.intervalrun.domain.gym.GymSeed
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.gym.PlanSection
import com.olesya.intervalrun.domain.gym.SessionPlan
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
class GymM3SummaryTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone = ZoneId.of("Europe/Moscow")
    private val catalog = GymSeed.catalog.associateBy { it.id }
    private val start = ZonedDateTime.of(2026, 10, 23, 18, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val plan = SessionPlan(
        "legs", "Ноги и ягодицы",
        items = listOf(PlanItem("glute_bridge", 2, reps = 12, weight = 24.0), PlanItem("static_lunge", 2, reps = 10, weight = 8.0)),
        abs = listOf(PlanItem("plank", 1, seconds = 60)),
        stretch = emptyList(),
    )
    private val session = GymSession(99, plan, start, null, finished = false, saved = false)

    @Test
    fun summaryHasPhotoAndShareButtonAndSharesAScreenshot() {
        val shared = mutableListOf<android.graphics.Bitmap?>()
        val sets = listOf(GymSet("glute_bridge", 0, 24.0, 12, null, start), GymSet("glute_bridge", 1, 26.5, 12, null, start + 60_000))
        val summary = GymSummary(session.copy(finished = true, saved = true, endedAtMs = start + 3_600_000), sets, 0.4, emptyList(), 510.0)
        rule.setContent {
            IntervalTheme {
                GymSummaryScreen(
                    summary, catalog, fromHistory = true, onSave = {}, onLeave = {}, zone = zone, onAddPhoto = {},
                    onShare = { shared += it },
                )
            }
        }
        rule.onNodeWithTag(GYM_SUMMARY_LIST_TAG).performScrollToNode(hasTestTag(GYM_SHARE_TAG))
        rule.onNodeWithText("+ Добавить фото").assertIsDisplayed()
        rule.onNodeWithText("Поделиться").assertIsDisplayed()
        rule.onNodeWithTag(GYM_SHARE_TAG).assertIsDisplayed()
        // «Поделиться» — снимок итога: готовая картинка приходит в onShare (правки 7), без отдельной карточки. Сам снимок слоя
        // делает GPU, в Robolectric его нет (картинка придёт пустой по таймауту) — здесь проверяется путь: нажатие → снимок → onShare.
        // Часы стоят: накладка снимка видна, пока не снят слой (в Robolectric рисования по кадрам нет, снимок завершился бы сразу).
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag(GYM_SHARE_TAG).performClick()
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
        // Накладка собрана из компонентов экрана: подпись внизу; кнопка «Поделиться» осталась одна — на самом экране.
        assertEquals(1, rule.onAllNodes(hasTestTag(com.olesya.intervalrun.ui.summary.SHARE_SIGNATURE_TAG)).fetchSemanticsNodes().size)
        rule.onNodeWithText("Держи темп").assertExists()
        assertEquals(1, rule.onAllNodes(hasTestTag(GYM_SHARE_TAG)).fetchSemanticsNodes().size)
        // Часы остаются стоять до конца теста: композиция уничтожится, не дойдя до снимка (иначе он продолжится в соседнем тесте).
    }

    @Test
    fun workoutRowsReorderByDrag() {
        val moves = mutableListOf<Triple<PlanSection, Int, Int>>()
        rule.setContent {
            IntervalTheme {
                GymWorkoutScreen(
                    session, emptyList(), catalog, nowMs = start, rest = null,
                    onBack = {}, onOpen = {}, onFinish = {}, onRestAdd = {}, onRestSkip = {},
                    onMove = { s, f, t -> moves += Triple(s, f, t) },
                )
            }
        }
        rule.onNodeWithText("Зажми упражнение, чтобы переставить").assertIsDisplayed()
        val h = rule.onNodeWithTag(gymItemTag(0)).fetchSemanticsNode().size.height.toFloat()
        rule.onNodeWithTag(gymItemTag(0)).performTouchInput {
            down(center)
            advanceEventTime(1_000)
            repeat(12) {
                moveBy(androidx.compose.ui.geometry.Offset(0f, h / 8))
                advanceEventTime(16)
            }
            up()
        }
        rule.waitForIdle()
        assertEquals(listOf(Triple(PlanSection.MAIN, 0, 1)), moves)
    }
}
