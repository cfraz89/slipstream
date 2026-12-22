package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class UnitNoticeTest {
    @Test
    fun eachUnitHasItsOwnTag() {
        assertNotEquals(UnitNotice.of("00:11:22:33:44:55", "Car").tag, UnitNotice.of("AA:BB:CC:DD:EE:FF", "Car").tag)
    }

    @Test
    fun anAddressInEitherCaseIsTheSameUnit() {
        val upper = UnitNotice.of("AA:BB:CC:DD:EE:FF", "Bike")
        val lower = UnitNotice.of("aa:bb:cc:dd:ee:ff", "Bike")
        assertEquals(upper.tag, lower.tag)
        assertEquals(upper.tag.hashCode(), lower.tag.hashCode())
        assertEquals("AA:BB:CC:DD:EE:FF", lower.address)
        assertEquals(lower.tag, lower.address)
    }

    @Test
    fun offersToConnectTheDisabledUnit() {
        val notice = UnitNotice.of("aa:bb:cc:dd:ee:ff", "Bike")
        assertEquals("Bike (Disabled)", notice.title)
        assertEquals("Tap to connect", notice.text)
    }
}
