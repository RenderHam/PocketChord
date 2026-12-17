package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TapTempoTest {
    @Test
    fun twoTapsAtOneSecondIs60bpm() {
        val times = listOf(0L, 1000L)
        assertEquals(60, TapTempo.bpm(times))
    }

    @Test
    fun fourTapsAt500msIs120bpm() {
        val times = listOf(0L, 500L, 1000L, 1500L)
        assertEquals(120, TapTempo.bpm(times))
    }

    @Test
    fun singleTapIsnull() {
        assertNull(TapTempo.bpm(listOf(100L)))
        assertNull(TapTempo.bpm(emptyList()))
    }

    @Test
    fun clampsToRange() {
        // very fast taps → clamped to MAX
        val fast = listOf(0L, 50L, 100L, 150L)
        assertEquals(TapTempo.MAX_BPM, TapTempo.bpm(fast))
        // very slow → MIN
        val slow = listOf(0L, 5000L, 10_000L)
        assertEquals(TapTempo.MIN_BPM, TapTempo.bpm(slow))
    }

    @Test
    fun recentFiltersOldTaps() {
        val now = 10_000L
        val times = listOf(0L, 8500L, 9000L, 9500L, 10_000L)
        val kept = TapTempo.recent(times, now, windowMs = 2000)
        assertEquals(listOf(8500L, 9000L, 9500L, 10_000L), kept)
    }

    @Test
    fun quarterNoteMsMatchesBpm() {
        assertEquals(1000f, TapTempo.quarterNoteMs(60), 0.01f)
        assertEquals(500f, TapTempo.quarterNoteMs(120), 0.01f)
    }

    @Test
    fun subdivisionMs_eighthAt120Is250() {
        assertEquals(250, TapTempo.subdivisionMs(120, 0.5f))
    }

    @Test
    fun subdivisionMs_sixteenthAt120Is125() {
        assertEquals(125, TapTempo.subdivisionMs(120, 0.25f))
    }

    @Test
    fun subdivisionMs_clampsToRange() {
        // absurdly slow BPM + long step → clamped to max 2000
        assertEquals(2_000, TapTempo.subdivisionMs(40, 8f))
        // absurdly fast → clamped to min 25
        assertEquals(25, TapTempo.subdivisionMs(300, 0.01f))
    }

    @Test
    fun gateMs_isPartOfStep() {
        val gate = TapTempo.gateMs(200)
        assertTrue(gate in 15..200)
        // short steps gate the full step (cannot apply 15 ms floor)
        assertEquals(10, TapTempo.gateMs(10))
    }

    @Test
    fun gateMs_neverExceedsStep() {
        for (step in listOf(25, 50, 100, 500, 2000)) {
            assertTrue(TapTempo.gateMs(step) <= step)
        }
    }
}
