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

/**
 * Foreground-сервис таймера отдыха: тикает при погашенном экране (wake lock), говорит
 * «Через десять секунд следующий подход» и «Отдых закончился, погнали» (музыка приглушается, как в беге),
 * в уведомлении — обратный отсчёт и кнопки «+15 с» / «Пропустить». Отдых кончился и голос договорил — сервис уходит.
 */
class GymTimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var voice: VoiceQueue
    private var loop: Job? = null
    private var lastStartId = 0
    private var shownEnd: Long? = -1L
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        val out = AndroidAudioOut(this)
        voice = VoiceQueue(out)
        out.onFocusLost = voice::onFocusLost
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Отдых в зале", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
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
            ACTION_PLUS -> GymTimer.add(STEP_SEC)
            ACTION_MINUS -> GymTimer.add(-STEP_SEC)
            ACTION_SKIP -> GymTimer.skip()
        }
        shownEnd = -1L
        ensureLoop()
        return START_NOT_STICKY // после смерти процесса таймер не восстанавливается — подходы уже в базе
    }

    private fun ensureLoop() {
        if (loop?.isActive == true) return
        acquireWakeLock()
        loop = scope.launch {
            while (true) {
                val beeps = com.olesya.intervalrun.voice.SoundPrefs.beeps(this@GymTimerService)
                GymTimer.tick(System.currentTimeMillis()).forEach { voice.say(Phrases.rest(it, beeps)) }
                if (!GymTimer.running) {
                    notifyState()
                    // Даём договорить «Отдых закончился» (не дольше 4 с), потом уходим.
                    var waited = 0L
                    while (!voice.isIdle && waited < FINAL_VOICE_MAX_MS && !GymTimer.running) {
                        delay(100)
                        waited += 100
                    }
                    if (!GymTimer.running) break
                }
                notifyState()
                delay(TICK_MS)
            }
            ServiceCompat.stopForeground(this@GymTimerService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            releaseWakeLock()
            // Пока голос договаривал, мог прийти новый старт — тогда его onStartCommand снова запустит цикл.
            if (!stopSelfResult(lastStartId)) Log.i(TAG, "new start pending, keeping service")
        }
    }

    private fun notifyState() {
        val end = GymTimer.state.value?.endAtMs
        if (end == shownEnd) return
        shownEnd = end
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(end))
    }

    @SuppressLint("InlinedApi") // ServiceCompat игнорирует тип на старых API
    private fun goForeground(): Boolean = try {
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(GymTimer.state.value?.endAtMs),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        true
    } catch (e: Exception) {
        Log.e(TAG, "startForeground failed", e)
        false
    }

    private fun action(action: String, requestCode: Int) = PendingIntent.getService(
        this, requestCode, Intent(this, GymTimerService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(endAtMs: Long?): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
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
        if (endAtMs != null) {
            // Обратный отсчёт рисует система — уведомление не нужно обновлять каждую секунду.
            b.setContentTitle("Отдых")
                .setContentText("до следующего подхода")
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setShowWhen(true)
                .setWhen(endAtMs)
                .addAction(0, "−15 с", action(ACTION_MINUS, 1))
                .addAction(0, "+15 с", action(ACTION_PLUS, 2))
                .addAction(0, "Пропустить", action(ACTION_SKIP, 3))
        } else {
            b.setContentTitle("Отдых закончился").setContentText("Погнали!").setShowWhen(false)
        }
        return b.build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "IntervalRun:gymRest")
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
        voice.shutdown()
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_PLUS = "com.olesya.intervalrun.gym.PLUS"
        const val ACTION_MINUS = "com.olesya.intervalrun.gym.MINUS"
        const val ACTION_SKIP = "com.olesya.intervalrun.gym.SKIP"
        const val STEP_SEC = 15

        private const val TAG = "GymTimerService"
        private const val CHANNEL_ID = "gym_rest"
        private const val NOTIFICATION_ID = 2
        private const val TICK_MS = 250L
        private const val FINAL_VOICE_MAX_MS = 4_000L
        private const val WAKE_LOCK_MAX_MS = 30 * 60 * 1000L
    }
}
