package com.olesya.intervalrun.ui.run

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.plan.IntervalPlan
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Полоска отрезков бега реагирует на тап, как у степпера (правки 4, п. 11). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class RunStripTest {
    @get:Rule
    val rule = createComposeRule()

    private val meters = intervalPlan(2, 400, 200).segments() // разминка 10:00, 400, 200, 400, 200, заминка 5:00
    private val ladder = IntervalPlan.session(1).segments() // ходьба 5:00, бег 2:30, 80% 0:30, бег 3:00, 100% 0:30 …

    @Test
    fun tipTexts() {
        val t = WorkoutType.INTERVAL
        assertEquals("Ускорение 80% · 400 м · сейчас", runSegmentTip(meters, 1, 1, 230, null, t))
        assertEquals("Разминка · 10:00 · пройден", runSegmentTip(meters, 0, 1, 230, null, t))
        // 230 м быстро (≈ 76 с) → через ~2 мин до «спокойно 200 м» следующего за ним.
        assertEquals("Бег · 200 м · через ~2 мин", runSegmentTip(meters, 2, 1, 230, null, t))
        assertEquals("Ускорение 80% · 0:30 · через 20 с", runSegmentTip(ladder, 2, 1, null, 20, t))
        assertEquals("Бег · 3:00 · через 50 с", runSegmentTip(ladder, 3, 1, null, 20, t))
        assertEquals("Ускорение 100% · 0:30 · через ~4 мин", runSegmentTip(ladder, 4, 1, null, 20, t))
        assertEquals("Спокойный бег · 1,5 км", runSegmentTip(listOf(meters[1].copy(kind = BlockKind.EASY, amount = Amount.Meters(1500))), 0, -1, null, null, WorkoutType.EASY))
    }

    @Test
    fun indexByWeights() {
        // Веса: метры, время × 3 м/с: 1800, 400, 200, 400, 200, 900 = 3900.
        assertEquals(0, runStripIndexAt(meters, 0.1f))
        assertEquals(1, runStripIndexAt(meters, (1800 + 10) / 3900f))
        assertEquals(5, runStripIndexAt(meters, 0.99f))
    }

    @Test
    fun tapShowsTooltip() {
        rule.setContent {
            IntervalTheme { RunTouchStrip(ladder, currentIndex = 1, remainingMeters = null, remainingSeconds = 20, planType = WorkoutType.INTERVAL) }
        }
        rule.onNodeWithTag(RUN_STRIP_TAG).performTouchInput { click(Offset(width * 0.01f, centerY)) }
        rule.onNodeWithText("Ходьба · 5:00 · пройден").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(2_500)
        rule.onNodeWithTag(RUN_TIP_TAG).assertDoesNotExist()
    }
}
