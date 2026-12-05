package com.olesya.intervalrun.ui.summary

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.olesya.intervalrun.domain.gps.Fix
import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.Segment
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.plan.IntervalPlan
import com.olesya.intervalrun.domain.result.Comparison
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.domain.result.FastStats
import com.olesya.intervalrun.domain.run.SegmentResult
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Итог бега (правки 4, пп. 22–25): карта и фото наверху, таблица отрезков, полноэкранная карта. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class SummaryField4Test {
    @get:Rule
    val rule = createComposeRule()

    private fun seg(kind: BlockKind) = Segment(0, kind, Amount.Seconds(30), null, null)

    private fun ui(photo: String?) = SummaryUi(
        workout = DoneWorkout(
            id = 5, startedAtMs = 1_800_000_000_000L, plan = IntervalPlan.session(1), type = WorkoutType.INTERVAL,
            meters = 2910.0, seconds = 1200,
            results = listOf(
                SegmentResult(seg(BlockKind.WARMUP), 1500.0, 600),
                SegmentResult(seg(BlockKind.FAST), 250.0, 60),
                SegmentResult(seg(BlockKind.EASY), 410.0, 180),
                SegmentResult(seg(BlockKind.SPRINT), 150.0, 30),
                SegmentResult(seg(BlockKind.COOLDOWN), 750.0, 360),
            ),
            counted = true, knee = null, kneeFromKm = null, pulseAvg = null, pulseMax = null, photoUri = photo,
        ),
        comparison = Comparison.Interval(FastStats(240, 250, 0), null),
        weekKm = 2.9,
        track = (0 until 5).map { Fix(it * 1000L, 59.9 + it * 0.0005, 30.3, 5f) },
        fromHistory = true,
    )

    private fun show(photo: String?) = rule.setContent {
        IntervalTheme { SummaryScreen(ui(photo), onSave = {}, onHome = {}, onExercises = {}, onBack = {}) }
    }

    @Test
    fun intervalTableRows() {
        show(null)
        rule.openMore(SUMMARY_LIST_TAG)
        rule.onNodeWithTag(SUMMARY_LIST_TAG).performScrollToNode(hasTestTag(INTERVAL_TABLE_TAG))
        rule.onNodeWithText("Всего").assertIsDisplayed()
        rule.onNodeWithText("Бег").assertIsDisplayed()
        rule.onNodeWithText("Ускорение 80%").assertIsDisplayed()
        rule.onNodeWithText("Ускорение 100%").assertIsDisplayed()
        rule.onNodeWithText("Ходьба").assertIsDisplayed()
        rule.onNodeWithText("0,25").assertIsDisplayed() // км ускорений
        // Без фото — одна широкая «+ Добавить фото».
        rule.onNodeWithTag(SUMMARY_LIST_TAG).performScrollToNode(hasTestTag(com.olesya.intervalrun.photo.PHOTO_ADD_TAG))
        rule.onNodeWithText("+ Добавить фото").assertIsDisplayed()
    }

    @Test
    fun intervalPlanCardSaysWhatIsNext() {
        show(null)
        // Одна строка «что дальше» — вердикт плана, без раскрытия.
        rule.onNodeWithTag(SUMMARY_NEXT_TAG).assertIsDisplayed()
        rule.onNodeWithText("Дальше: Неделя 1 · День 2").assertIsDisplayed()
        // Полная карточка плана — в «Подробнее».
        rule.openMore(SUMMARY_LIST_TAG)
        rule.onNodeWithTag(SUMMARY_LIST_TAG).performScrollToNode(hasTestTag(INTERVAL_PLAN_CARD_TAG))
        rule.onNodeWithText("План · Неделя 1 · День 1 · Основа").assertIsDisplayed()
    }

    @Test
    fun wideSidewaysPhotosAndFullScreenMap() {
        rule.setContent {
            IntervalTheme {
                SummaryScreen(
                    ui(null), onSave = {}, onHome = {}, onExercises = {}, onBack = {},
                    photos = listOf(
                        com.olesya.intervalrun.photo.PhotoItem(1, "file:///nowhere/a.jpg"),
                        com.olesya.intervalrun.photo.PhotoItem(2, "file:///nowhere/b.jpg"),
                    ),
                )
            }
        }
        // Широкие карточки в ряд (вбок), не маленькие квадраты.
        rule.onNodeWithTag(SUMMARY_LIST_TAG).performScrollToNode(hasTestTag(com.olesya.intervalrun.photo.PHOTO_ROW_TAG))
        val card = rule.onNodeWithTag(com.olesya.intervalrun.photo.photoCardTag(0)).fetchSemanticsNode().size
        org.junit.Assert.assertEquals(16f / 10f, card.width.toFloat() / card.height, 0.05f)
        rule.openMore(SUMMARY_LIST_TAG)
        rule.onNodeWithTag(SUMMARY_LIST_TAG).performScrollToNode(hasTestTag(SUMMARY_MAP_TAG))
        rule.onNodeWithTag(SUMMARY_MAP_TAG).performClick()
        rule.onNodeWithTag(MAP_FULL_TAG).assertIsDisplayed()
        rule.onNodeWithTag(MAP_CLOSE_TAG).performClick()
        rule.onNodeWithTag(MAP_FULL_TAG).assertDoesNotExist()
    }
}
