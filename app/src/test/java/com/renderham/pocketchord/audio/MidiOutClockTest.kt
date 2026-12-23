package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class MidiOutClockTest {

    @Test
    fun tickIntervalMatches24Ppqn() {
        // 120 BPM = 500 ms quarter → one tick every 500/24 ms.
        assertEquals(20_833_333L, tickIntervalNanos(120))
        // 60 BPM = 1 s quarter → one tick every 1/24 s.
        assertEquals(41_666_666L, tickIntervalNanos(60))
    }

    @Test
    fun unusableTempoHasNoInterval() {
        assertEquals(-1L, tickIntervalNanos(0))
        assertEquals(-1L, tickIntervalNanos(-5))
    }

    @Test
    fun intervalShrinksAsTempoRises() {
        assert(tickIntervalNanos(180) < tickIntervalNanos(90))
    }
}
