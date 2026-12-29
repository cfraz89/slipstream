package io.github.cfraz89.slipstream

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ReconnectsTest {
    private val iap = UUID.fromString("00000000-deca-fade-deca-deafdecacaff")
    private val handsFree = UUID.fromString("0000111e-0000-1000-8000-00805f9b34fb")

    @Test
    fun aDeviceWithAudioIsAndroidsToReconnect() = assertTrue(Reconnects.byAndroid(listOf(iap, handsFree)))

    @Test
    fun oneWithOnlyIapOrNothingListedIsnt() {
        assertFalse(Reconnects.byAndroid(listOf(iap)))
        assertFalse(Reconnects.byAndroid(emptyList()))
    }
}
