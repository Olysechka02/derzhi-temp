package com.olesya.intervalrun.run

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.olesya.intervalrun.domain.gps.Fix
import com.olesya.intervalrun.domain.gps.LocationAccess
import com.olesya.intervalrun.domain.gps.SourceMerge

/**
 * Поток GPS-фиксов раз в секунду. Колбэки — на главном потоке. Два источника сразу и на всю тренировку
 * (правки 6, пункты 8–9): FusedLocationProvider (высокая точность) и «сырой» LocationManager.GPS_PROVIDER.
 * Раньше сырой GPS включался только как запасной и выключался, а fused при работающем рядом Mi Fitness отдавал
 * в основном грубые сетевые точки (~80 м) — и принятых почти не было. Какой поток главный, решает
 * [com.olesya.intervalrun.domain.gps.SourceMerge].
 *
 * Каждая точка пачки ([LocationResult.getLocations]) уходит отдельно; время для фильтра — монотонное
 * (elapsedRealtimeNanos), а не Location.time (у GPS и сети оно разное, правки 5, пункт 13).
 */
class LocationSource(context: Context) {
    private val appContext = context.applicationContext
    private val client: FusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(appContext)
    private var callback: LocationCallback? = null
    private var gpsListener: LocationListenerCompat? = null
    private var kickFused: CancellationTokenSource? = null
    private var kickGps: CancellationSignal? = null

    /** Оба источника. @return false, если нет разрешения на точную геолокацию (или ни один источник не завёлся). */
    fun start(onFix: (Fix) -> Unit): Boolean {
        if (!hasPermission()) return false
        if (callback == null) callback = requestFused(onFix)
        if (gpsListener == null) gpsListener = requestGps(onFix)
        return callback != null || gpsListener != null
    }

    /**
     * Свежая подписка, не рвущая старую: сначала новый запрос, потом снятие прежнего — у системы всё время есть
     * хотя бы один наш слушатель, поэтому сессия fused и приёмник GNSS не останавливаются и не теряют спутники
     * (раньше было «снять → запросить», и каждая переподписка начинала поиск заново). Новый запрос не удался —
     * старый остаётся.
     *
     * Честно о том, что это даёт (ревью правок 6, замечание e): слушатели новые, но запрос тот же, поэтому для
     * Play Services и для GNSS «новый вместо старого» может ничего не изменить — проверить без телефона нельзя.
     * Замена слушателей лечит только «мёртвый» колбэк. Настоящий толчок — отдельные разовые запросы свежей
     * точки ([kick]): `getCurrentLocation` с нулевым допустимым возрастом у fused и у сырого GPS заставляют
     * систему вычислить положение заново, не трогая постоянные подписки.
     */
    fun resubscribe(onFix: (Fix) -> Unit): Boolean {
        if (!hasPermission()) return false
        kick(onFix)
        val oldCallback = callback
        requestFused(onFix)?.let { fresh ->
            callback = fresh
            oldCallback?.let { client.removeLocationUpdates(it) }
        }
        val oldListener = gpsListener
        requestGps(onFix)?.let { fresh ->
            gpsListener = fresh
            oldListener?.let(::removeGps)
        }
        return callback != null || gpsListener != null
    }

    /** Разовые запросы свежей точки у обоих источников; ответ идёт тем же путём, что и обычные точки. */
    private fun kick(onFix: (Fix) -> Unit) {
        cancelKicks() // прошлые разовые запросы уже не нужны
        try {
            val once = CurrentLocationRequest.Builder()
                .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                .setMaxUpdateAgeMillis(0)
                .setDurationMillis(KICK_MS)
                .setGranularity(Granularity.GRANULARITY_FINE)
                .build()
            val cancel = CancellationTokenSource().also { kickFused = it }
            client.getCurrentLocation(once, cancel.token).addOnSuccessListener { loc: Location? ->
                if (loc != null && callback != null) listOf(loc).toFixes(PROVIDER_FUSED).forEach(onFix)
            }
        } catch (e: Exception) {
            Log.w(TAG, "fused one-shot failed", e)
        }
        try {
            val lm = appContext.getSystemService(LocationManager::class.java) ?: return
            if (!lm.allProviders.contains(LocationManager.GPS_PROVIDER)) return
            LocationManagerCompat.getCurrentLocation(
                lm, LocationManager.GPS_PROVIDER, CancellationSignal().also { kickGps = it }, ContextCompat.getMainExecutor(appContext),
            ) { loc: Location? ->
                if (loc != null && gpsListener != null) listOf(loc).toFixes(PROVIDER_GPS).forEach(onFix)
            }
        } catch (e: Exception) {
            Log.w(TAG, "gps one-shot failed", e)
        }
    }

