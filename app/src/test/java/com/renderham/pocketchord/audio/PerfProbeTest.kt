package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerfProbeTest {
    @Test
    fun touchThenHandoffYieldsOneSample() {
        val probe = PerfProbe()
        probe.noteTouched()
        probe.onBlockHandedOff(System.nanoTime())
        val lat = probe.drainLatencyMs()
        assertEquals(1, lat.size)
        assertTrue("lat=$lat", lat[0] >= 0.0)
        assertEquals(0, probe.drainLatencyMs().size)
    }

    @Test
    fun handoffWithoutTouchIsIgnored() {
        val probe = PerfProbe()
        probe.onBlockHandedOff(System.nanoTime())
        assertEquals(0, probe.drainLatencyMs().size)
    }

    @Test
    fun secondTouchReplacesTheFirst() {
        val probe = PerfProbe()
        probe.noteTouched()
        probe.noteTouched()
        probe.onBlockHandedOff(System.nanoTime())
        assertEquals(1, probe.drainLatencyMs().size)
    }
}
