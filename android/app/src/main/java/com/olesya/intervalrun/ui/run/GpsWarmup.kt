package com.olesya.intervalrun.ui.run

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.olesya.intervalrun.run.LocationSource
import com.olesya.intervalrun.run.RunController
import kotlinx.coroutines.delay

/**
 * Включает/выключает прогрев по жизненному циклу экрана (ревью части H, пункт 5): ON_START/ON_RESUME — включить,
 * если можно ([canStart]: есть разрешение и геолокация включена), ON_STOP — выключить. [recheck] — повторная
 * попытка (разрешение дали или геолокацию включили, пока экран открыт).
 */
internal class WarmupSwitch(
    private val canStart: () -> Boolean,
    private val start: () -> Unit,
    private val stop: () -> Unit,
) {
    var running = false
        private set
    private var visible = false

    fun onEvent(e: Lifecycle.Event) {
        when (e) {
            Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                visible = true
                recheck()
            }
            Lifecycle.Event.ON_STOP -> {
                visible = false
                off()
            }
            else -> Unit
        }
    }

    fun recheck() {
        if (visible && !running && canStart()) {
            start()
            running = true
        }
    }

    fun off() {
        if (running) stop()
        running = false
    }
}

/**
 * Прогрев GPS, пока открыт экран (предпросмотр перед бегом): та же подписка, что у записи, точки никуда не идут.
 * Спутники ловятся заранее, и запись начинает считать метры с первых шагов (правки 5, пункт 13b).
 * Свёрнуто приложение — прогрев выключен; разрешение дали или геолокацию включили уже на экране — включается
 * (проверка при возврате на экран и раз в 3 с, пока он виден).
 */
@Composable
fun GpsWarmup() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val switch = remember {
        val source = LocationSource(context)
        WarmupSwitch(
            canStart = { RunController.hasLocationPermission(context) && source.isLocationEnabled() },
            start = { source.start { } },
            stop = { source.stop() },
        )
    }
    DisposableEffect(lifecycle) {
        val o = LifecycleEventObserver { _, e -> switch.onEvent(e) }
        lifecycle.addObserver(o)
        onDispose {
            lifecycle.removeObserver(o)
            switch.off()
        }
    }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(RECHECK_MS)
                switch.recheck()
            }
        }
    }
}

private const val RECHECK_MS = 3_000L
