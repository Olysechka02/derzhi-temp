package com.olesya.intervalrun.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Тёмная тема: текст без явного цвета (экран «Настройка телефона») должен быть светлым, а не чёрным по умолчанию. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ThemeContentColorTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun contentInsideThemeUsesOnBackground() {
        var content = Color.Unspecified
        var expected = Color.Unspecified
        compose.setContent {
            IntervalTheme {
                content = LocalContentColor.current
                expected = MaterialTheme.colorScheme.onBackground
            }
        }
        compose.waitForIdle()
        assertEquals(expected, content)
    }
}
