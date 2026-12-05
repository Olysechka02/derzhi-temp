package com.olesya.intervalrun.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** У каждой программы свой оттенок индиго; белый текст на нём читается. */
class ProgramColorsTest {
    private val ids = listOf("general", "arms", "old", "legs")

    @Test
    fun eachProgramHasItsOwnIndigoShade() {
        val gradients = ids.map { GymColors.programGradient(it) }
        assertEquals(4, gradients.distinct().size)
        assertEquals(listOf(Color(0xFF6C7CFF), Color(0xFF3F4BD1)), GymColors.programGradient("general"))
        assertEquals(GymColors.Gradient, GymColors.programGradient("import"))
        ids.forEach { assertEquals(GymColors.programGradient(it).first(), GymColors.programAccent(it)) }
    }

    /** Контраст белого с тёмным краем градиента ≥ 4.5 (WCAG AA), со светлым ≥ 3 (крупный текст). */
    @Test
    fun whiteTextContrast() {
        fun contrast(c: Color) = (1.05) / (c.luminance() + 0.05)
        ids.forEach { id ->
            val (light, dark) = GymColors.programGradient(id)
            assertTrue("$id dark ${contrast(dark)}", contrast(dark) >= 4.5)
            assertTrue("$id light ${contrast(light)}", contrast(light) >= 3.0)
        }
    }
}
