package com.olesya.intervalrun.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTabsTest {
    private val all = HomeTab.entries.toSet()

    @Test
    fun allThreeTabsAreOnByDefault() {
        assertEquals(all, HomeTabs.parse(null))
        assertEquals(all, HomeTabs.parse(""))
        assertEquals(all, HomeTabs.parse("мусор"))
    }

    @Test
    fun toggleOffAndOn() {
        val off = HomeTabs.toggle(all, HomeTab.STEPPER)!!
        assertEquals(setOf(HomeTab.RUN, HomeTab.GYM), off)
        assertEquals(all, HomeTabs.toggle(off, HomeTab.STEPPER))
    }

    @Test
    fun lastEnabledCannotBeSwitchedOff() {
        val one = setOf(HomeTab.GYM)
        assertEquals(null, HomeTabs.toggle(one, HomeTab.GYM))
        assertFalse(HomeTabs.canSwitchOff(one, HomeTab.GYM))
        assertTrue(HomeTabs.canSwitchOff(all, HomeTab.GYM))
    }

    @Test
    fun serializeRoundTrip() {
        val s = setOf(HomeTab.RUN, HomeTab.STEPPER)
        assertEquals(s, HomeTabs.parse(HomeTabs.serialize(s)))
    }

    @Test
    fun selectedFallsBackToFirstEnabledInOrder() {
        assertEquals(HomeTab.GYM, HomeTabs.resolve(HomeTab.GYM, all))
        assertEquals(HomeTab.GYM, HomeTabs.resolve(HomeTab.RUN, setOf(HomeTab.GYM, HomeTab.STEPPER)))
        assertEquals(HomeTab.STEPPER, HomeTabs.resolve(HomeTab.RUN, setOf(HomeTab.STEPPER)))
    }

    @Test
    fun legacyGymFlagMapsToTab() {
        assertEquals(HomeTab.GYM, HomeTabs.fromLegacy(true))
        assertEquals(HomeTab.RUN, HomeTabs.fromLegacy(false))
    }
}
