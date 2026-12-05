package com.olesya.intervalrun.ui.run

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.olesya.intervalrun.domain.exercise.Exercises
import com.olesya.intervalrun.domain.gps.GpsDiagnostics
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.photo.GallerySaver
import com.olesya.intervalrun.run.GpsDiagStore
import com.olesya.intervalrun.ui.exercises.EX_DONE_TAG
import com.olesya.intervalrun.ui.exercises.EX_SKIP_TAG
import com.olesya.intervalrun.ui.exercises.ExercisesScreen
import com.olesya.intervalrun.ui.home.ExerciseLog
import com.olesya.intervalrun.ui.home.runWeekTiles
import com.olesya.intervalrun.ui.summary.gpsDiagLines
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files
import java.time.ZoneId

/** Правки 5 — бег: поток после бега, журнал упражнений по ходу, «Диагностика GPS», имя фото в галерее. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class RunField5Test {
    @get:Rule
    val rule = createComposeRule()

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun postRunStepFollowsThePlan() {
        assertEquals(PostRunFlow.Step.EXERCISES, PostRunFlow.step(ExerciseSet.KNEE, exercisesDone = false))
        assertEquals(PostRunFlow.Step.EXERCISES, PostRunFlow.step(ExerciseSet.STRENGTH, exercisesDone = false))
        assertEquals(PostRunFlow.Step.SUMMARY, PostRunFlow.step(ExerciseSet.KNEE, exercisesDone = true))
        assertEquals(PostRunFlow.Step.SUMMARY, PostRunFlow.step(null, exercisesDone = false))
    }

    @Test
    fun exercisesDoneMarksKeepTheLastTwenty() {
        var csv: String? = null
        for (id in 1L..25L) csv = PostRunFlow.marked(csv, id)
        assertEquals((6L..25L).toList(), PostRunFlow.parse(csv))
        assertEquals(listOf(6L, 7L, 8L), PostRunFlow.parse(PostRunFlow.marked("6,7,8", 7L)).sorted())
        assertFalse(PostRunFlow.exercisesDone(ctx, 99))
        PostRunFlow.markExercisesDone(ctx, 99)
        assertTrue(PostRunFlow.exercisesDone(ctx, 99))
    }

    @Test
    fun exerciseLogEntryOfOneComplexIsUpdatedInPlace() {
        var text = ExerciseLog.put(null, 10 * day, 1)
        text = ExerciseLog.put(text, 10 * day, 3)
        text = ExerciseLog.put(text, 12 * day, 2)
        assertEquals(listOf(ExerciseLog.Entry(10 * day, 3), ExerciseLog.Entry(12 * day, 2)), ExerciseLog.parse(text))
        // Плитка «упражнения»: 3 + 2 за 7 дней, ▲ к пустой прошлой неделе.
        val tile = runWeekTiles(emptyList(), ExerciseLog.parse(text), 13 * day)[2]
        assertEquals("5 подх.", tile.value)
        assertEquals("▲ 5", tile.delta)
        val week2 = runWeekTiles(emptyList(), ExerciseLog.parse(ExerciseLog.put(text, 18 * day, 1, 18 * day)), 20 * day)[2]
        assertEquals("1 подх.", week2.value)
        assertEquals("▼ 4", week2.delta)
    }

    @Test
    fun exerciseLogVersionChangesOnWrite() {
        val v = ExerciseLog.version.value
        ExerciseLog.put(ctx, 1_000L, 2)
        assertTrue(ExerciseLog.version.value > v)
        assertEquals(listOf(ExerciseLog.Entry(1_000L, 2)), ExerciseLog.load(ctx))
    }

    @Test
    fun progressIsReportedAfterEveryStepNotOnlyAtTheEnd() {
        val session = Exercises.session(Exercises.initial(ExerciseSet.KNEE))
        val progress = mutableListOf<Int>()
        rule.setContent {
            IntervalTheme {
                ExercisesScreen(session = session, say = {}, onBlockDone = {}, onHome = {}, tick = {}, onProgress = { progress += it })
            }
        }
        rule.onNodeWithTag(EX_DONE_TAG).performClick()
        rule.onNodeWithTag(EX_SKIP_TAG).performClick()
        rule.onNodeWithTag(EX_DONE_TAG).performClick()
        rule.waitForIdle()
        assertEquals(listOf(1, 1, 2), progress)
    }

    @Test
    fun gpsDiagnosticsRoundTripAndLines() {
        val dir = Files.createTempDirectory(File(ctx.filesDir.path).toPath(), "diag").toFile()
        val d = GpsDiagnostics(
            received = 900, accepted = 40, rejectedAccuracy = 850, rejectedOrder = 10, accuracySumM = 900 * 48.0,
            firstAcceptedSec = 610, lastAcceptedSec = 700, longestGapSec = 610, providers = mapOf("fused" to 880, "gps" to 20),
            fallbackStartedSec = 20,
        )
        GpsDiagStore.save(dir, 7, d, nowMs = 1_000)
        assertEquals(d, GpsDiagStore.load(dir, 7))
        GpsDiagStore.delete(dir, 7)
        assertEquals(null, GpsDiagStore.load(dir, 7))
        GpsDiagStore.delete(dir, 8) // нет файла — не падает
        assertNull(GpsDiagStore.load(dir, 8))
        val lines = gpsDiagLines(d).toMap()
        assertEquals("900", lines["точек пришло"])
        assertEquals("850", lines["отброшено: точность"])
        assertEquals("48 м", lines["средняя точность"])
        assertEquals("через 10:10", lines["первая точка"])
        assertEquals("fused 880 · gps 20", lines["источник"])
        assertEquals("с 0:20", lines["запасной GPS"])
        assertEquals("не было", gpsDiagLines(GpsDiagnostics(received = 5, rejectedAccuracy = 5))
            .toMap()["первая точка"])
    }

    @Test
    fun galleryNameCarriesTheDate() {
        val utc = ZoneId.of("UTC")
        assertEquals("Держи темп 2026-11-11_08-30-15.jpg", GallerySaver.displayName(1_794_385_815_000L, utc))
    }

    @Test
    fun gallerySaveFailureIsReportedNotThrown() {
        assertFalse(GallerySaver.save(ctx, android.net.Uri.parse("content://nope/none.jpg"), 0))
    }
}
