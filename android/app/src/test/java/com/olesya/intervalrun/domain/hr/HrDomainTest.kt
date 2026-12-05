package com.olesya.intervalrun.domain.hr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

class HrParserTest {
    @Test fun uint8WithoutContactFeature() {
        val s = HrParser.parse(bytes(0x00, 0x48))!!
        assertEquals(72, s.bpm)
        assertEquals(Contact.NOT_SUPPORTED, s.contact)
        assertNull(s.energyKj)
        assertEquals(emptyList<Int>(), s.rrMs)
    }

    /** Типичный пакет часов/пояса: контакт есть, 148 уд/мин, один RR 832/1024 с. */
    @Test fun contactDetectedWithRr() {
        val s = HrParser.parse(bytes(0x16, 0x94, 0x40, 0x03))!!
        assertEquals(148, s.bpm)
        assertEquals(Contact.CONTACT, s.contact)
        assertEquals(listOf(813), s.rrMs)
    }

    @Test fun contactSupportedButNotDetected() {
        assertEquals(Contact.NO_CONTACT, HrParser.parse(bytes(0x04, 0x50))!!.contact)
    }

    @Test fun uint16Value() {
        assertEquals(154, HrParser.parse(bytes(0x01, 0x9A, 0x00))!!.bpm)
        assertEquals(256, HrParser.parse(bytes(0x01, 0x00, 0x01))!!.bpm)
    }

    @Test fun uint16WithEnergy() {
        val s = HrParser.parse(bytes(0x09, 0x60, 0x00, 0x10, 0x27))!!
        assertEquals(96, s.bpm)
        assertEquals(10000, s.energyKj)
    }

    @Test fun energyAndTwoRrIntervals() {
        val s = HrParser.parse(bytes(0x18, 0x8C, 0x34, 0x12, 0x00, 0x04, 0xFF, 0x03))!!
        assertEquals(140, s.bpm)
        assertEquals(0x1234, s.energyKj)
        assertEquals(listOf(1000, 999), s.rrMs)
    }

    @Test fun truncatedOrEmptyPayloads() {
        assertNull(HrParser.parse(ByteArray(0)))
        assertNull(HrParser.parse(bytes(0x00)))
        assertNull(HrParser.parse(bytes(0x01, 0x50))) // 16 бит заявлено, байт один
        assertNull(HrParser.parse(bytes(0x08, 0x50, 0x01))) // энергия заявлена, байт не хватает
        // Хвост RR из одного байта — отбрасывается, пульс остаётся.
        assertEquals(listOf(1000), HrParser.parse(bytes(0x10, 0x50, 0x00, 0x04, 0x07))!!.rrMs)
    }
}

class PulseSessionTest {
    private fun s(bpm: Int, contact: Contact = Contact.CONTACT) = HrSample(bpm, contact)

    @Test fun timeWeightedAverageAndMax() {
        val p = PulseSession(startMs = 0)
        p.add(0, s(100))
        p.add(1_000, s(200)) // 100 держался 1 с
        p.add(4_000, s(150)) // 200 держался 3 с
        val r = p.result(5_000) // 150 держится до конца — 1 с
        // (100·1 + 200·3 + 150·1) / 5 = 170
        assertEquals(170, r.avg)
        assertEquals(200, r.max)
        assertEquals(3, r.samples)
        assertEquals(1.0, r.coverage, 1e-9)
    }

    @Test fun ignoresZeroTooHighAndNoContact() {
        val p = PulseSession(startMs = 0)
        p.add(0, s(120))
        p.add(1_000, s(0))
        p.add(2_000, s(250))
        p.add(3_000, s(90, Contact.NO_CONTACT))
        p.add(4_000, s(120))
        val r = p.result(5_000)
        assertEquals(120, r.avg)
        assertEquals(120, r.max)
        assertEquals(2, r.samples)
        // 0–1 с и 4–5 с покрыты, 1–4 с — нет.
        assertEquals(0.4, r.coverage, 1e-9)
    }

    @Test fun notSupportedContactCounts() {
        val p = PulseSession(startMs = 0)
        p.add(0, s(130, Contact.NOT_SUPPORTED))
        assertEquals(130, p.result(1_000).avg)
    }

    @Test fun survivesGapsAndHoldsAtMostFiveSeconds() {
        val p = PulseSession(startMs = 0)
        p.add(0, s(100))
        p.gap(1_000) // связь пропала
        p.add(60_000, s(140)) // вернулась через минуту
        p.add(61_000, s(140))
        val r = p.result(62_000)
        // покрыто: 0–1 с (100) + 60–62 с (140) = 3 с из 62
        assertEquals(3_000.0 / 62_000, r.coverage, 1e-9)
        assertEquals(127, r.avg) // (100 + 280) / 3 = 126,67
        assertEquals(140, r.max)
        // Без gap держим значение не дольше 5 с.
        val q = PulseSession(startMs = 0)
        q.add(0, s(100))
        q.add(20_000, s(100))
        assertEquals(10_000.0 / 30_000, q.result(30_000).coverage, 1e-9)
    }

