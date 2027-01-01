package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.BorrowedNight.Change
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickSettingsTest {
    @Test
    fun thePhonesThemeIsKeptUntilGivenBack() {
        val scheduled = "custom_schedule"
        val dark = BorrowedNight.change("yes", scheduled, null)
        assertEquals(Change(BorrowedNight(scheduled, "yes"), "yes"), dark)
        val light = BorrowedNight.change("no", "yes", dark.keep)
        assertEquals(Change(BorrowedNight(scheduled, "no"), "no"), light)
        assertEquals(Change(null, scheduled), BorrowedNight.change(null, "no", light.keep))
    }

    @Test
    fun aThemeChosenOnThePhoneMeanwhileStays() {
        val borrowed = BorrowedNight("no", "yes")
        assertEquals(Change(null, "auto"), BorrowedNight.change(null, "auto", borrowed))
        assertEquals(Change(BorrowedNight("auto", "yes"), "yes"), BorrowedNight.change("yes", "auto", borrowed))
    }

    @Test
    fun aThemeThePhoneHasAlreadyLeavesNothingToGiveBack() {
        assertEquals(Change(null, "yes"), BorrowedNight.change("yes", "yes", null))
    }

    @Test
    fun scaleStepsOntoItsGridWithinItsRange() {
        fun step(value: Int, by: Int) = steppedScale(value, by, DeviceScale.RANGE, DeviceScale.STEP)
        assertEquals(listOf(125, 75), listOf(step(100, 1), step(100, -1)))
        assertEquals(listOf(150, 125), listOf(step(130, 1), step(130, -1)))
        assertEquals(listOf(300, 25), listOf(step(300, 1), step(25, -1)))
    }
}
