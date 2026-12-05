package com.olesya.intervalrun.domain.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VoicePacksTest {
    private val dummyDir = File("src/test/resources/dummy_voice_packs/test")
    private val dummy = VoicePacks.parse(File(dummyDir, "manifest.json").readText(), "test")!!

    @Test fun parsesDummyPackManifest() {
        assertEquals(VoicePack("test", "Тестовый", setOf("gym_rest_done")), dummy)
        // Каждый клип манифеста лежит рядом файлом.
        dummy.clips.forEach { assert(File(dummyDir, "$it.ogg").exists()) { it } }
    }

    @Test fun rejectsBrokenOrEmptyManifests() {
        assertNull(VoicePacks.parse("not json", "x"))
        assertNull(VoicePacks.parse("""{"id":"x","name":"X","clips":[]}""", "x"))
        assertNull(VoicePacks.parse("""{"id":"other","name":"X","clips":[{"id":"a","file":"a.ogg"}]}""", "x"))
        // Без имени — имя = id; клип с чужим именем файла не берём.
        assertEquals(
            VoicePack("x", "x", setOf("a")),
            VoicePacks.parse("""{"id":"x","clips":[{"id":"a","file":"a.ogg"},{"id":"b","file":"c.ogg"}]}""", "x"),
        )
    }

    @Test fun clipFallsBackToStandardVoice() {
        assertEquals("voice_packs/test/gym_rest_done.ogg", VoicePacks.path("gym_rest_done", dummy))
        assertEquals("voice/fast_go.ogg", VoicePacks.path("fast_go", dummy))
        assertEquals("voice/gym_rest_done.ogg", VoicePacks.path("gym_rest_done", null))
        // Сигналы — всегда свои файлы, в каком бы голосе ни было.
        assertEquals("tones/tone_seg_end.ogg", VoicePacks.path("tone_seg_end", dummy))
    }

    @Test fun previewPlaysFirstRecordedClip() {
        assertEquals(listOf("gym_rest_done"), VoicePacks.preview(null))
        val p = VoicePacks.parse("""{"id":"x","clips":[{"id":"fast_go","file":"fast_go.ogg"},{"id":"num_1","file":"num_1.ogg"}]}""", "x")
        assertEquals(listOf("fast_go"), VoicePacks.preview(p))
        assertEquals(listOf("gym_rest_done"), VoicePacks.preview(VoicePack("y", "Y", emptySet())))
    }

    @Test fun missingSelectedPackMeansStandard() {
        assertEquals(dummy, VoicePacks.resolve("test", listOf(dummy)))
        assertNull(VoicePacks.resolve("female", listOf(dummy)))
        assertNull(VoicePacks.resolve(null, listOf(dummy)))
    }

    /** Список для записи у Олеси (корень репозитория) — ровно те id, что в манифесте стандартного голоса. */
    @Test fun phraseListMatchesManifest() {
        val manifest = kotlinx.serialization.json.Json.parseToJsonElement(File("src/main/assets/voice/manifest.json").readText())
            .let { it as kotlinx.serialization.json.JsonObject }["clips"].let { it as kotlinx.serialization.json.JsonArray }
            .map { (it as kotlinx.serialization.json.JsonObject)["id"].toString().trim('"') }.toSet()
        val doc = Regex("""^\| `([^`]+)` \|""", RegexOption.MULTILINE)
            .findAll(File("../../фразы-для-озвучки.md").readText()).map { it.groupValues[1] }.toSet()
        // Мужские варианты (_m) в списке есть, а файлов стандартного голоса у них пока нет: их сгенерирует voicegen.
        val variants = VoiceAddress.GENDERED.map { it + VoiceAddress.SUFFIX }.toSet()
        assertTrue("варианты обращения должны быть в списке фраз", doc.containsAll(variants))
        assertEquals(manifest, doc - variants)
    }
}
