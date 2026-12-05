package com.olesya.intervalrun.ui.map

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.olesya.intervalrun.domain.gps.Fix

/**
 * Карта трека. [segmentColors] — диапазоны индексов [track] и цвета линий (см. [segmentFixRanges]).
 * [onSnapshot] получает растровый снимок карты, когда тайлы подгрузились (или через пару секунд).
 * Всё, что относится к osmdroid, живёт в OsmTrackMap.kt — реализацию можно заменить, не трогая экраны.
 */
@Composable
fun TrackMap(
    track: List<Fix>,
    segmentColors: List<Pair<IntRange, Color>>,
    modifier: Modifier = Modifier,
    onSnapshot: ((Bitmap) -> Unit)? = null,
) {
    OsmTrackMap(track, segmentColors, modifier, onSnapshot)
}
