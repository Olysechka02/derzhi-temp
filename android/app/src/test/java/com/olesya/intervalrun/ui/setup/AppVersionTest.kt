package com.olesya.intervalrun.ui.setup

import com.olesya.intervalrun.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {
    @Test
    fun versionLineShowsName() {
        assertEquals("Версия 0.261025.1505", AppVersion.text("0.261025.1505"))
    }

    @Test
    fun versionIsBuildTimeBased() {
        // «0.ггММдд.ЧЧмм»; код — минуты с 2026-01-01 UTC: больше прежнего 1 и любой сборки раньше.
        assertTrue(BuildConfig.VERSION_NAME, Regex("""0\.\d{6}\.\d{4}""").matches(BuildConfig.VERSION_NAME))
        assertTrue(BuildConfig.VERSION_CODE > 400_000)
    }
}
