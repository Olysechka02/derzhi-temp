package com.olesya.intervalrun.ui.gym

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.gym.MuscleGroup
import com.olesya.intervalrun.ui.theme.IntervalTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class ExerciseImagesTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun decodesOnceAndCaches() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val a = ExerciseImages.load(ctx, "plank", 0, thumb = true)
        assertNotNull(a)
        assertSame(a, ExerciseImages.load(ctx, "plank", 0, thumb = true))
        assertSame(a, ExerciseImages.cached("plank", 0, thumb = true))
        assertNull(ExerciseImages.load(ctx, "no_such_exercise", 0, thumb = false))
    }

    @Test
    fun libraryFramesAreWebp() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        assertEquals("exercises/lib_lying_leg_curls_1.webp", ExerciseImages.assetPath("lib_lying_leg_curls", 1))
        assertEquals("exercises/plank_0.jpg", ExerciseImages.assetPath("plank", 0))
        for (f in 0..1) assertNotNull(ExerciseImages.load(ctx, "lib_lying_leg_curls", f, thumb = false))
        assertNotNull(ExerciseImages.load(ctx, "lib_lying_leg_curls", 0, thumb = true))
    }

    @Test
    fun animationTapPausesAndResumes() {
        rule.setContent {
            IntervalTheme {
                ExerciseAnimation("plank", MuscleGroup.CORE, Modifier.fillMaxWidth().height(220.dp))
                ExerciseThumb("plank", MuscleGroup.CORE, Modifier.size(52.dp))
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(EXERCISE_IMAGE_TAG)).fetchSemanticsNodes().isNotEmpty() }
        val img = rule.onNodeWithTag(EXERCISE_IMAGE_TAG)
        img.assertContentDescriptionEquals("Картинка упражнения, нажми для паузы")
        img.performClick()
        img.assertContentDescriptionEquals("Картинка на паузе, нажми, чтобы продолжить")
        img.performClick()
        img.assertContentDescriptionEquals("Картинка упражнения, нажми для паузы")
    }
}
