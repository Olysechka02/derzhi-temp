package com.olesya.intervalrun.ui.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.olesya.intervalrun.BuildConfig
import com.olesya.intervalrun.domain.gps.Fix
import kotlinx.coroutines.delay
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline
import java.io.File

private const val SNAPSHOT_DELAY_MS = 2000L
private const val BORDER_PX = 64
private const val LINE_WIDTH_PX = 10f

private fun configureOsmdroid(context: Context) {
    val base = File(context.cacheDir, "osmdroid")
    Configuration.getInstance().apply {
        // MAPNIK шлёт нормализованный UA «packageName/versionCode», который вычисляет load()
        // (у дефолтного «osmdroid» тайлы OSM заблокированы). userAgentValue — запасной, если load() не смог.
        // Пути задаём после load(): он их перетирает.
        load(context, context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        userAgentValue = BuildConfig.APPLICATION_ID
        osmdroidBasePath = base
        osmdroidTileCache = File(base, "tiles")
    }
}

@SuppressLint("ClickableViewAccessibility")
internal fun createMap(context: Context, track: List<Fix>, colors: List<Pair<IntRange, Color>>): MapView {
    configureOsmdroid(context)
    val map = MapView(context)
    val source = TileSourceFactory.MAPNIK
    map.setTileSource(source)
    // Без явного предела MapView берёт максимум всех провайдеров — 29 (у аппроксиматора), и короткий трек
    // приближается до 20+, где у OSM тайлов нет: загрузчик такие уровни пропускает, остаётся серая сетка.
    map.minZoomLevel = source.minimumZoomLevel.toDouble()
    map.maxZoomLevel = source.maximumZoomLevel.toDouble()
    map.setMultiTouchControls(true)
    map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
    // Карта внутри прокручиваемого списка: пока палец на карте, список не перехватывает жесты.
    map.setOnTouchListener { v, e ->
        v.parent?.requestDisallowInterceptTouchEvent(e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL)
        false
    }
    val points = track.map { GeoPoint(it.lat, it.lon) }
    for ((range, color) in colors) {
        val part = points.subList(range.first.coerceAtLeast(0), (range.last + 1).coerceAtMost(points.size))
        if (part.size < 2) continue
        map.overlays.add(
            Polyline(map).apply {
                setPoints(part)
                outlinePaint.color = color.toArgb()
                outlinePaint.strokeWidth = LINE_WIDTH_PX
                outlinePaint.strokeCap = Paint.Cap.ROUND
                outlinePaint.strokeJoin = Paint.Join.ROUND
            },
        )
    }
    val fit = {
        if (points.size >= 2) {
            val box = BoundingBox.fromGeoPoints(points)
            val tiny = box.latitudeSpan < 1e-4 && box.longitudeSpan < 1e-4
            if (tiny) {
                map.controller.setZoom(17.0)
                map.controller.setCenter(box.centerWithDateLine)
            } else {
                map.zoomToBoundingBox(box, false, BORDER_PX, map.maxZoomLevel, null)
            }
        } else if (points.size == 1) {
            map.controller.setZoom(17.0)
            map.controller.setCenter(points[0])
        } else {
            map.controller.setZoom(3.0)
        }
    }
    // zoomToBoundingBox нужен размер вью — делаем после первой раскладки.
    map.addOnFirstLayoutListener { _, _, _, _, _ -> fit() }
    return map
}

/** Снимок карты: рисуем MapView в Bitmap. Null, если вью ещё не имеет размера. */
private fun snapshot(map: MapView): Bitmap? {
    if (map.width <= 0 || map.height <= 0) return null
    return Bitmap.createBitmap(map.width, map.height, Bitmap.Config.ARGB_8888).also { map.draw(Canvas(it)) }
}

@Composable
internal fun OsmTrackMap(
    track: List<Fix>,
    segmentColors: List<Pair<IntRange, Color>>,
    modifier: Modifier,
    onSnapshot: ((Bitmap) -> Unit)?,
) {
    val context = LocalContext.current
    val map = remember(track, segmentColors) { createMap(context, track, segmentColors) }
    val onSnap by rememberUpdatedState(onSnapshot)
    var sent by remember(map) { mutableStateOf(false) }

    DisposableEffect(map) {
        map.onResume()
        onDispose {
            map.onPause()
            map.onDetach()
        }
    }
    // Тайлы грузятся асинхронно — через пару секунд после раскладки берём снимок (на офлайн-карте будет линия на сером фоне).
    LaunchedEffect(map) {
        delay(SNAPSHOT_DELAY_MS)
        while (!sent) {
            val bmp = snapshot(map)
            if (bmp != null) {
                sent = true
                onSnap?.invoke(bmp)
            } else {
                delay(500)
            }
        }
    }
    AndroidView(factory = { map }, modifier = modifier)
}
