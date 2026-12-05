package com.olesya.intervalrun.voice

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.olesya.intervalrun.domain.voice.VoicePack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoicePackStoreTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    /** Тестовый пакет — только в src/test/resources (в сборку не попадает). */
    private val root = File("src/test/resources/dummy_voice_packs")
    private fun loadDummy() = VoicePackStore.load(
        list = { dir -> if (dir == "voice_packs") root.list()!!.toList() else emptyList() },
        read = { path -> File(root, path.removePrefix("voice_packs/")).takeIf { it.exists() }?.readText() },
    )

    @Test fun loadsPacksFromCatalog() {
        assertEquals(listOf(VoicePack("test", "Тестовый", setOf("gym_rest_done"))), loadDummy())
        assertEquals(emptyList<VoicePack>(), VoicePackStore.load({ emptyList() }, { null }))
    }

    @Test fun choicePersistsAndDefaultsToStandard() {
        assertNull(SoundPrefs.voicePack(ctx))
        SoundPrefs.setVoicePack(ctx, "removed_pack")
        assertEquals("removed_pack", SoundPrefs.voicePack(ctx))
        // Такого пакета в сборке нет (убрали) — играет стандартный голос.
        assertNull(VoicePackStore.current(ctx))
        SoundPrefs.setVoicePack(ctx, null)
        assertNull(SoundPrefs.voicePack(ctx))
    }

    @Test fun beepsDefaultOnAndPersist() {
        assertEquals(true, SoundPrefs.beeps(ctx))
        SoundPrefs.setBeeps(ctx, false)
        assertEquals(false, SoundPrefs.beeps(ctx))
    }
}
