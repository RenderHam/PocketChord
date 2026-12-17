package com.renderham.pocketchord.audio

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
        // impulse then silence — wet tail should be non-zero later
        var out = delay.process(1f)
        assertTrue(abs(out) > 0f)
        var energy = 0f
        repeat(1000) {
            out = delay.process(0f)
            energy += abs(out)
        }
        assertTrue(energy > 0.01f, "expected delay tail, energy=$energy")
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
