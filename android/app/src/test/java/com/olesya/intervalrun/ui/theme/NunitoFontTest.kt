package com.olesya.intervalrun.ui.theme

import android.content.Context
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Жирность заголовков: каждому весу — свой статический файл Nunito, и он правда рисуется толще. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-xhdpi")
class NunitoFontTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun familyHasFiveStaticFonts() {
        val fonts = (Nunito as FontListFontFamily).fonts
        assertEquals(
            listOf(FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold, FontWeight.Black),
            fonts.map { it.weight },
        )
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        fonts.forEach { f ->
            val res = (f as ResourceFont).resId
            assertTrue("no variation settings: ${f.weight}", f.variationSettings.settings.isEmpty())
            val bytes = ctx.resources.openRawResource(res).use { it.readBytes() }
            assertFalse("font for ${f.weight} must be static (no fvar)", hasTable(bytes, "fvar"))
            assertEquals("usWeightClass of ${f.weight}", f.weight.weight, weightClass(bytes))
        }
        assertEquals(5, fonts.map { (it as ResourceFont).resId }.distinct().size)
    }

    @Test
    fun heavierWeightsRenderWiderAndDarker() {
        val widths = mutableMapOf<FontWeight, Float>()
        val ink = mutableMapOf<FontWeight, Int>()
        val weights = listOf(FontWeight.Normal, FontWeight.Bold, FontWeight.Black)
        rule.setContent {
            IntervalTheme {
                val measurer = rememberTextMeasurer()
                val density = LocalDensity.current
                weights.forEach { w ->
                    val layout = measurer.measure("Ноги и ягодицы", TextStyle(fontFamily = Nunito, fontWeight = w, fontSize = 22.sp, color = Color.Black))
                    widths[w] = layout.size.width.toFloat()
                    // Тестовая картинка: текст рисуется в битмап тем же путём, что и на экране.
                    val bmp = ImageBitmap(layout.size.width, layout.size.height)
                    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bmp), Size(layout.size.width.toFloat(), layout.size.height.toFloat())) {
                        drawText(layout)
                    }
                    val px = bmp.toPixelMap()
                    var n = 0
                    for (x in 0 until px.width) for (y in 0 until px.height) if (px[x, y].alpha > 0.5f) n++
                    ink[w] = n
                }
            }
        }
        rule.waitForIdle()
        assertTrue("bold wider than regular: $widths", widths.getValue(FontWeight.Bold) > widths.getValue(FontWeight.Normal))
        assertTrue("black wider than bold: $widths", widths.getValue(FontWeight.Black) > widths.getValue(FontWeight.Bold))
        assertTrue("black has more ink than regular: $ink", ink.getValue(FontWeight.Black) > ink.getValue(FontWeight.Normal) * 13 / 10)
        assertTrue("bold has more ink than regular: $ink", ink.getValue(FontWeight.Bold) > ink.getValue(FontWeight.Normal))
    }

    private fun tables(bytes: ByteArray): Map<String, Int> {
        fun u16(i: Int) = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
        fun u32(i: Int) = (u16(i) shl 16) or u16(i + 2)
        val n = u16(4)
        return (0 until n).associate { k ->
            val rec = 12 + 16 * k
            String(bytes, rec, 4, Charsets.US_ASCII) to u32(rec + 8)
        }
    }

    private fun hasTable(bytes: ByteArray, tag: String) = tag in tables(bytes)

    private fun weightClass(bytes: ByteArray): Int {
        val os2 = tables(bytes).getValue("OS/2")
        return ((bytes[os2 + 4].toInt() and 0xFF) shl 8) or (bytes[os2 + 5].toInt() and 0xFF)
    }
}
