package com.olesya.intervalrun.ui.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.olesya.intervalrun.domain.voice.VoicePack
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class SoundSettingsTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun beepsAndVoiceChoiceWithPreview() {
        var beeps by mutableStateOf(true)
        var selected by mutableStateOf<String?>(null)
        val previews = mutableListOf<String?>()
        val packs = listOf(VoicePack("female", "Мой женский", setOf("fast_go")), VoicePack("male", "Мой мужской", setOf("fast_go")))
        rule.setContent {
            IntervalTheme {
                SoundSettingsBox(
                    beeps = beeps, onBeeps = { beeps = it },
                    packs = packs, selected = selected, onSelect = { selected = it }, onPreview = { previews += it },
                )
            }
        }
        rule.onNodeWithTag(SOUND_BEEPS_TAG).assertIsOn().performClick()
        assertEquals(false, beeps)
        rule.onNodeWithText("Стандартный (нейросеть)").assertExists()
        rule.onNodeWithTag(voiceOptionTag(null)).assertIsSelected()
        rule.onNodeWithTag(voiceOptionTag("male")).assertIsNotSelected().performClick()
        assertEquals("male", selected)
        rule.onNodeWithTag(voiceOptionTag("male")).assertIsSelected()
        rule.onNodeWithTag(voicePreviewTag("female")).performClick()
        rule.onNodeWithTag(voicePreviewTag(null)).performClick()
        assertEquals(listOf("female", null), previews)
        // ▶ не меняет выбор.
        assertEquals("male", selected)
    }

    @Test
    fun withoutPacksOnlyStandardVoice() {
        rule.setContent {
            IntervalTheme { SoundSettingsBox(true, {}, emptyList(), null, {}, {}) }
        }
        rule.onNodeWithTag(voiceOptionTag(null)).assertIsSelected()
        rule.onNodeWithTag(voiceOptionTag("female")).assertDoesNotExist()
    }
}
