package com.olesya.intervalrun.ui

import android.content.Context
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Правки 5, п. 5: экран не гаснет в приложении (кроме экрана бега), настройка «Не гасить экран». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenAwakeTest {
    @get:Rule
    val rule = createComposeRule()

    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun tearDown() = ScreenPrefs.setKeepOn(ctx, true)

    @Test
    fun everywhereButTheRunScreen() {
        assertTrue(ScreenAwake.shouldKeepOn(Routes.HOME, true))
        assertTrue(ScreenAwake.shouldKeepOn(Routes.GYM_EX, true))
        assertTrue(ScreenAwake.shouldKeepOn(Routes.STEPPER_SOLO, true))
        assertTrue(ScreenAwake.shouldKeepOn(Routes.SUMMARY, true))
        assertFalse(ScreenAwake.shouldKeepOn(Routes.RUN, true))
        assertFalse(ScreenAwake.shouldKeepOn(Routes.HOME, false))
    }

    @Test
    fun viewFlagFollowsRouteAndSetting() {
        assertTrue(ScreenPrefs.keepOn(ctx)) // по умолчанию включено
        var route by mutableStateOf<String?>(Routes.STEPPER_SOLO)
        var view: View? = null
        rule.setContent {
            IntervalTheme {
                view = LocalView.current
                KeepScreenAwakeFor(route)
                ScreenSettingsRoute()
            }
        }
        rule.waitForIdle()
        assertTrue(view!!.keepScreenOn)
        route = Routes.RUN
        rule.waitForIdle()
        assertFalse(view!!.keepScreenOn)
        route = Routes.HOME
        rule.waitForIdle()
        assertTrue(view!!.keepScreenOn)
        // Выключила в настройках — гаснет как обычно, и это запоминается.
        rule.onNodeWithTag(SCREEN_KEEP_ON_TAG).performClick()
        rule.waitForIdle()
        assertFalse(view!!.keepScreenOn)
        assertEquals(false, ScreenPrefs.keepOn(ctx))
    }
}
