package com.olesya.intervalrun.ui.gym

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.gym.MuscleGroup
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Как картинка упражнения выглядит на тёмной теме: без белой рамки и без вспышки при смене кадров. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class ExerciseImageLookTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** Пиксели картинки: окно рисуется в bitmap, вырезается область узла. */
    private fun capture(): Bitmap {
        rule.waitForIdle()
        val root = rule.activity.window.decorView
        val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { root.draw(Canvas(full)) }
        val b = rule.onNodeWithTag(EXERCISE_IMAGE_TAG).fetchSemanticsNode().boundsInWindow
        return Bitmap.createBitmap(full, b.left.toInt(), b.top.toInt(), b.width.toInt(), b.height.toInt())
    }

    private fun luminance(bmp: Bitmap): Double {
        var sum = 0.0
        var n = 0
        for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) {
            val c = bmp.getPixel(x, y)
            sum += 0.299 * android.graphics.Color.red(c) + 0.587 * android.graphics.Color.green(c) + 0.114 * android.graphics.Color.blue(c)
            n++
        }
        return sum / n
    }

    private fun waitForImage() = rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(EXERCISE_IMAGE_TAG)).fetchSemanticsNodes().isNotEmpty() }

    /** Без белой подложки и рамки: у края — само фото (у «Планки» тёмная стена), а не белый. */
    @Test
    fun noWhiteFrameOrBarsAroundPhoto() {
        rule.setContent {
            IntervalTheme { ExerciseAnimation("plank", MuscleGroup.CORE, Modifier.fillMaxWidth().height(220.dp)) }
        }
        waitForImage()
        val bmp = capture()
        for (p in listOf(bmp.width / 20 to bmp.height / 2, bmp.width - bmp.width / 20 to bmp.height / 2, bmp.width / 2 to 6)) {
            val c = bmp.getPixel(p.first, p.second)
            val bright = minOf(android.graphics.Color.red(c), android.graphics.Color.green(c), android.graphics.Color.blue(c))
            assertTrue("pixel $p is white-ish: ${Integer.toHexString(c)}", bright < 200)
        }
    }

    /** Смена кадров 0 ↔ 1 без вспышки: в переходе картинка не ярче обоих кадров. */
    @Test
    fun frameChangeHasNoBrightnessFlash() {
        rule.setContent {
            IntervalTheme { ExerciseAnimation("plank", MuscleGroup.CORE, Modifier.fillMaxWidth().height(220.dp)) }
        }
        waitForImage()
        rule.mainClock.autoAdvance = false
        val first = luminance(capture())
        val samples = mutableListOf<Double>()
        // ~1,6 с: кадр 0, переход на кадр 1 (через 1 с), кадр 1 устоялся.
        repeat(32) {
            rule.mainClock.advanceTimeBy(50)
            samples += luminance(capture())
        }
        // Кадр A — до перехода, кадр B — после (устоялся); между ними — промежуточные смеси.
        val frameA = first
        val frameB = samples.last()
        assertTrue("no frame change seen: $frameA $samples", kotlin.math.abs(frameB - frameA) > 0.3)
        val peak = samples.max()
        assertTrue("flash: peak $peak > max(A $frameA, B $frameB) $samples", peak <= maxOf(frameA, frameB) + 1.0)
    }
}
