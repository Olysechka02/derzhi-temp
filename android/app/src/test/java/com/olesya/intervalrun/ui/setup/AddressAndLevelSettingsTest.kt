package com.olesya.intervalrun.ui.setup

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.domain.address.Address
import com.olesya.intervalrun.domain.address.Addressing
import com.olesya.intervalrun.domain.onboarding.Pursuit
import com.olesya.intervalrun.domain.start.Level
import com.olesya.intervalrun.ui.onboarding.PROGRAM_LEVEL_DONE_TAG
import com.olesya.intervalrun.ui.onboarding.PROGRAM_LEVEL_OK_TAG
import com.olesya.intervalrun.ui.onboarding.PROGRAM_RESTART_CANCEL_TAG
import com.olesya.intervalrun.ui.onboarding.PROGRAM_RESTART_CONFIRM_TAG
import com.olesya.intervalrun.ui.onboarding.ProgramLevelBox
import com.olesya.intervalrun.ui.onboarding.ProgramPrefs
import com.olesya.intervalrun.ui.onboarding.RESTART_TEXT
import com.olesya.intervalrun.ui.onboarding.RESTART_TITLE
import com.olesya.intervalrun.ui.onboarding.levelCardTag
import com.olesya.intervalrun.ui.onboarding.programLevelChangeTag
import com.olesya.intervalrun.ui.theme.IntervalTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Обращение» и «Уровень и программа» в настройках. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h1200dp-xhdpi")
class AddressAndLevelSettingsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun reset() {
        Addressing.current = Address.FEMININE
    }

    @Test
    fun addressDefaultsToFeminineAndSwitchesIndependentlyOfVoice() {
        assertNull("выбора ещё не было", AddressPrefs.get(ctx))
        assertEquals(Address.FEMININE, AddressPrefs.effective(ctx))
        rule.setContent { IntervalTheme { AddressSettingsBox() } }
        rule.onNodeWithTag(addressSettingTag(Address.FEMININE)).assertIsSelected()
        rule.onNodeWithTag(addressSettingTag(Address.MASCULINE)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(addressSettingTag(Address.MASCULINE)).assertIsSelected()
        assertEquals(Address.MASCULINE, AddressPrefs.get(ctx))
        assertEquals(Address.MASCULINE, Addressing.current)
        // Голос лежит в другом месте и не тронут: выбор обращения его не меняет.
        assertNull(com.olesya.intervalrun.voice.SoundPrefs.voicePack(ctx))
        // После перезапуска (apply при старте приложения) обращение то же.
        Addressing.current = Address.FEMININE
        AddressPrefs.apply(ctx)
        assertEquals(Address.MASCULINE, Addressing.current)
    }

    @Test
    fun changingLevelAsksToRestartAndKeepsHistory() = runBlocking {
        val app = ctx as IntervalApp
        // В истории уже есть тренировка бега.
        app.repository.installRunStart(Level.INTERMEDIATE, 3)
        val id = app.repository.startRun(null, null)
        app.repository.finishRun(id, emptyList(), 2000.0, 900)
        assertEquals(1, app.repository.history().first().size)

        rule.setContent { IntervalTheme { ProgramLevelBox() } }
        rule.onAllNodesWithText("не выбран").assertCountEquals(3)
        rule.onNodeWithTag(programLevelChangeTag(Pursuit.RUN)).performClick()
        rule.onNodeWithTag(levelCardTag(Level.BEGINNER)).performClick()
        rule.onNodeWithTag(PROGRAM_LEVEL_OK_TAG).performClick()
        rule.waitForIdle()

        // Подтверждение: «Начать программу заново? История останется». Отмена ничего не меняет.
        rule.onNodeWithText(RESTART_TITLE).assertIsDisplayed()
        rule.onNodeWithText(RESTART_TEXT).assertIsDisplayed()
        rule.onNodeWithTag(PROGRAM_RESTART_CANCEL_TAG).performClick()
        rule.waitForIdle()
        assertNull(ProgramPrefs.level(ctx, Pursuit.RUN))
        assertEquals(1, app.repository.history().first().size)

        rule.onNodeWithTag(programLevelChangeTag(Pursuit.RUN)).performClick()
        rule.onNodeWithTag(levelCardTag(Level.BEGINNER)).performClick()
        rule.onNodeWithTag(PROGRAM_LEVEL_OK_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(PROGRAM_RESTART_CONFIRM_TAG).performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(PROGRAM_LEVEL_DONE_TAG).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(Level.BEGINNER, ProgramPrefs.level(ctx, Pursuit.RUN))
        rule.onNodeWithTag(PROGRAM_LEVEL_DONE_TAG).assertTextContains("Готово", substring = true)
        assertEquals("история на месте", 1, app.repository.history().first().size)
        val pending = app.repository.queue().first().filter { it.doneWorkoutId == null }
        assertTrue("очередь начинается с бега с ходьбой", pending.first().plan.runWalkSession == 1)
    }
}
