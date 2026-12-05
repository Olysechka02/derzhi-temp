package com.olesya.intervalrun.gym

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.olesya.intervalrun.MainActivity
import com.olesya.intervalrun.R
import com.olesya.intervalrun.domain.gym.stepper.StepperSnapshot
import com.olesya.intervalrun.domain.voice.Phrases
import com.olesya.intervalrun.domain.voice.VoiceQueue
import com.olesya.intervalrun.run.AndroidAudioOut
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Foreground-сервис блока степпера (только время, без GPS): тикает при погашенном экране (wake lock), ведёт голосом
 * («Уровень восемь, одна минута!», «Через десять секунд уровень шесть», поддержка, «Степпер готов!»; музыка
 * приглушается, как в беге). «Звуковые сигналы» (настройки): один высокий в начале отрезка, два коротких в конце —
 * в той же очереди, что и голос (тот же фокус с приглушением). В уведомлении — уровень, обратный отсчёт отрезка и кнопка паузы.
 * Блок кончился — сервис договаривает и уходит.
 */
class StepperService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var voice: VoiceQueue
    private var loop: Job? = null
    private var lastStartId = 0
    private var shownKey: Any? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val rnd = Random(System.currentTimeMillis())

    override fun onCreate() {
        super.onCreate()
        val out = AndroidAudioOut(this)
        voice = VoiceQueue(out)
        out.onFocusLost = voice::onFocusLost
        StepperRun.voice = { voice.say(it) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Степпер", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (!goForeground()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_PAUSE -> StepperRun.pause()
            ACTION_RESUME -> StepperRun.resume()
        }
        shownKey = null
        ensureLoop()
        return START_NOT_STICKY
    }

    private fun ensureLoop() {
        if (loop?.isActive == true) return
        acquireWakeLock()
        loop = scope.launch {
            while (true) {
                val a = StepperRun.active.value ?: break
                val now = System.currentTimeMillis()
                val beeps = com.olesya.intervalrun.voice.SoundPrefs.beeps(this@StepperService)
                a.runner.tick(now).forEach { voice.say(Phrases.stepper(it, a.runner.plan, rnd, beeps)) }
                if (a.runner.finished) {
                    StepperRun.complete()
                    break
                }
                notifyState(a.runner.snapshot(now))
                delay(TICK_MS)
            }
            // Даём договорить «Степпер готов!» (не дольше 4 с).
            var waited = 0L
            while (!voice.isIdle && waited < FINAL_VOICE_MAX_MS && StepperRun.active.value == null) {
                delay(100)
                waited += 100
            }
            if (StepperRun.active.value != null) {
                // Пока договаривали, начался новый блок — цикл перезапустится.
                loop = null
                ensureLoop()
                return@launch
            }
            ServiceCompat.stopForeground(this@StepperService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            releaseWakeLock()
            if (!stopSelfResult(lastStartId)) Log.i(TAG, "new start pending, keeping service")
        }
    }

    private fun notifyState(s: StepperSnapshot) {
        val key = Triple(s.index, s.paused, s.remainingSec / 60)
        if (key == shownKey) return
        shownKey = key
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(s))
    }

    @SuppressLint("InlinedApi") // ServiceCompat игнорирует тип на старых API
    private fun goForeground(): Boolean = try {
        val s = StepperRun.active.value?.runner?.snapshot(System.currentTimeMillis())
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(s), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        true
    } catch (e: Exception) {
        Log.e(TAG, "startForeground failed", e)
        false
    }

    private fun action(action: String, requestCode: Int) = PendingIntent.getService(
        this, requestCode, Intent(this, StepperService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(s: StepperSnapshot?): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(StepperRun.EXTRA_OPEN_STEPPER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_run_notification)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
        when {
            s == null || s.finished -> b.setContentTitle("Степпер готов!").setShowWhen(false)
            s.paused -> b.setContentTitle("Степпер на паузе · уровень ${s.segment.level}")
                .setContentText("осталось ~${(s.remainingSec + 59) / 60} мин")
                .setShowWhen(false)
                .addAction(0, "Продолжить", action(ACTION_RESUME, 1))
            else -> b.setContentTitle("Степпер · уровень ${s.segment.level}")
                .setContentText("до смены уровня · всего осталось ~${(s.remainingSec + 59) / 60} мин")
                // Обратный отсчёт отрезка рисует система — уведомление обновляется только на смене отрезка.
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis() + s.segmentRemainingSec * 1000L)
                .addAction(0, "Пауза", action(ACTION_PAUSE, 2))
        }
        return b.build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "IntervalRun:stepper")
            .apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_MAX_MS)
            }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    override fun onDestroy() {
        loop?.cancel()
        if (StepperRun.voice != null) StepperRun.voice = null
        voice.shutdown()
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_PAUSE = "com.olesya.intervalrun.stepper.PAUSE"
        const val ACTION_RESUME = "com.olesya.intervalrun.stepper.RESUME"

        private const val TAG = "StepperService"
        private const val CHANNEL_ID = "gym_stepper"
        private const val NOTIFICATION_ID = 3
        private const val TICK_MS = 250L
        private const val FINAL_VOICE_MAX_MS = 4_000L

        /** Блок ≤ 35 мин плюс паузы. */
        private const val WAKE_LOCK_MAX_MS = 90 * 60 * 1000L
    }
}
