package com.olesya.intervalrun.hr

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.olesya.intervalrun.MainActivity
import com.olesya.intervalrun.R

/**
 * Foreground-сервис (тип connectedDevice) — держит соединение с часами в зале и на степпере, когда экран погашен:
 * у тренировки зала нет своего сервиса на всё время (таймер отдыха живёт только между подходами), а без
 * foreground-сервиса Android замораживает приложение в фоне и пакеты пульса перестают приходить.
 * Во время бега не нужен: процесс держит RunService. Работает, пока у [HrMonitor] есть владелец «зал» или «степпер».
 */
class HrService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Пульс с часов", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!needed() || !goForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY // после смерти процесса соединение поднимет экран тренировки
    }

    @SuppressLint("InlinedApi") // ServiceCompat игнорирует тип на старых API
    private fun goForeground(): Boolean = try {
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        true
    } catch (e: Exception) {
        // Разрешение отозвано / запуск из фона запрещён: пульс пишется, пока приложение на экране.
        Log.w(TAG, "startForeground failed", e)
        false
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_run_notification)
            .setContentTitle("Пульс с часов")
            .setContentText("Записываю пульс тренировки")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val TAG = "HrService"
        private const val CHANNEL_ID = "hr"
        private const val NOTIFICATION_ID = 4

        /** Нужен ли сервис: идёт тренировка зала или блок степпера с часами. */
        fun needed(): Boolean = HrMonitor.owners().any { it == HrWorkouts.STEPPER || it.startsWith("gym:") }

        /** Запустить или остановить по [needed]. Без разрешения на подключение не запускается (Android 14 бы отказал). */
        fun update(context: Context) {
            val app = context.applicationContext
            val intent = Intent(app, HrService::class.java)
            if (needed()) {
                if (!HrPermissions.canConnect(app)) return
                try {
                    ContextCompat.startForegroundService(app, intent)
                } catch (e: Exception) {
                    Log.w(TAG, "cannot start heart rate service", e)
                }
            } else {
                runCatching { app.stopService(intent) }
            }
        }
    }
}
