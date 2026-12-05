package com.olesya.intervalrun.ui.theme

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
@Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi")
class TabularTextTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun fitScaleBounds() {
        assertEquals(1f, fitScale(100f, 200f, 0.5f), 0f)
        assertEquals(0.8f, fitScale(250f, 200f, 0.5f), 0.0001f)
        assertEquals(0.625f, fitScale(1000f, 200f, 0.625f), 0f)
    }

    /** Значение на плашке бега, экран 320dp: 320 − поля 18×2 − отступ плашки 16×2 = 252dp. */
    @Test
    fun plateValuesFitNarrowScreen() {
        val results = mutableMapOf<String, Triple<Float, Float, Float>>()
        rule.setContent {
            IntervalTheme {
                val measurer = rememberTextMeasurer()
                val available = with(LocalDensity.current) { 252.dp.toPx() }
                val style = numbers(64)
                listOf("1 200 м", "12:30", "230 м", "12 345 м").forEach { text ->
                    val fitted = fittedStyle(text, style, available, 40.sp, measurer)
                    results[text] = Triple(tabularWidthPx(text, style, measurer), tabularWidthPx(text, fitted, measurer), fitted.fontSize.value)
                }
                results["available"] = Triple(available, available, 0f)
            }
        }
        rule.waitForIdle()
        val available = results.getValue("available").first
        val (_, fitted, size) = results.getValue("1 200 м")
        assertTrue("«1 200 м» fitted $fitted > $available", fitted <= available + 1f)
        assertTrue("min 40sp: $size", size >= 40f)
        assertTrue("«12:30» fitted ${results.getValue("12:30").second}", results.getValue("12:30").second <= available + 1f)
        val (longRaw, longFitted, longSize) = results.getValue("12 345 м")
        assertTrue("«12 345 м» overflows at 64sp: $longRaw", longRaw > available)
        assertTrue("«12 345 м» shrunk: $longSize", longSize in 40f..63.9f)
        assertTrue("«12 345 м» fitted $longFitted > $available", longFitted <= available + 1f)
        assertEquals("short value keeps 64sp", 64f, results.getValue("230 м").third, 0f)
    }
}
