package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
