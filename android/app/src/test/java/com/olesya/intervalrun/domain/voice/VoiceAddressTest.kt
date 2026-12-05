package com.olesya.intervalrun.domain.voice

import com.olesya.intervalrun.domain.address.Address
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class VoiceAddressTest {
    private val withVariants: (String) -> Boolean = { true }
    private val noVariants: (String) -> Boolean = { false }
    private fun pack(vararg ids: String) = VoicePack("mine", "Мой", ids.toSet())

    @Test
    fun feminineAddressNeverChangesAnyClip() {
        VoiceAddress.GENDERED.forEach { id ->
            assertEquals(id, VoiceAddress.resolve(id, Address.FEMININE, null, withVariants))
            assertEquals(id, VoiceAddress.resolve(id, Address.FEMININE, pack(id, id + "_m"), withVariants))
        }
    }

    @Test
    fun masculineAddressPicksTheVariantOnlyForGenderedClips() {
        assertEquals("fast_done_m", VoiceAddress.resolve("fast_done", Address.MASCULINE, null, withVariants))
        assertEquals("enc_24_m", VoiceAddress.resolve("enc_24", Address.MASCULINE, null, withVariants))
        assertEquals("fast_go", VoiceAddress.resolve("fast_go", Address.MASCULINE, null, withVariants))
        assertEquals("enc_05", VoiceAddress.resolve("enc_05", Address.MASCULINE, null, withVariants))
    }

    @Test
    fun missingVariantFileFallsBackToTheExistingClip() {
        assertEquals("sum_today", VoiceAddress.resolve("sum_today", Address.MASCULINE, null, noVariants))
    }

    @Test
    fun customRecordedPackKeepsWorking() {
        // В пакете записан только прежний клип: играет он (голос не подменяется стандартным).
        assertEquals("fast_done", VoiceAddress.resolve("fast_done", Address.MASCULINE, pack("fast_done"), withVariants))
        // Вариант записан в пакете: играет вариант из пакета.
        assertEquals("fast_done_m", VoiceAddress.resolve("fast_done", Address.MASCULINE, pack("fast_done", "fast_done_m"), noVariants))
        // Клипа нет в пакете вовсе: он и так играет стандартным голосом, значит и вариант — стандартный.
        assertEquals("enc_04_m", VoiceAddress.resolve("enc_04", Address.MASCULINE, pack("fast_go"), withVariants))
        assertEquals("enc_04", VoiceAddress.resolve("enc_04", Address.MASCULINE, pack("fast_go"), noVariants))
    }

    @Test
    fun voiceAndAddressAreIndependent() {
        // Все четыре сочетания «голос × обращение» дают играбельный клип.
        for (address in Address.entries) for (pack in listOf(null, pack("fast_done", "fast_done_m"))) {
            val id = VoiceAddress.resolve("fast_done", address, pack, noVariants)
            assertTrue(id == "fast_done" || id == "fast_done_m")
        }
    }

    @Test
    fun everyVariantHasATextInVoicegen() {
        val file = File("../../voicegen/clips.py")
        assumeTrue("нет voicegen рядом с проектом", file.exists())
        val text = file.readText(Charsets.UTF_8)
        VoiceAddress.GENDERED.forEach { id ->
            assertTrue("в voicegen/clips.py нет $id${VoiceAddress.SUFFIX}", "\"$id${VoiceAddress.SUFFIX}\"" in text)
        }
    }
}
