package com.olesya.intervalrun.domain.gym

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** У каждого упражнения каталога есть оба кадра картинки в assets/exercises. */
class ExerciseImageAssetsTest {
    @Test
    fun everyCatalogExerciseHasBothFrames() {
        val dir = File("src/main/assets/exercises")
        assertTrue("no ${dir.absolutePath}", dir.isDirectory)
        for (e in GymSeed.catalog) {
            val id = e.imageId
            assertTrue("${e.id} has no image", id != null)
            for (f in 0..1) assertTrue("missing ${id}_$f.jpg", File(dir, "${id}_$f.jpg").isFile)
        }
        // «Сгибание ног» (пн/пт) у неё тоже сидя (25.10.2026) — та же картинка, что у «Сгибание ног сидя».
        assertEquals("seated_leg_curl", GymSeed.exercise("leg_curl")?.imageId)
        assertEquals(GymSeed.exercise("seated_leg_curl")?.imageId, GymSeed.exercise("leg_curl")?.imageId)
    }
}
