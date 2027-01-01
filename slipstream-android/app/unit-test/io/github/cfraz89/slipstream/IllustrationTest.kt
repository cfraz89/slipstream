package io.github.cfraz89.slipstream

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IllustrationTest {
    private val all = listOf(Illustration.CfmotoPad, Illustration.DPad, Illustration.Dial)

    @Test
    fun eachLabelsLineStartsOnItsButtonAlone() {
        for (illustration in all) for ((place, part) in illustration.parts) {
            val at = illustration.parts.filterValues { part.callout.anchor in it.area }.keys
            assertEquals("$illustration $place", setOf(place), at)
        }
    }

    @Test
    fun everyButtonIsWithinTheDrawing() {
        for (illustration in all) for ((place, part) in illustration.parts) {
            assertTrue("$illustration $place", part.callout.anchor in illustration.body)
        }
    }

    @Test
    fun aTapPicksTheButtonUnderItElseTheNearest() {
        val pad = Illustration.CfmotoPad
        val places = PadPlace.entries.toSet()
        assertEquals(PadPlace.UP, pad.placeAt(Offset(0f, -0.7f), places))
        assertEquals(PadPlace.LEFT, pad.placeAt(Offset(-0.7f, 0f), places))
        assertEquals(PadPlace.MIDDLE, pad.placeAt(Offset.Zero, places))
        assertEquals(PadPlace.RIGHT, pad.placeAt(Offset(0.97f, 0.05f), places))
        assertNull(pad.placeAt(Offset(0.9f, 0.9f), places))
        assertEquals(PadPlace.LEFT, Illustration.DPad.placeAt(Offset(-0.7f, 0f), places))
    }

    @Test
    fun keysGoInPairsWithTheTrackKeysTogether() {
        fun rows(vararg inputs: Input) =
            keyRows(inputs.map { SideKey(it.title, it.mark, PadLabel(Wording.Plain("")), false, null) })
                .map { row -> row.map { key -> inputs.first { it.title == key.title } } }
        assertEquals(
            listOf(listOf(Input.BACK, Input.HOME), listOf(Input.VOICE), listOf(Input.PREVIOUS_TRACK, Input.NEXT_TRACK)),
            rows(Input.BACK, Input.HOME, Input.VOICE, Input.PREVIOUS_TRACK, Input.NEXT_TRACK),
        )
        assertEquals(listOf(listOf(Input.BACK), listOf(Input.NEXT_TRACK)), rows(Input.BACK, Input.NEXT_TRACK))
        assertEquals(emptyList<List<Input>>(), rows())
    }

    @Test
    fun aDialTurnsTheWayItsPlaceSays() {
        val (right, left) = listOf(PadPlace.RIGHT, PadPlace.LEFT).map { Illustration.Dial.parts.getValue(it).effect as PressEffect.Turn }
        assertTrue(right.degrees > 0)
        assertTrue(left.degrees < 0)
    }
}
