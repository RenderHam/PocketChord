package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FxTest {
    @Test
    fun offPassesSignalUntouched() {
        val fx = FxProcessor(44_100)
        fx.type = FxType.OFF
        val probe = FloatArray(64) { 0.25f }
        val expected = probe.copyOf()
        fx.process(probe)
        fx.process(probe)
        assertTrue(probe.contentEquals(expected))
    }

    @Test
    fun delayInjectsEchoEnergy() {
        val delay = DelayFx(44_100)
        delay.timeMs = 10f
        delay.feedback = 0.5f
        delay.mix = 0.5f
        val out = delay.process(1f)
        assertTrue(abs(out) > 0f)
        var energy = 0f
        repeat(1000) {
            val y = delay.process(0f)
            energy += abs(y)
        }
        assertTrue("expected delay tail, energy=$energy", energy > 0.01f)
    }

    @Test
    fun chorusKeepsSignalActive() {
        val ch = ChorusFx(44_100)
        var peak = 0f
        repeat(5000) {
            val y = ch.process(0.8f)
            peak = maxOf(peak, abs(y))
        }
        assertTrue(peak > 0.1f)
        assertTrue(peak <= 1.5f)
    }

    @Test
    fun bothAppliesWithoutCrash() {
        val fx = FxProcessor(44_100)
        fx.type = FxType.BOTH
        val buf = FloatArray(1024)
        for (i in buf.indices) buf[i] = kotlin.math.sin(i * 0.05f).toFloat()
        fx.process(buf)
        assertTrue(buf.any { abs(it) > 0f })
        fx.reset()
    }

    @Test
    fun fxTypeLabelsUnique() {
        val labels = FxType.entries.map { it.label }
        assertEquals(labels.size, labels.toSet().size)
    }
}
