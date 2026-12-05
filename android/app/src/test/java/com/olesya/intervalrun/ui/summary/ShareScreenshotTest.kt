package com.olesya.intervalrun.ui.summary

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Правки 7, п. 6: «Поделиться» — снимок содержимого итога на фоне приложения, с подписью, не выше двух экранов. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-xhdpi")
class ShareScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private fun capture(
        // Настоящий снимок слоя нужен GPU (в Robolectric его нет): по умолчанию проверяем, что слой записан целиком — размер и потолок.
        snapshot: suspend (androidx.compose.ui.graphics.layer.GraphicsLayer) -> Bitmap? = { layer ->
            Bitmap.createBitmap(layer.size.width, layer.size.height, Bitmap.Config.ARGB_8888)
        },
        content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
    ): Bitmap {
        var bmp by mutableStateOf<Bitmap?>(null)
        var done by mutableStateOf(false)
        // В тесте вид сам не рисуется по кадрам системы: пока снимок не разрешён (ready), окно отрисовывается
        // принудительно (captureToImage), и только потом хост снимает слой.
        var ready by mutableStateOf(false)
        var root: android.view.View? = null
        rule.setContent {
            root = androidx.compose.ui.platform.LocalView.current.rootView
            IntervalTheme {
                if (!done) ShareCaptureHost(
                        onBitmap = { bmp = it; done = true }, ready = ready,
                        snapshot = snapshot,
                        content = content,
                    )
            }
        }
        rule.waitForIdle()
        val v = root!!
        val frame = Bitmap.createBitmap(v.width.coerceAtLeast(1), v.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(frame)) }
        rule.runOnUiThread { ready = true }
        rule.waitForIdle()
        rule.waitUntil(10_000) { done }
        assertNotNull(bmp)
        return bmp!!
    }

    private fun assertNotNull(b: Bitmap?) = org.junit.Assert.assertNotNull("снимок не получен", b)

    @Test
    fun shortContentGivesScreenWideImageWithSignatureHeight() {
        val b = capture { Box(Modifier.fillMaxWidth().height(100.dp).background(Color.Red)) { Text("итог") } }
        // 400 dp × 2 (xhdpi): картинка во всю ширину экрана.
        assertEquals(800, b.width)
        // Содержимое 100 dp + подпись + отступы — заметно ниже экрана.
        assertTrue("height ${b.height}", b.height in 250..900)
        // Цвета и фон — дело настоящего снимка слоя (GPU, на устройстве); здесь проверяются размеры записанного слоя.
    }

    @Test
    fun longContentIsCappedAtTwoScreens() {
        val b = capture { repeat(30) { Box(Modifier.fillMaxWidth().height(100.dp).background(Color.Blue)) } }
        // Экран 800 dp = 1600 px, потолок — два экрана.
        assertTrue("height ${b.height}", b.height <= 2 * 1600)
        assertTrue("height ${b.height}", b.height > 1600)
    }
}
