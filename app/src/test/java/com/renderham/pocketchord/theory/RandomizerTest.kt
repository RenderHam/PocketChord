package com.renderham.pocketchord.theory

import com.renderham.pocketchord.audio.EnvelopePreset
import com.renderham.pocketchord.audio.FxType
import com.renderham.pocketchord.audio.Preset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomizerTest {
    @Test
    fun presetIndexInFactoryRange() {
        repeat(50) {
            assertTrue(Randomizer.presetIndex() in 0 until Preset.FACTORY.size)
        }
    }

    @Test
    fun fxAndEnvelopeAreValidEntries() {
        repeat(50) {
            assertTrue(FxType.entries.contains(Randomizer.fx()))
            assertTrue(EnvelopePreset.entries.contains(Randomizer.envelope()))
        }
    }

    @Test
    fun keyScaleTempoRanges() {
        repeat(100) {
            assertTrue(Randomizer.key() in 0..11)
            assertTrue(Randomizer.bpm() in 60..180)
            assertTrue(Randomizer.arpRateMs() in 50..200)
            assertTrue(Scale.entries.contains(Randomizer.scale()))
            assertTrue(ArpOrder.entries.contains(Randomizer.arpOrder()))
        }
    }

    @Test
    fun seqStepsShape() {
        repeat(50) {
            val steps = Randomizer.seqSteps()
            assertEquals(8, steps.size)
            assertTrue(steps.all { it in 0..7 })
        }
    }

    @Test
    fun arpGridShape() {
        repeat(50) {
            val grid = Randomizer.arpGrid()
            assertEquals(ArpGrid.STEPS, grid.size)
            assertTrue(grid.all { it in ArpGrid.REST..ArpGrid.ACCENT })
        }
    }

    @Test
    fun arpUpCyclesAscending() {
        assertEquals(
            listOf(0, 1, 2, 0, 1, 2),
            (0..5).map { ArpOrder.UP.noteAt(it, 3) },
        )
    }

    @Test
    fun arpDownCyclesDescending() {
        assertEquals(
            listOf(2, 1, 0, 2, 1, 0),
            (0..5).map { ArpOrder.DOWN.noteAt(it, 3) },
        )
    }

    @Test
    fun arpUpDownBounces() {
        assertEquals(
            listOf(0, 1, 2, 1, 0, 1, 2, 1),
            (0..7).map { ArpOrder.UPDOWN.noteAt(it, 3) },
        )
    }

    @Test
    fun arpRandomStaysInRange() {
        repeat(100) {
            assertTrue(ArpOrder.RANDOM.noteAt(it, 4) in 0..3)
        }
    }

    @Test
    fun arpSingleNoteAlwaysZero() {
        for (order in ArpOrder.entries) {
            assertEquals(0, order.noteAt(5, 1))
        }
    }
}
