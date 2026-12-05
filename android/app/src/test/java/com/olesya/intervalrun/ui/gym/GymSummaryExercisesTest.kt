package com.olesya.intervalrun.ui.gym

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import com.olesya.intervalrun.domain.gym.GymSeed
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Правки 7, п. 5: блок «Упражнения» итога зала — одинаковые подходы одной строкой, разные столбиком. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class GymSummaryExercisesTest {
    @get:Rule
    val rule = createComposeRule()

    private fun set(i: Int, w: Double?, reps: Int?, sec: Int? = null) = GymSet("lat_pulldown", i, w, reps, sec, i.toLong())

    @Test
    fun layoutIsOneLineWhenSetsAreEqualAndColumnWhenTheyDiffer() {
        assertEquals(SetsLayout.None, GymFormat.setsLayout(emptyList()))
        assertEquals(SetsLayout.Same("3 × 12 · 40 кг"), GymFormat.setsLayout(listOf(set(0, 40.0, 12), set(1, 40.0, 12), set(2, 40.0, 12))))
        assertEquals(SetsLayout.Same("3 × 15"), GymFormat.setsLayout(listOf(set(0, null, 15), set(1, null, 15), set(2, null, 15))))
        assertEquals(SetsLayout.Same("2 × 60 с"), GymFormat.setsLayout(listOf(set(0, null, null, 60), set(1, null, null, 60))))
        assertEquals(SetsLayout.Same("1 × 8 · 22,5 кг"), GymFormat.setsLayout(listOf(set(0, 22.5, 8))))
        val col = GymFormat.setsLayout(listOf(set(0, 20.0, 12), set(1, 22.5, 12), set(2, 22.5, 10))) as SetsLayout.Column
        assertEquals(listOf("1 · 12 × 20 кг", "2 · 12 × 22,5 кг", "3 · 10 × 22,5 кг"), col.rows.map { it.text })
        // Вес 0 / не вписан — как без веса.
        assertEquals(listOf("1 · 12", "2 · 10"), (GymFormat.setsLayout(listOf(set(0, 0.0, 12), set(1, null, 10))) as SetsLayout.Column).rows.map { it.text })
        assertEquals(listOf("1 · 60 с", "2 · 45 с"), (GymFormat.setsLayout(listOf(set(0, null, null, 60), set(1, null, null, 45))) as SetsLayout.Column).rows.map { it.text })
        // Порядок — по номеру подхода, а не по порядку в списке.
        assertEquals(listOf("1 · 12 × 20 кг", "2 · 10 × 20 кг"), (GymFormat.setsLayout(listOf(set(1, 20.0, 10), set(0, 20.0, 12))) as SetsLayout.Column).rows.map { it.text })
    }

    @Test
    fun equalSetsAreOneLineAndDifferingSetsAreAColumn() {
        val ex = GymSeed.exercise("lat_pulldown")!!
        rule.setContent {
            IntervalTheme {
                androidx.compose.foundation.layout.Column {
                    ExerciseSummaryRow(
                        ex.name, ex, GymFormat.setsLayout(listOf(set(0, 40.0, 12), set(1, 40.0, 12), set(2, 40.0, 12))),
                        first = true, onClick = null,
                    )
                    ExerciseSummaryRow(
                        "Румынская становая тяга", null,
                        GymFormat.setsLayout(listOf(set(0, 20.0, 12), set(1, 22.5, 12), set(2, 22.5, 10))),
                        first = false, onClick = null,
                    )
                }
            }
        }
        rule.onNodeWithText("3 × 12 · 40 кг").assertIsDisplayed()
        assertEquals(1, rule.onAllNodesWithTag(GYM_SUMMARY_SETS_SAME_TAG).fetchSemanticsNodes().size)
        // Столбик: три строки, в каждой номер, повторы и вес отдельными ячейками.
        for (i in 0..2) rule.onNodeWithTag(gymSummarySetRowTag("Румынская становая тяга", i)).assertIsDisplayed()
        assertEquals(2, rule.onAllNodesWithText("22,5 кг", useUnmergedTree = true).fetchSemanticsNodes().size)
        rule.onNodeWithText("Румынская становая тяга").assertIsDisplayed()
    }

    @Test
    fun skippedExerciseSaysSo() {
        rule.setContent { IntervalTheme { ExerciseSummaryRow("Планка", null, SetsLayout.None, first = true, onClick = null) } }
        rule.onNodeWithText("пропущено").assertIsDisplayed()
    }

    @Test
    fun longNameIsCutAfterTwoLines() {
        val long = "Очень длинное название упражнения которое точно не поместится в две строки на узком экране телефона и ещё немного"
        rule.setContent { IntervalTheme { ExerciseSummaryRow(long, null, SetsLayout.Same("3 × 12"), first = true, onClick = null) } }
        val node = rule.onNodeWithText(long).fetchSemanticsNode()
        val h = node.boundsInRoot.height
        // Две строки по 19 sp и не больше (с запасом на масштаб).
        assertTrue("height $h", h < 19 * 2 * 3.0f)
    }
}
