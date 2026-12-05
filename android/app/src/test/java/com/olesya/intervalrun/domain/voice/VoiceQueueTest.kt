package com.olesya.intervalrun.domain.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceQueueTest {
    /** Fake output: clips finish only when the test calls [finishCurrent]. */
    private class FakeOut(var grant: Boolean = true) : AudioOut {
        val log = mutableListOf<String>()
        private var pending: (() -> Unit)? = null

        override fun requestFocus(): Boolean { log += "request"; return grant }
        override fun abandonFocus() { log += "abandon" }
        override fun play(clipId: String, onDone: () -> Unit) { log += "play:$clipId"; pending = onDone }
        override fun stop() { log += "stop"; pending = null }

        fun finishCurrent() { val p = pending; pending = null; p?.invoke() }
    }

    @Test
    fun isIdleTracksPlayback() {
        val out = FakeOut()
        val q = VoiceQueue(out)
        assertTrue(q.isIdle)
        q.say(listOf("a", "b"))
        assertFalse(q.isIdle)
        out.finishCurrent()
        assertFalse(q.isIdle)
        out.finishCurrent()
        assertTrue(q.isIdle)
        q.say(listOf("c"))
        q.onFocusLost()
        assertTrue(q.isIdle)
    }

    @Test
    fun abandonAfterPhrase() {
        val out = FakeOut()
        val q = VoiceQueue(out)
        q.say(listOf("a", "b", "c"))
        repeat(3) { out.finishCurrent() }
        assertEquals(listOf("request", "play:a", "play:b", "play:c", "abandon"), out.log)
        assertEquals(1, out.log.count { it == "abandon" })
    }

    @Test
    fun focusLossDropsCurrentAndReleases() {
        val out = FakeOut()
        val q = VoiceQueue(out)
        q.say(listOf("a", "b", "c"))
        q.onFocusLost()
        out.finishCurrent() // a late callback must not resume the phrase
        assertEquals(listOf("request", "play:a", "stop", "abandon"), out.log)

        out.log.clear()
        q.say(listOf("d"))
        out.finishCurrent()
        assertEquals(listOf("request", "play:d", "abandon"), out.log)
    }

    @Test
    fun sayWhileSpeakingQueuesAfterCurrent() {
        val out = FakeOut()
        val q = VoiceQueue(out)
        q.say(listOf("a", "b"))
        q.say(listOf("c"))
        repeat(3) { out.finishCurrent() }
        assertEquals(listOf("request", "play:a", "play:b", "play:c", "abandon"), out.log)
    }

    @Test
    fun deniedFocusDropsPhrase() {
        val out = FakeOut(grant = false)
        val q = VoiceQueue(out)
        q.say(listOf("a", "b"))
        assertEquals(listOf("request"), out.log)
        out.grant = true
        out.log.clear()
        q.say(listOf("c"))
        out.finishCurrent()
        assertEquals(listOf("request", "play:c", "abandon"), out.log)
    }

    @Test
    fun shutdownStopsAndIgnoresLaterSay() {
        val out = FakeOut()
        val q = VoiceQueue(out)
        q.say(listOf("a", "b"))
        q.shutdown()
        q.say(listOf("c"))
        assertEquals(listOf("request", "play:a", "stop", "abandon"), out.log)
    }

    @Test
    fun missingClipIsSkippedAndQueueDrains() {
        // Как AndroidAudioOut: файла нет в assets → onDone отложенно (main.post), без проигрывания.
        val posted = ArrayDeque<() -> Unit>()
        val log = mutableListOf<String>()
        val out = object : AudioOut {
            override fun requestFocus(): Boolean { log += "request"; return true }
            override fun abandonFocus() { log += "abandon" }
            override fun play(clipId: String, onDone: () -> Unit) {
                log += if (clipId == "gps_off") "missing:$clipId" else "play:$clipId"
                posted.addLast(onDone)
            }
            override fun stop() { log += "stop" }
        }
        val q = VoiceQueue(out)
        q.say(listOf("gps_off"))
        q.say(listOf("a"))
        while (posted.isNotEmpty()) posted.removeFirst().invoke()
        assertEquals(listOf("request", "missing:gps_off", "play:a", "abandon"), log)
    }
}
