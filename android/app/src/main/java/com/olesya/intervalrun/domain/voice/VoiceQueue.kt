package com.olesya.intervalrun.domain.voice

/** Вывод звука: фокус (с приглушением чужой музыки) и проигрывание одного клипа. */
interface AudioOut {
    fun requestFocus(): Boolean
    fun abandonFocus()
    fun play(clipId: String, onDone: () -> Unit)
    fun stop()
}

/**
 * Очередь клипов. Новая фраза во время речи встаёт после текущей (без прерывания).
 * Фокус запрашивается один раз на непрерывную пачку фраз и отдаётся один раз, когда очередь опустела.
 * [onFocusLost] (звонок, другое приложение забрало звук) сбрасывает всё, включая текущий клип.
 */
class VoiceQueue(private val out: AudioOut) {
    private val lock = Any()
    private val pending = ArrayDeque<String>()
    private var playing = false
    private var hasFocus = false
    private var closed = false
    private var generation = 0

    fun say(clips: List<String>) {
        synchronized(lock) {
            if (closed || clips.isEmpty()) return
            pending.addAll(clips)
            if (!playing) playNext()
        }
    }

    /** Ничего не звучит и не ждёт очереди. */
    val isIdle: Boolean
        get() = synchronized(lock) { !playing && pending.isEmpty() }

    fun onFocusLost() {
        synchronized(lock) { dropAll() }
    }

    fun shutdown() {
        synchronized(lock) {
            closed = true
            dropAll()
        }
    }

    private fun playNext() {
        val id = pending.removeFirstOrNull()
        if (id == null) {
            playing = false
            releaseFocus()
            return
        }
        if (!hasFocus) {
            if (!out.requestFocus()) {
                pending.clear()
                playing = false
                return
            }
            hasFocus = true
        }
        playing = true
        val gen = generation
        out.play(id) { onClipDone(gen) }
    }

    private fun onClipDone(gen: Int) {
        synchronized(lock) {
            if (gen != generation || !playing) return
            playNext()
        }
    }

    private fun dropAll() {
        generation++
        pending.clear()
        if (playing) {
            playing = false
            out.stop()
        }
        releaseFocus()
    }

    private fun releaseFocus() {
        if (hasFocus) {
            hasFocus = false
            out.abandonFocus()
        }
    }
}
