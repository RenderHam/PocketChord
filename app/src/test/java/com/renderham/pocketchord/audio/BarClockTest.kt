package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BarClockTest {
    private val sr = 44_100
    private val clock = BarClock(sr)

    private fun advance(n: Int): Int {
        var wraps = 0
        for (i in 0 until n) if (clock.advanceOne()) wraps++
        return wraps
    }

    @Test
    fun barLengthMatchesBpm() {
        clock.setBpm(120)
        assertEquals(88_200f, clock.samplesPerBar, 0.01f) // 4 beats × 0.5 s × 44.1 k
        clock.setBpm(60)
        assertEquals(176_400f, clock.samplesPerBar, 0.01f)
    }

    @Test
    fun wrapsExactlyOnBarBoundary() {
        clock.setBpm(120)
        assertEquals(0, advance(88_199))
        assertTrue("last sample of the bar wraps", clock.advanceOne())
        assertEquals(1, clock.barEpoch)
        assertEquals(0f, clock.pos, 0f)
    }

    @Test
    fun bpmChangePreservesPhase() {
        clock.setBpm(120)
        advance(1_000)
        clock.setBpm(60) // phase must not jump — only the bar length changes
        assertEquals(1_000f, clock.pos, 0f)
        assertEquals(176_400f, clock.samplesPerBar, 0.01f)
        assertEquals(60, clock.lastBpm) // lastBpm follows the active BPM
    }

    @Test
    fun zeroBpmStopsButKeepsLastBpm() {
        clock.setBpm(120)
        advance(500)
        clock.setBpm(0)
        assertFalse(clock.running)
        advance(1_000)
        assertEquals("frozen while stopped", 500f, clock.pos, 0f)
        assertEquals(120, clock.lastBpm)
    }

    @Test
    fun step16TracksBarPosition() {
        clock.setBpm(120) // 88_200 samples/bar → 5_512.5 per 16th
        advance(5_513) // into step 1
        assertEquals(1, clock.step16)
        val wraps = advance(88_200 - 5_513) // land exactly on the bar boundary
        assertEquals(1, wraps)
        assertEquals(0f, clock.pos, 0f)
        assertEquals(1, clock.barEpoch)
        advance(5_513) // same step index in the next bar
        assertEquals(1, clock.step16)
        assertEquals(1, clock.barEpoch)
    }

    @Test
    fun patternEntryOnBoundaryIsImmediate() {
        clock.setBpm(120)
        val e = clock.patternEntry(16)
        assertEquals(0, e.index)
        assertEquals(0f, e.waitFraction, 1e-6f)
    }

    @Test
    fun patternEntrySixteenths() {
        clock.setBpm(120)
        advance(3_200) // x = 3200/5512.5 ≈ 0.58 of a 16th
        val e = clock.patternEntry(16)
        assertEquals(1, e.index) // next boundary is step 1
        assertEquals(0.42f, e.waitFraction, 0.05f)
    }

    @Test
    fun patternEntryEighthsForSequencer() {
        clock.setBpm(120)
        advance(5_513) // just inside 16th 1 = second half of eighth 0
        val e = clock.patternEntry(8)
        assertEquals(1, e.index) // next eighth boundary starts pattern step 1
        assertEquals(0.5f, e.waitFraction, 0.1f)
    }

    @Test
    fun patternEntryMidEighthIsHalfAStepOut() {
        clock.setBpm(120)
        advance(11_025) // 16th 2 = start of eighth 1, exactly on its boundary
        val e = clock.patternEntry(8)
        assertEquals(1, e.index)
        assertEquals(0f, e.waitFraction, 1e-3f)
    }
}
