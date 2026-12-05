package com.olesya.intervalrun.run

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.olesya.intervalrun.domain.address.Addressing
import com.olesya.intervalrun.domain.voice.AudioOut
import com.olesya.intervalrun.domain.voice.VoiceAddress
import com.olesya.intervalrun.domain.voice.VoicePack
import com.olesya.intervalrun.domain.voice.VoicePacks
import com.olesya.intervalrun.voice.VoicePackStore
import java.io.FileNotFoundException

/**
 * Проигрывает клипы: голос — из выбранного пакета озвучки, а чего в нём нет — из assets/voice/<id>.ogg
 * ([VoicePacks.path]); [pack] спрашивается на каждый клип, так что выбор в настройках действует сразу. Фокус — AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK:
 * музыка Олеси приглушается на время фразы, а не останавливается, и возвращается после abandonFocus().
 *
 * Подключение: `val out = AndroidAudioOut(ctx); val queue = VoiceQueue(out); out.onFocusLost = queue::onFocusLost`.
 */
class AndroidAudioOut(
    context: Context,
    private val pack: () -> VoicePack? = { VoicePackStore.current(context) },
) : AudioOut {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    /** Вызывается, когда фокус отобрали (звонок, другое приложение). Обычно — VoiceQueue::onFocusLost. */
    @Volatile
    var onFocusLost: (() -> Unit)? = null

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ change ->
            // CAN_DUCK — система сама приглушает нашу речь, прерывать фразу не нужно.
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                onFocusLost?.invoke()
            }
        }, main)
        .build()

    private val lock = Any()
    private var player: MediaPlayer? = null

    override fun requestFocus(): Boolean =
        audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

    override fun abandonFocus() {
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    override fun play(clipId: String, onDone: () -> Unit) {
        synchronized(lock) {
            releasePlayer()
            val mp = MediaPlayer()
            try {
                val currentPack = runCatching(pack).getOrNull()
                // Обращение (род): у клипов с родом при мужском обращении играет вариант _m, если он есть, иначе прежний клип.
                val resolved = VoiceAddress.resolve(clipId, Addressing.current, currentPack, ::standardHas)
                appContext.assets.openFd(VoicePacks.path(resolved, currentPack)).use { afd ->
                    mp.setAudioAttributes(attributes)
                    mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
                mp.setOnCompletionListener { finished(it, onDone) }
                mp.setOnErrorListener { p, what, extra ->
                    Log.w(TAG, "clip $clipId error $what/$extra")
                    finished(p, onDone)
                    true
                }
                mp.prepare()
                mp.start()
                player = mp
            } catch (e: FileNotFoundException) {
                // Клип ещё не сгенерирован (voicegen) — пропускаем, очередь идёт дальше.
                Log.w(TAG, "clip $clipId missing in assets, skipped")
                mp.release()
                main.post(onDone)
            } catch (e: Exception) {
                Log.w(TAG, "clip $clipId failed", e)
                mp.release()
                // Пропускаем клип, но не рвём очередь; колбэк — асинхронно, чтобы не уходить в рекурсию.
                main.post(onDone)
            }
        }
    }

    override fun stop() {
        synchronized(lock) { releasePlayer() }
    }

    /** Есть ли клип в стандартном голосе сборки (assets/voice); список файлов читается один раз. */
    private val standardClips: Set<String> by lazy {
        runCatching { appContext.assets.list("voice")?.map { it.removeSuffix(".ogg") }?.toSet() }.getOrNull().orEmpty()
    }

    private fun standardHas(clipId: String): Boolean = clipId in standardClips

    private fun finished(mp: MediaPlayer, onDone: () -> Unit) {
        synchronized(lock) {
            if (player !== mp) return // уже остановлен через stop()
            releasePlayer()
        }
        onDone()
    }

    private fun releasePlayer() {
        player?.let {
            it.setOnCompletionListener(null)
            it.setOnErrorListener(null)
            runCatching { it.stop() }
            it.release()
        }
        player = null
    }

    private companion object {
        const val TAG = "AndroidAudioOut"
    }
}
