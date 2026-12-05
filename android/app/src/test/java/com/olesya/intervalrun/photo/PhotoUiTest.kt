package com.olesya.intervalrun.photo

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.olesya.intervalrun.data.PhotoKind
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.run.RunState
import com.olesya.intervalrun.ui.run.RunScreen
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Правки 6: фото в любой момент (кнопка на экране бега) и ошибка камеры — снекбар, не падение. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class PhotoUiTest {
    @get:Rule
    val rule = createComposeRule()

    private val plan = intervalPlan(5, 400, 400)
    private val state = RunState(
        currentIndex = 1, segmentProgress = 0.4f, segmentRemainingMeters = 230, segmentRemainingSeconds = null,
        totalMeters = 1500.0, elapsedSeconds = 700, currentPaceSecPerKm = 330, workoutRemainingMeters = 3000,
        workoutRemainingMinutes = 20, paused = false, finished = false, track = emptyList(), results = emptyList(),
    )

    @Test
    fun runScreenHasCameraButtonOnlyWhenWired() {
        var taken = 0
        var wired by mutableStateOf(true)
        rule.setContent {
            IntervalTheme {
                RunScreen(
                    state, plan.segments(), plan.type, null, {}, {}, {}, {},
                    onPhoto = if (wired) ({ taken++ }) else null,
                )
            }
        }
        rule.onNodeWithTag(CAMERA_BUTTON_TAG).assertIsDisplayed().performClick()
        assertEquals(1, taken)
        wired = false
        rule.waitForIdle()
        rule.onNodeWithTag(CAMERA_BUTTON_TAG).assertDoesNotExist()
    }

    @Test
    fun cameraFailureShowsMessageAndDoesNotCrash() {
        var message: String? = null
        rule.setContent {
            IntervalTheme {
                val capture = rememberPhotoCapture(PhotoKind.RUN, 5L) { message = it }
                CameraButton(capture)
            }
        }
        assertNull(message)
        rule.onNodeWithTag(CAMERA_BUTTON_TAG).performClick()
        rule.waitUntil(5_000) { message != null }
        // Нет камеры в окружении тестов — это ровно «ошибка камеры»: сообщение, приложение живо.
        assertEquals(true, message == PHOTO_NO_CAMERA || message == PHOTO_FAILED)
    }

    @Test
    fun photoRowEmptyStateIsOneWideAddButtonAndFilledStateScrollsSideways() {
        var added = 0
        var photos by mutableStateOf(emptyList<PhotoItem>())
        rule.setContent {
            IntervalTheme { PhotoCardsRow(photos, onAdd = { added++ }) }
        }
        rule.onNodeWithTag(PHOTO_ADD_TAG).assertIsDisplayed().performClick()
        assertEquals(1, added)
        photos = listOf(PhotoItem(1, "file:///x/a.jpg"), PhotoItem(2, "file:///x/b.jpg"), PhotoItem(3, "file:///x/c.jpg"))
        rule.waitForIdle()
        rule.onNodeWithTag(PHOTO_ROW_TAG).assertIsDisplayed()
        rule.onNodeWithTag(photoCardTag(0)).assertIsDisplayed()
        // Третья карточка не помещается на экран шириной ~400 dp: ряд листается вбок.
        rule.onNodeWithTag(photoCardTag(2)).assertDoesNotExist()
    }

    /** Правки 7: карточка на всю ширину содержимого, «+» новой фотки — только после прокрутки вправо. */
    @Test
    fun photoCardTakesFullWidthAndPlusIsOffscreenUntilScrolled() {
        rule.setContent {
            IntervalTheme { PhotoCardsRow(listOf(PhotoItem(1, "file:///x/a.jpg")), onAdd = {}, modifier = Modifier.padding(horizontal = 16.dp)) }
        }
        val row = rule.onNodeWithTag(PHOTO_ROW_TAG).fetchSemanticsNode().boundsInRoot
        val card = rule.onNodeWithTag(photoCardTag(0)).fetchSemanticsNode().boundsInRoot
        assertEquals(row.width, card.width, 1f)
        // «+» ещё не на экране (в ленивом ряду его может не быть вовсе) — и появляется после прокрутки вправо.
        val plusVisible = rule.onAllNodesWithTag(PHOTO_ADD_TAG).fetchSemanticsNodes().any { it.boundsInRoot.left < row.right }
        assertEquals(false, plusVisible)
        rule.onNodeWithTag(PHOTO_ROW_TAG).performScrollToNode(hasTestTag(PHOTO_ADD_TAG))
        rule.onNodeWithTag(PHOTO_ADD_TAG).assertIsDisplayed()
    }
}
