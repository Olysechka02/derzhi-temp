package com.olesya.intervalrun.domain.hr

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectPlannerTest {
    @Test fun connectsByAddressUntilTwoFailuresThenScansForAddress() {
        val p = ConnectPlanner()
        assertEquals(ConnectStep.CONNECT, p.next(hasName = true))
        p.connectFailed()
        assertEquals(ConnectStep.CONNECT, p.next(hasName = true))
        p.connectFailed()
        assertEquals(ConnectStep.SCAN_ADDRESS, p.next(hasName = true))
    }

    @Test fun oneScanPerCycle() {
        val p = ConnectPlanner()
        repeat(2) { p.connectFailed() }
        assertEquals(ConnectStep.SCAN_ADDRESS, p.next(true))
        p.scanFinished(found = false)
        // После поиска — снова два подключения по адресу, и только потом новый поиск.
        assertEquals(ConnectStep.CONNECT, p.next(true))
        p.connectFailed()
        assertEquals(ConnectStep.CONNECT, p.next(true))
        p.connectFailed()
        assertEquals(ConnectStep.SCAN_ADDRESS, p.next(true))
    }

    @Test fun afterThreeMissedScansLooksForSameName() {
        val p = ConnectPlanner()
        repeat(3) {
            repeat(2) { p.connectFailed() }
            assertEquals(ConnectStep.SCAN_ADDRESS, p.next(true))
            p.scanFinished(found = false)
        }
        repeat(2) { p.connectFailed() }
        assertEquals(ConnectStep.SCAN_ADDRESS_OR_NAME, p.next(hasName = true))
        // Без имени искать по имени нечего.
        assertEquals(ConnectStep.SCAN_ADDRESS, p.next(hasName = false))
    }

    @Test fun successResetsEverything() {
        val p = ConnectPlanner()
        repeat(3) { repeat(2) { p.connectFailed() }; p.scanFinished(false) }
        p.connected()
        assertEquals(ConnectStep.CONNECT, p.next(true))
        repeat(2) { p.connectFailed() }
        assertEquals(ConnectStep.SCAN_ADDRESS, p.next(true))
    }

    @Test fun foundDeviceDecision() {
        val p = ConnectPlanner()
        val me = "AA:BB"
        assertEquals(ScanPick.USE, p.pick(ConnectStep.SCAN_ADDRESS, "AA:BB", "COROS", me, "COROS"))
        assertEquals(ScanPick.IGNORE, p.pick(ConnectStep.SCAN_ADDRESS, "CC:DD", "COROS", me, "COROS"))
        // Поиск по имени: то же имя, другой адрес — часы сменили адрес, берём и запоминаем новый.
        assertEquals(ScanPick.ADOPT, p.pick(ConnectStep.SCAN_ADDRESS_OR_NAME, "CC:DD", "COROS", me, "COROS"))
        assertEquals(ScanPick.USE, p.pick(ConnectStep.SCAN_ADDRESS_OR_NAME, "AA:BB", null, me, "COROS"))
        assertEquals(ScanPick.IGNORE, p.pick(ConnectStep.SCAN_ADDRESS_OR_NAME, "CC:DD", "Polar", me, "COROS"))
        assertEquals(ScanPick.IGNORE, p.pick(ConnectStep.SCAN_ADDRESS_OR_NAME, "CC:DD", null, me, null))
    }
}

class ScanListTest {
    private fun d(a: String, name: String?, rssi: Int, hr: Boolean) = SeenDevice(a, name, rssi, hr)

    @Test fun filteredShowsOnlyHrSortedBySignal() {
        val all = listOf(d("1", "Наушники", -40, false), d("2", "COROS", -70, true), d("3", null, -50, true))
        assertEquals(listOf("3", "2"), ScanList.visible(all, showAll = false).map { it.address })
    }

    @Test fun wideShowsNamedDevicesHrFirst() {
        val all = listOf(
            d("1", "Наушники", -40, false), d("2", "COROS PACE 3", -70, true),
            d("3", null, -30, false), d("4", "Часы", -60, false),
        )
        assertEquals(listOf("2", "1", "4"), ScanList.visible(all, showAll = true).map { it.address })
    }

    @Test fun widenAfterEightSecondsWithoutHr() {
        assertEquals(false, ScanList.shouldWiden(elapsedMs = 7_999, anyHr = false))
        assertEquals(true, ScanList.shouldWiden(elapsedMs = 8_000, anyHr = false))
        assertEquals(false, ScanList.shouldWiden(elapsedMs = 20_000, anyHr = true))
    }

    @Test fun mergeKeepsNameAndHrFlag() {
        val old = d("1", "COROS", -80, true)
        assertEquals(d("1", "COROS", -60, true), ScanList.merge(old, d("1", null, -60, false)))
    }

    @Test fun verifyTexts() {
        assertEquals("Это устройство не передаёт пульс", HrSetupText.verify(ProbeResult.NO_HR))
        assertEquals(
            "Не получилось подключиться. Проверь, что часы рядом, трансляция пульса включена и они не подключены к другому приложению",
            HrSetupText.verify(ProbeResult.FAILED),
        )
        assertEquals(null, HrSetupText.verify(ProbeResult.HAS_HR))
    }
}
