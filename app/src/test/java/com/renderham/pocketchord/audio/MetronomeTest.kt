package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MetronomeTest {
    private val sr = 44_100
    private val clock = BarClock(sr)
    private val metro = Metronome(sr)

    init {
        clock.setBpm(120) // 88_200 samples/bar → quarter = 22_050
        metro.gain = 1f
    }

    private fun advance(n: Int) {
        repeat(n) { clock.advanceOne() }
    }

    private fun energy(buf: FloatArray, from: Int, until: Int): Float {
        var e = 0f
        for (i in from until until.coerceAtMost(buf.size)) e += abs(buf[i])
        return e
    }

    @Test
    fun silentWhenOff() {
        metro.on = false
        advance(30_000)
        val buf = FloatArray(30_000)
        metro.render(buf, null, clock)
        for (v in buf) assertEquals(0f, v, 0f)
    }

    @Test
    fun silentWhenClockStopped() {
        metro.on = true
        clock.setBpm(0)
        val buf = FloatArray(1_000)
        metro.render(buf, null, clock)
        for (v in buf) assertEquals(0f, v, 0f)
    }

    @Test
    fun clicksOnQuarterNotesOnly() {
        metro.on = true
        advance(30_000)
        val buf = FloatArray(30_000)
        metro.render(buf, null, clock)
        // Downbeat accent (fresh Metronome starts with lastStep = -1).
        assertTrue("accent on step 0", energy(buf, 0, 1_000) > 0.01f)
        // Quarter at walk position 22_050 → buffer index 22_049.
        assertTrue("beat on step 4", energy(buf, 22_049, 23_500) > 0.01f)
        // Eighth-offs (steps 1–3) and the gap after the accent stay clean.
        assertEquals("no click between quarters", 0f, energy(buf, 7_000, 21_000), 0f)
    }

    @Test
    fun accentLouderThanBeat() {
        metro.on = true
        advance(30_000)
        val buf = FloatArray(30_000)
        metro.render(buf, null, clock)
        var accent = 0f
        for (i in 0..1_000) accent = maxOf(accent, abs(buf[i]))
        var beat = 0f
        for (i in 22_049..23_049) beat = maxOf(beat, abs(buf[i]))
        assertTrue("accent=$accent beat=$beat", accent > beat && beat > 0.01f)
    }

    @Test
    fun downbeatAccentsAfterWrap() {
        metro.on = true
        advance(88_150) // 50 samples short of the bar line
        val before = FloatArray(50)
        metro.render(before, null, clock) // block never crosses the bar
        for (v in before) assertEquals("quiet before the bar line", 0f, v, 0f)
        repeat(100) { clock.advanceOne() } // the "looper" crosses the bar
        val after = FloatArray(100)
        metro.render(after, null, clock)
        assertTrue("accent rings after the wrap", energy(after, 50, 100) > 0.01f)
    }

    @Test
    fun gainZeroIsSilent() {
        metro.on = true
        metro.gain = 0f
        advance(30_000)
        val buf = FloatArray(30_000)
        metro.render(buf, null, clock)
        for (v in buf) assertEquals(0f, v, 0f)
    }

    @Test
    fun stereoSharesTheSameClick() {
        metro.on = true
        advance(30_000)
        val left = FloatArray(30_000)
        val right = FloatArray(30_000)
        metro.render(left, right, clock)
        assertTrue(energy(left, 0, 30_000) > 0.01f)
        for (i in left.indices) assertEquals("sample $i", left[i], right[i], 0f)
    }

    @Test
    fun switchingOffCutsTheRing() {
        metro.on = true
        advance(88_150)
        metro.render(FloatArray(50), null, clock) // accent triggers at the wrap
        metro.on = false
        val after = FloatArray(100)
        metro.render(after, null, clock)
        for (v in after) assertEquals(0f, v, 0f)
    }
}
