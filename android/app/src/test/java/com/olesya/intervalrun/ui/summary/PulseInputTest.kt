package com.olesya.intervalrun.ui.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PulseInputTest {
    @Test fun digitsOnlyAndMaxThree() {
        assertEquals("159", filterPulseDigits("1a5-9x7"))
        assertEquals("", filterPulseDigits("abc"))
    }

    @Test fun emptyIsValidAndNull() {
        val p = parsePulse("")
        assertEquals(true, p.valid)
        assertNull(p.value)
    }

    @Test fun rangeBounds() {
        assertEquals(false, parsePulse("39").valid)
        assertEquals(true, parsePulse("40").valid)
        assertEquals(true, parsePulse("230").valid)
        assertEquals(false, parsePulse("231").valid)
        assertEquals(159, parsePulse("159").value)
        assertNull(parsePulse("231").value)
    }
}
