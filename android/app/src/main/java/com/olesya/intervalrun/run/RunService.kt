package com.olesya.intervalrun.run

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.MainActivity
import com.olesya.intervalrun.R
import com.olesya.intervalrun.data.Repository
import com.olesya.intervalrun.domain.gps.Fix
import com.olesya.intervalrun.domain.gps.LocationAccess
import com.olesya.intervalrun.domain.gps.SourceMerge
import com.olesya.intervalrun.domain.model.Segment
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.run.RunEvent
import com.olesya.intervalrun.domain.run.RunSnapshot
import com.olesya.intervalrun.domain.run.WorkoutRunner
import com.olesya.intervalrun.domain.voice.AudioOut
import com.olesya.intervalrun.domain.voice.Phrases
import com.olesya.intervalrun.domain.voice.VoiceQueue
import com.olesya.intervalrun.hr.HrWorkouts
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlin.random.Random

/**
 * Foreground-сервис записи тренировки. Владеет [WorkoutRunner]; всё состояние трогается только
 * с главного потока (тики — корутина на Main, фиксы — колбэк на главном Looper).
 * START_STICKY: после убийства процесса система перезапускает сервис с intent == null → восстановление
 * из [Repository.activeRun].
 */
class RunService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dbLock = Mutex()
    private val rnd = Random.Default

    private lateinit var repo: Repository
    private lateinit var location: LocationSource
    private lateinit var audio: IdleAwareAudioOut
    private lateinit var voice: VoiceQueue

    private var sessionStarted = false
    private var finishing = false
    private var runner: WorkoutRunner? = null
    private var segments: List<Segment> = emptyList()
    private var runId: Long? = null
    private var logic: RunSessionLogic? = null
    private var persistedFixes = 0
    private var tickJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var locationReceiverRegistered = false

    /** Системная геолокация включена/выключена во время тренировки. Колбэк — на главном потоке. */
    private val locationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            checkLocationEnabled()
        }
    }

    override fun onCreate() {
        super.onCreate()
        repo = (application as IntervalApp).repository
        location = LocationSource(this)
        val out = AndroidAudioOut(this)
        audio = IdleAwareAudioOut(out)
        voice = VoiceQueue(audio)
        out.onFocusLost = voice::onFocusLost
        createChannel()
        RunController.attach(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!goForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (sessionStarted) return START_STICKY // повторный старт при уже идущей тренировке — игнорируем
        sessionStarted = true
        val action = intent?.action
        scope.launch {
            try {
                val active = repo.activeRun()
                when {
                    active != null && restore(active) -> Unit
                    action == ACTION_START -> startNew(intent)
                    else -> stopAll() // перезапуск системой, а тренировки уже нет
                }
            } catch (e: Exception) {
                Log.e(TAG, "cannot start session", e)
                RunController.onServiceError("Не удалось начать запись тренировки")
                stopAll()
            }
        }
        return START_STICKY
    }

    private suspend fun startNew(intent: Intent) {
        val queueItemId = if (intent.hasExtra(EXTRA_QUEUE_ITEM_ID)) intent.getLongExtra(EXTRA_QUEUE_ITEM_ID, 0) else null
        val plan: WorkoutPlan? = intent.getStringExtra(EXTRA_PLAN_JSON)
            ?.let { Json.decodeFromString(WorkoutPlan.serializer(), it) }
            ?: queueItemId?.let { id -> repo.queue().first().firstOrNull { it.id == id }?.plan }
        val now = System.currentTimeMillis()
        val r = WorkoutRunner(plan, now)
        val id = repo.startRun(queueItemId, plan)
        repo.saveSnapshot(id, r.snapshot()) // чтобы activeRun() видел тренировку сразу
        begin(id, r, plan, RunSessionLogic(now, announceSearchingGps = true), persisted = 0)
    }

    /** @return false — тренировку не восстановить: она закрыта как незасчитанная, можно начинать новую. */
    private suspend fun restore(active: Pair<Long, RunSnapshot>): Boolean {
        val (id, snap) = active
        val plan: WorkoutPlan?
        val r: WorkoutRunner
        try {
            plan = repo.runPlan(id)
            r = WorkoutRunner.restore(snap, plan)
        } catch (e: Exception) {
            Log.e(TAG, "run $id cannot be restored, abandoning", e)
            repo.abandonRun(id)
            return false
        }
        if (snap.finished) {
            // Умерли между финишем и записью итога — просто дописываем итог, без голоса и GPS.
            runId = id
            runner = r
            segments = plan?.segments().orEmpty()
            persistedFixes = snap.track.size
            RunController.onRunStarted(id, plan)
            finalizeRun() // → RunController.onRunFinished: приложение откроет итог
            return true
        }
        voice.say(Phrases.resumeRun()) // до begin: «Геолокация выключена», если она будет, звучит после
        begin(id, r, plan, RunSessionLogic(System.currentTimeMillis(), announceSearchingGps = true), snap.track.size)
        return true
    }

    private fun begin(id: Long, r: WorkoutRunner, plan: WorkoutPlan?, l: RunSessionLogic, persisted: Int) {
        runId = id
        runner = r
        segments = plan?.segments().orEmpty()
        logic = l
        persistedFixes = persisted
        RunController.onRunStarted(id, plan)
        acquireWakeLock()
        // Пульс с часов: подключение по адресу, без поиска; держится этим foreground-сервисом.
        HrWorkouts.runStarted(System.currentTimeMillis() - r.state.elapsedSeconds * 1000L)
        r.noteGpsEnvironment(
            fineLocation = LocationSource.locationAccess(this) == LocationAccess.FINE,
            batteryExempt = LocationSource.batteryExempt(this),
        )
        if (!location.start(::onFix)) {
            RunController.onServiceError("Нет доступа к точной геолокации — трек не пишется")
        }
        registerLocationReceiver()
        checkLocationEnabled()
        tickJob = scope.launch {
            while (isActive) {
                tick()
                delay(TICK_MS)
            }
        }
        publish(System.currentTimeMillis())
    }

    private fun onFix(fix: Fix) {
        val r = runner ?: return
        if (finishing) return
        val now = System.currentTimeMillis()
        val l = logic
        // Два источника сразу, в трек идёт один — главный; точки второго, пока главный жив, не берём.
        val admit = l?.admit(fix) ?: SourceMerge.Admit.PASS
        if (admit == SourceMerge.Admit.SKIP) {
            r.noteSkippedFix(fix)
            return
        }
        val before = r.gpsDiagnostics().accepted
        val events = r.onFix(fix, sourceSwitch = admit == SourceMerge.Admit.SWITCH)
        // Сторожа и выбор главного источника — по принятым точкам: выброшенные фильтром не значат, что GPS работает.
        l?.onFix(now, accepted = r.gpsDiagnostics().accepted > before, fix = fix)
        handle(events)
    }

    private fun tick() {
        val r = runner ?: return
        val l = logic ?: return
        if (finishing) return
        val now = System.currentTimeMillis()
        handle(r.onTick(now))
        if (finishing) return
        // Периодическая перепроверка: broadcast о смене геолокации на некоторых прошивках теряется.
        checkLocationEnabled()
        if (l.shouldResubscribe(now, paused = r.state.paused)) {
            Log.i(TAG, "no accepted GPS fix, resubscribing (new request first, old one removed after)")
            r.noteGpsResubscribe()
            location.resubscribe(::onFix)
        }
        when (l.gpsSignal(now, paused = r.state.paused)) {
            GpsSignal.LOST -> {
                r.noteGpsLost()
                voice.say(Phrases.gpsLost())
            }
            GpsSignal.LOST_SILENT -> r.noteGpsLost()
            GpsSignal.LOST_VOICE_ONLY -> voice.say(Phrases.gpsLost())
            GpsSignal.BACK -> voice.say(Phrases.gpsBack())
            GpsSignal.NONE -> Unit
        }
        if (l.shouldAnnounceSearchingGps(now, paused = r.state.paused)) voice.say(Phrases.searchingGps())
        if (l.shouldFlush(now)) scope.launch { flush() }
        publish(now)
    }

    private fun checkLocationEnabled() {
        val l = logic ?: return
        if (finishing) return
        when (l.onLocationEnabled(location.isLocationEnabled(), System.currentTimeMillis())) {
            LocationAction.RESUBSCRIBE -> {
                Log.i(TAG, "location enabled, resubscribing")
                location.resubscribe(::onFix)
            }
            LocationAction.ANNOUNCE_GPS_OFF -> voice.say(Phrases.gpsOff())
            LocationAction.NONE -> Unit
        }
    }

    private fun registerLocationReceiver() {
        if (locationReceiverRegistered) return
        val filter = IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION).apply {
            addAction(LocationManager.MODE_CHANGED_ACTION)
        }
        // Системные broadcast'ы доходят и до NOT_EXPORTED; потерянный broadcast страхует проверка в tick().
        ContextCompat.registerReceiver(this, locationReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        locationReceiverRegistered = true
    }

    private fun unregisterLocationReceiver() {
        if (!locationReceiverRegistered) return
        runCatching { unregisterReceiver(locationReceiver) }
        locationReceiverRegistered = false
    }

    private fun handle(events: List<RunEvent>) {
        if (events.isEmpty()) return
        val (clips, finished) = RunSessionLogic.clipsFor(events, rnd, com.olesya.intervalrun.voice.SoundPrefs.beeps(this))
        voice.say(clips)
        if (finished) finalizeRun()
    }

    fun requestPause() {
        val r = runner ?: return
        if (finishing) return
        val now = System.currentTimeMillis()
        val wasPaused = r.state.paused
        r.pause(now)
        // Пауза ставится одним касанием (в поясе — случайно телом), поэтому её всегда слышно.
        if (!wasPaused && r.state.paused) voice.say(Phrases.pauseOn())
        logic?.flushed(now)
        scope.launch { flush() }
        publish(now, force = true)
    }

    fun requestResume() {
        val r = runner ?: return
        if (finishing) return
        val now = System.currentTimeMillis()
        val wasPaused = r.state.paused
        r.resume(now)
        if (wasPaused && !r.state.paused) {
            logic?.onResumed(now)
            voice.say(Phrases.pauseOff())
        }
        publish(now, force = true)
    }

    fun requestFinish() {
        val r = runner ?: return
        if (finishing) return
        handle(r.finish(System.currentTimeMillis()))
    }

    /** Финиш (вручную или конец плана): сброс, запись итога, снятие foreground, голос — максимум 3 с. */
    private fun finalizeRun() {
        if (finishing) return
        finishing = true
        tickJob?.cancel()
        location.stop()
        unregisterLocationReceiver()
        val voiceIdle = CompletableDeferred<Unit>()
        audio.onIdle = {
            voiceIdle.complete(Unit)
            RunController.onServiceVoiceIdle(true)
        }
        // До onRunFinished: экран итога должен увидеть, что голос сервиса ещё занят.
        if (voice.isIdle) voiceIdle.complete(Unit) else RunController.onServiceVoiceIdle(false)
        publish(System.currentTimeMillis(), force = true)
        scope.launch {
            val r = runner
            val id = runId
            if (r != null && id != null) {
                try {
                    flush()
                    val st = r.state
                    dbLock.withLock { repo.finishRun(id, st.results, st.totalMeters, st.elapsedSeconds) }
                    // До итога: пульс с часов (≥ 50% времени) уже в полях, как будто внесла сама.
                    runCatching { dbLock.withLock { HrWorkouts.runFinished(repo, id) } }
                        .onFailure { Log.w(TAG, "heart rate not saved", it) }
                    // «Диагностика GPS» при тренировке (файл, без миграции); ошибка записи итог не ломает.
                    runCatching { GpsDiagStore.save(this@RunService, id, r.gpsDiagnostics()) }
                        .onFailure { Log.w(TAG, "gps diagnostics not saved", it) }
                    RunController.onRunFinished(id)
                } catch (e: Exception) {
                    // Тренировка останется незавершённой в базе и восстановится при следующем открытии.
                    Log.e(TAG, "finishRun failed", e)
                    RunController.onServiceError("Не удалось сохранить тренировку")
                }
            }
            ServiceCompat.stopForeground(this@RunService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            withTimeoutOrNull(FINAL_VOICE_MAX_MS) { voiceIdle.await() }
            RunController.onServiceVoiceIdle(true)
            stopAll()
        }
    }

    /** Новые точки трека + снимок; срез берётся синхронно, запись — по очереди под mutex. */
    private suspend fun flush() {
        val r = runner ?: return
        val id = runId ?: return
        val track = r.state.track
        val fresh = if (track.size > persistedFixes) track.subList(persistedFixes, track.size).toList() else emptyList()
        persistedFixes = track.size
        val snap = r.snapshot()
        try {
            dbLock.withLock {
                // Сначала точки, потом снимок: при смерти между ними возможен дубль точки, но не потеря.
                repo.appendFixes(id, fresh)
                repo.saveSnapshot(id, snap)
            }
        } catch (e: Exception) {
            Log.e(TAG, "flush failed", e)
        }
    }

    private fun publish(nowMs: Long, force: Boolean = false) {
        val r = runner ?: return
        val st = r.state.let { s -> if (logic?.gpsLost == true && !s.finished && !s.paused) s.copy(gpsLost = true) else s }
        RunController.publish(st)
        val text = RunNotificationText.of(
            segments, st.currentIndex, st.totalMeters, st.paused, st.finished,
            remainingMeters = st.segmentRemainingMeters, remainingSeconds = st.segmentRemainingSeconds,
        )
        val l = logic
        if (force || l == null || l.shouldUpdateNotification(nowMs, text)) {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(text))
        }
    }

    @SuppressLint("InlinedApi") // ServiceCompat игнорирует тип на API < 29
    private fun goForeground(): Boolean = try {
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification("Тренировка начинается"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
        true
    } catch (e: Exception) {
        // Нет разрешения / запуск из фона запрещён — не падаем; восстановимся при открытии приложения.
        Log.e(TAG, "startForeground failed", e)
        RunController.onServiceError("Не удалось запустить запись тренировки")
        false
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Тренировка", NotificationManager.IMPORTANCE_LOW).apply {
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_run_notification)
            .setContentTitle("Тренировка")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "IntervalRun:run")
            .apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_MAX_MS)
            }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun stopAll() {
        HrWorkouts.runStopped()
        tickJob?.cancel()
        location.stop()
        unregisterLocationReceiver()
        voice.shutdown()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        HrWorkouts.runStopped()
        tickJob?.cancel()
        location.stop()
        unregisterLocationReceiver()
        voice.shutdown()
        releaseWakeLock()
        RunController.onServiceVoiceIdle(true)
        RunController.detach(this)
        scope.cancel()
        super.onDestroy()
    }

    /** Обёртка, сообщающая, что очередь фраз опустела (VoiceQueue отдаёт фокус после последнего клипа). */
    private class IdleAwareAudioOut(private val inner: AudioOut) : AudioOut by inner {
        @Volatile
        var onIdle: (() -> Unit)? = null

        override fun abandonFocus() {
            inner.abandonFocus()
            onIdle?.invoke()
        }
    }

    companion object {
        const val ACTION_START = "com.olesya.intervalrun.run.START"
        const val ACTION_RESTORE = "com.olesya.intervalrun.run.RESTORE"
        const val EXTRA_QUEUE_ITEM_ID = "queueItemId"
        const val EXTRA_PLAN_JSON = "planJson"

        private const val TAG = "RunService"
        private const val CHANNEL_ID = "run"
        private const val NOTIFICATION_ID = 1
        private const val TICK_MS = 1_000L
        private const val FINAL_VOICE_MAX_MS = 3_000L
        private const val WAKE_LOCK_MAX_MS = 4 * 60 * 60 * 1000L
    }
}