    private fun requestFused(onFix: (Fix) -> Unit): LocationCallback? {
        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.toFixes(PROVIDER_FUSED).forEach(onFix)
            }
        }
        return try {
            client.requestLocationUpdates(request(), cb, Looper.getMainLooper())
            cb
        } catch (e: SecurityException) {
            Log.w(TAG, "location permission revoked", e)
            null
        }
    }

    private fun requestGps(onFix: (Fix) -> Unit): LocationListenerCompat? {
        val lm = appContext.getSystemService(LocationManager::class.java) ?: return null
        // Полный слушатель (LocationListenerCompat: onStatusChanged / onProviderEnabled / Disabled — пустые по умолчанию),
        // а не SAM-лямбда: на старых прошивках вызов непереопределённого метода у лямбды падал AbstractMethodError.
        val l = object : LocationListenerCompat {
            override fun onLocationChanged(location: Location) = listOf(location).toFixes(PROVIDER_GPS).forEach(onFix)
            override fun onLocationChanged(locations: MutableList<Location>) = locations.toFixes(PROVIDER_GPS).forEach(onFix)
        }
        return try {
            if (!lm.allProviders.contains(LocationManager.GPS_PROVIDER)) return null
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, INTERVAL_MS, 0f, l, Looper.getMainLooper())
            l
        } catch (e: Exception) {
            Log.w(TAG, "gps provider failed", e)
            null
        }
    }

    private fun removeGps(l: LocationListenerCompat) {
        runCatching { appContext.getSystemService(LocationManager::class.java)?.removeUpdates(l) }
    }

    /** Разовые запросы отменяются: после «Стоп» (и перед новым толчком) приёмник за ними не держится. */
    private fun cancelKicks() {
        runCatching { kickFused?.cancel() }
        runCatching { kickGps?.cancel() }
        kickFused = null
        kickGps = null
    }

    fun stop() {
        cancelKicks()
        callback?.let { client.removeLocationUpdates(it) }
        callback = null
        gpsListener?.let(::removeGps)
        gpsListener = null
    }

    fun isLocationEnabled(): Boolean = isLocationEnabled(appContext)

    private fun hasPermission() = locationAccess(appContext) == LocationAccess.FINE

    companion object {
        private const val TAG = "LocationSource"
        private const val INTERVAL_MS = 1_000L
        private const val KICK_MS = 30_000L
        const val PROVIDER_FUSED = SourceMerge.PROVIDER_FUSED
        const val PROVIDER_GPS = SourceMerge.PROVIDER_GPS

        /**
         * Высокая точность раз в секунду, без минимального расстояния, точная гранулярность; первые неточные точки
         * не придерживаем (их отсеет фильтр, а «Ищу GPS…» честно висит до первой принятой), без пакетной задержки —
         * если чужое приложение (Mi Fitness) поменяет режим GNSS, точки всё равно приходят по одной и сразу.
         */
        fun request(): LocationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, INTERVAL_MS)
            .setMinUpdateIntervalMillis(INTERVAL_MS)
            .setMinUpdateDistanceMeters(0f)
            .setMaxUpdateDelayMillis(0)
            .setWaitForAccurateLocation(false)
            .setGranularity(Granularity.GRANULARITY_FINE)
            .build()

        /** Точки одного колбэка; монотонное время — [monotonicTimes]. */
        fun List<Location>.toFixes(provider: String, nowRt: Long = SystemClock.elapsedRealtime()): List<Fix> {
            val rts = monotonicTimes(map { it.time }, map { l -> l.elapsedRealtimeNanos.takeIf { it > 0 }?.let { it / 1_000_000 } }, nowRt)
            return mapIndexed { i, l -> Fix(l.time, l.latitude, l.longitude, l.accuracy, rtMs = rts[i], provider = provider) }
        }

        /**
         * Монотонное время точек одного колбэка (ревью части H, пункт 4). Есть elapsedRealtimeNanos — оно.
         * Нет — по сдвигу настенного времени ([walls]) от ближайшей точки пачки, у которой оно есть, а если таких нет —
         * от «сейчас» для самой поздней точки пачки. Раньше все такие точки получали время приёма, одинаковое у всей
         * пачки, и фильтр выбрасывал их как «не по порядку».
         */
        fun monotonicTimes(walls: List<Long>, natives: List<Long?>, nowRt: Long): List<Long> {
            val maxWall = walls.maxOrNull() ?: return emptyList()
            return walls.indices.map { i ->
                natives[i] ?: run {
                    val j = natives.indices.filter { natives[it] != null }.minByOrNull { kotlin.math.abs(it - i) }
                    if (j != null) natives[j]!! + (walls[i] - walls[j]) else nowRt - (maxWall - walls[i])
                }
            }
        }

        /** Включена ли геолокация в системе (шторка «Местоположение»). */
        fun isLocationEnabled(context: Context): Boolean =
            LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java))

        /** Точная / только примерная / никакой. */
        fun locationAccess(context: Context): LocationAccess = LocationAccess.of(
            fine = granted(context, Manifest.permission.ACCESS_FINE_LOCATION),
            coarse = granted(context, Manifest.permission.ACCESS_COARSE_LOCATION),
        )

        /** Снята ли для приложения оптимизация батареи (иначе HyperOS душит GPS в фоне). */
        fun batteryExempt(context: Context): Boolean = runCatching {
            context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
        }.getOrDefault(false)

        private fun granted(context: Context, permission: String) =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