    @Test fun samplesBeforeStartAndEmptySession() {
        val p = PulseSession(startMs = 10_000)
        assertNull(p.result(20_000).avg)
        assertEquals(0.0, p.result(20_000).coverage, 1e-9)
        p.add(9_000, s(150))
        p.add(11_000, s(150))
        assertEquals(2, p.result(20_000).samples)
        assertTrue(p.result(20_000).coverage > 0.0)
        assertEquals(0.0, PulseSession(startMs = 5).result(5).coverage, 1e-9)
    }

    @Test fun resultDoesNotChangeTheSession() {
        val p = PulseSession(startMs = 0)
        p.add(0, s(100))
        p.result(1_000)
        p.add(2_000, s(200))
        assertEquals(150, p.result(4_000).avg) // 100·2 + 200·2
    }
}

class PulseRuleTest {
    private fun r(avg: Int?, max: Int?, coverage: Double) = PulseResult(avg, max, if (avg == null) 0 else 10, coverage)

    @Test fun halfOrMoreIsAuto() {
        assertEquals(PulseOutcome.Auto(148, 171), PulseRule.decide(r(148, 171, 0.5)))
        assertEquals(PulseOutcome.Auto(148, 171), PulseRule.decide(r(148, 171, 0.97)))
    }

    @Test fun belowHalfIsSuggestion() {
        assertEquals(PulseOutcome.Suggest(140, 160), PulseRule.decide(r(140, 160, 0.49)))
    }

    @Test fun nothingMeasured() {
        assertEquals(PulseOutcome.None, PulseRule.decide(null))
        assertEquals(PulseOutcome.None, PulseRule.decide(r(null, null, 0.0)))
    }

    /** Значения, которые нельзя внести руками (степпер принимает 60–220), автоматом не пишутся. */
    @Test fun outsideManualRangeIsOnlySuggested() {
        assertEquals(PulseOutcome.Suggest(55, 70), PulseRule.decide(r(55, 70, 0.9)))
        assertEquals(PulseOutcome.Suggest(150, 225), PulseRule.decide(r(150, 225, 0.9)))
    }
}

class ReconnectPolicyTest {
    @Test fun backoffDoublesUpToCapAndResets() {
        val p = ReconnectPolicy()
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), List(7) { p.nextDelayMs() })
        p.reset()
        assertEquals(1_000L, p.nextDelayMs())
    }
}

class HrChipTest {
    @Test fun states() {
        assertEquals(HrChip.Hidden, HrChip.of(remembered = false, connected = true, lastBpm = 120, lastAtMs = 0, nowMs = 0))
        assertEquals(HrChip.NoSignal, HrChip.of(remembered = true, connected = false, lastBpm = 120, lastAtMs = 0, nowMs = 1_000))
        assertEquals(HrChip.Bpm(148), HrChip.of(remembered = true, connected = true, lastBpm = 148, lastAtMs = 1_000, nowMs = 3_000))
        // Значение старше 5 с — «♥ —», а не застывшая цифра.
        assertEquals(HrChip.NoSignal, HrChip.of(remembered = true, connected = true, lastBpm = 148, lastAtMs = 1_000, nowMs = 7_000))
        assertEquals(HrChip.NoSignal, HrChip.of(remembered = true, connected = true, lastBpm = null, lastAtMs = null, nowMs = 7_000))
        assertEquals("♥ 148", HrChip.Bpm(148).text)
        assertEquals("♥ —", HrChip.NoSignal.text)
    }
}

class HrSetupTextTest {
    @Test fun oneLineStates() {
        assertEquals("На телефоне нет Bluetooth — подключить часы не получится", HrSetupText.status(HrEnv(hasBle = false)))
        assertEquals("Bluetooth выключен — включи его в шторке", HrSetupText.status(HrEnv(bluetoothOn = false)))
        assertEquals(
            "Нет разрешения на поиск устройств рядом — нажми «Подключить часы» и разреши",
            HrSetupText.status(HrEnv(permitted = false)),
        )
        assertEquals(
            "Включи геолокацию — на этой версии Android без неё Bluetooth-поиск не работает",
            HrSetupText.status(HrEnv(locationNeededOff = true)),
        )
        assertNull(HrSetupText.status(HrEnv()))
    }

    @Test fun signalWords() {
        assertEquals("сильный сигнал", HrSetupText.signal(-50))
        assertEquals("средний сигнал", HrSetupText.signal(-75))
        assertEquals("слабый сигнал", HrSetupText.signal(-90))
    }
}
