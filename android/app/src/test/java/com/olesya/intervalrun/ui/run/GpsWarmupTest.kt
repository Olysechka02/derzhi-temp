package com.olesya.intervalrun.ui.run

import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsWarmupTest {
    private var allowed = true
    private var starts = 0
    private var stops = 0
    private val s = WarmupSwitch({ allowed }, { starts++ }, { stops++ })

    @Test
    fun followsTheScreenLifecycle() {
        s.onEvent(Lifecycle.Event.ON_START)
        s.onEvent(Lifecycle.Event.ON_RESUME)
        assertEquals(1, starts)
        // Свернула приложение — прогрев выключен; вернулась — снова включён.
        s.onEvent(Lifecycle.Event.ON_PAUSE)
        s.onEvent(Lifecycle.Event.ON_STOP)
        assertEquals(1, stops)
        assertFalse(s.running)
        s.onEvent(Lifecycle.Event.ON_START)
        assertEquals(2, starts)
        s.off()
        assertEquals(2, stops)
    }

    @Test
    fun startsWhenPermissionIsGrantedLater() {
        allowed = false
        s.onEvent(Lifecycle.Event.ON_START)
        s.recheck()
        assertEquals(0, starts)
        allowed = true // ответила «Разрешить» в системном окне
        s.onEvent(Lifecycle.Event.ON_RESUME)
        assertTrue(s.running)
        assertEquals(1, starts)
        s.recheck()
        assertEquals(1, starts)
        // Не на экране — перепроверка ничего не включает.
        s.onEvent(Lifecycle.Event.ON_STOP)
        s.recheck()
        assertEquals(1, starts)
    }
}
