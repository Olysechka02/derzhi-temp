package com.olesya.intervalrun.ui.map

import android.content.Context
import android.view.View
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.olesya.intervalrun.domain.gps.Fix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OsmTrackMapTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    /** Трек полевого теста: ≈ 40 м зигзагом в Петербурге (как на скриншоте 22.10). */
    private val shortTrack = listOf(
        Fix(0, 59.93000, 30.31000, 5f),
        Fix(1000, 59.93010, 30.31020, 5f),
        Fix(2000, 59.93030, 30.31025, 5f),
        Fix(3000, 59.93025, 30.31005, 5f),
    )

    private fun laidOut(track: List<Fix>) = createMap(ctx, track, listOf(track.indices to Color.Blue)).apply {
        measure(
            View.MeasureSpec.makeMeasureSpec(994, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(581, View.MeasureSpec.EXACTLY),
        )
        layout(0, 0, 994, 581)
    }

    @Test
    fun shortTrackNeverZoomsPastTheTileSourceMaximum() {
        val map = laidOut(shortTrack)
        val tileMax = TileSourceFactory.MAPNIK.maximumZoomLevel.toDouble()
        assertTrue("zoom ${map.zoomLevelDouble} > tiles max $tileMax", map.zoomLevelDouble <= tileMax)
        assertTrue("max zoom ${map.maxZoomLevel} > tiles max $tileMax", map.maxZoomLevel <= tileMax)
    }

    @Test
    fun sentUserAgentIdentifiesTheAppWithVersion() {
        createMap(ctx, shortTrack, emptyList())
        // MAPNIK нормализует UA: в заголовок уходит getNormalizedUserAgent(), а не userAgentValue.
        assertTrue(TileSourceFactory.MAPNIK.tileSourcePolicy.normalizesUserAgent())
        val sent = Configuration.getInstance().normalizedUserAgent
        assertEquals("${com.olesya.intervalrun.BuildConfig.APPLICATION_ID}/${com.olesya.intervalrun.BuildConfig.VERSION_CODE}", sent)
        assertEquals(true, TileSourceFactory.MAPNIK.tileSourcePolicy.acceptsUserAgent(sent))
    }
}
