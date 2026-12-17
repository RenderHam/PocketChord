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

    @Test
    fun reverbProducesTail() {
        val rev = ReverbFx(44_100)
        rev.process(1f)
        var energy = 0f
        repeat(8000) {
            energy += abs(rev.process(0f))
        }
        assertTrue("reverb tail energy=$energy", energy > 0.01f)
    }

    @Test
    fun lpfAttenuatesHighsOverTime() {
        val lpf = LpfFx()
        lpf.cutoff = 0.05f
        // square-ish high content: +1/-1 at high rate
        var out = 0f
        var peak = 0f
        repeat(500) { i ->
            val x = if (i % 2 == 0) 1f else -1f
            out = lpf.process(x)
            if (i > 200) peak = maxOf(peak, abs(out))
        }
        assertTrue("lpf peak=$peak", peak < 0.5f)
    }

    @Test
    fun allFxTypesProcessCleanly() {
        for (t in FxType.entries) {
            val fx = FxProcessor(44_100)
            fx.type = t
            val buf = FloatArray(512) { kotlin.math.sin(it * 0.07f).toFloat() }
            fx.process(buf)
            assertTrue(buf.all { !it.isNaN() })
            fx.reset()
        }
    }

    @Test
    fun flangerModulatesWithoutCrash() {
        val fl = FlangerFx(44_100)
        var peak = 0f
        repeat(8000) {
            val y = fl.process(0.7f)
            peak = maxOf(peak, abs(y))
        }
        assertTrue(peak > 0.1f)
        assertTrue(peak <= 1.5f)
    }

    @Test
    fun tremoloAmplitudeModulates() {
        val tr = TremoloFx(44_100)
        tr.rateHz = 20f
        tr.depth = 0.9f
        var min = Float.MAX_VALUE
        var max = Float.MIN_VALUE
        // settle LFO, then sample over a few cycles
        repeat(2000) { tr.process(1f) }
        repeat(4410) {
            val y = tr.process(1f)
            min = minOf(min, y)
            max = maxOf(max, y)
        }
        assertTrue("depth range min=$min max=$max", max - min > 0.3f)
    }

    @Test
    fun driveIncreasesRmsIntoClip() {
        val dr = DriveFx()
        dr.amount = 6f
        dr.mix = 1f
        val soft = abs(dr.process(0.2f))
        dr.amount = 1f
        val clean = abs(dr.process(0.2f))
        assertTrue(soft >= clean)
        assertTrue(soft <= 1f)
    }
}
