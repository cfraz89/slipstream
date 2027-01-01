package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Test

class BluetoothNamesTest {
    private val paired = setOf("A")

    private fun due(device: KnownDevice) = BluetoothNames.due(listOf(device), paired).isNotEmpty()
    private fun dropped(device: KnownDevice) = BluetoothNames.dropped(listOf(device), paired).isNotEmpty()

    @Test
    fun aPairedDeviceIsRenamedOnceForEachLabel() {
        assertEquals(true, due(KnownDevice("A", "CFMOTO", label = "Barbie")))
        assertEquals(false, due(KnownDevice("A", "CFMOTO", label = "Barbie", alias = "Barbie")))
        assertEquals(true, due(KnownDevice("A", "CFMOTO", label = "Ken", alias = "Barbie")))
    }

    @Test
    fun clearingTheLabelPutsTheNameBack() {
        assertEquals(true, due(KnownDevice("A", "CFMOTO", alias = "Barbie")))
        assertEquals(false, due(KnownDevice("A", "CFMOTO")))
    }

    @Test
    fun anUnpairedDeviceWaitsAndIsRenamedAfreshOncePairedAgain() {
        val away = KnownDevice("B", "CFMOTO", label = "Barbie", alias = "Barbie")
        assertEquals(false, due(away))
        assertEquals(true, dropped(away))
        assertEquals(false, dropped(away.copy(address = "A")))
    }
}
