package com.olesya.intervalrun.ui.achievements

import android.os.Bundle
import com.olesya.intervalrun.domain.achievements.Achievements
import com.olesya.intervalrun.ui.Routes
import com.olesya.intervalrun.ui.isFreshSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AchievementIconsTest {
    @Test fun everyAchievementHasOwnIcon() {
        assertEquals(Achievements.catalog.keys, AchievementIcons.ids)
    }

    @Test fun celebrateOnlyOnFreshSummary() {
        fun b(key: String, v: Boolean) = Bundle().apply { putBoolean(key, v) }
        assertTrue(isFreshSummary(Routes.SUMMARY, b("fromHistory", false)))
        assertFalse(isFreshSummary(Routes.SUMMARY, b("fromHistory", true)))
        assertTrue(isFreshSummary(Routes.GYM_SUMMARY, b("fromHistory", false)))
        assertFalse(isFreshSummary(Routes.GYM_SUMMARY, b("fromHistory", true)))
        assertTrue(isFreshSummary(Routes.STEPPER_AFTER, b("view", false)))
        assertFalse(isFreshSummary(Routes.STEPPER_AFTER, b("view", true)))
        assertFalse(isFreshSummary(Routes.HOME, null))
        assertFalse(isFreshSummary(Routes.HISTORY, null))
    }
}
