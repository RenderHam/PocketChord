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
    fun lpfLfoSweepsCutoffOpenAndShut() {
        val lpf = LpfFx(44_100)
        lpf.cutoff = 0.35f
        lpf.lfoRateHz = 1f // period = 44 100 samples: open near i=11 025, shut near 33 075
        lpf.lfoDepth = 1f
        var open = 0f
        var shut = 0f
        repeat(44_100) { i ->
            val x = if (i % 2 == 0) 1f else -1f
            val y = lpf.process(x)
            when {
                i in 5_000..14_000 -> open += y * y
                i in 33_000..42_000 -> shut += y * y
            }
        }
        assertTrue("lpf lfo open=$open shut=$shut", open > shut * 4f)
    }

    @Test
    fun lpfLfoDisabledByZeroDepthOrRate() {
        val plain = LpfFx()
        plain.cutoff = 0.35f
        val depthZero = LpfFx()
        depthZero.cutoff = 0.35f
        depthZero.lfoRateHz = 5.5f
        depthZero.lfoDepth = 0f
        val rateZero = LpfFx()
        rateZero.cutoff = 0.35f
        rateZero.lfoRateHz = 0f
        rateZero.lfoDepth = 1f
        repeat(1_000) { i ->
            val x = kotlin.math.sin(i * 0.1f).toFloat()
            val a = plain.process(x)
            assertEquals(a, depthZero.process(x), 0f)
            assertEquals(a, rateZero.process(x), 0f)
        }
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

    @Test
    fun momentaryEnvelopesRampAndReturnExactlyDry() {
        val m = MomentaryFx()
        val dt = 0.01f

        m.setHeld(2, true)
        repeat(5) { m.advance(dt) }
        assertTrue("lpf should ramp while held", m.lpf > 0f)
        m.setHeld(2, false)
        repeat(10) { m.advance(dt) }
        assertEquals(0f, m.lpf, 0f)

        m.setHeld(4, true)
        var prev = 0f
        repeat(10) {
            m.advance(dt)
            assertTrue("pitch should ramp upward", m.pitch >= prev)
            prev = m.pitch
        }
        assertTrue(m.pitch > 0f)
        assertTrue(m.pitchSemitones > 0f)
        m.setHeld(4, false)
        repeat(10) { m.advance(dt) }
        assertEquals(0f, m.pitch, 0f)
        assertEquals(0f, m.pitchSemitones, 0f)

        m.setHeld(6, true)
        repeat(3) { m.advance(dt) }
        assertTrue("delay should boost while held", m.delay > 0f)
        m.setHeld(6, false)
        repeat(10) { m.advance(dt) }
        assertEquals(0f, m.delay, 0f)
        assertEquals(0f, m.total, 0f)
    }

    @Test
    fun momentaryHeldPadsSumIsCapped() {
        val m = MomentaryFx()
        m.setHeld(2, true)
        m.setHeld(4, true)
        m.setHeld(6, true)
        var maxTotal = 0f
        repeat(20) {
            m.advance(0.01f)
            assertTrue(m.total <= MomentaryFx.MAX_SUM + 1e-4f)
            assertTrue(m.lpf <= 1f && m.pitch <= 1f && m.delay <= 1f)
            maxTotal = maxOf(maxTotal, m.total)
        }
        assertTrue("sum should reach the cap without exceeding it, max=$maxTotal", maxTotal > MomentaryFx.MAX_SUM - 0.01f)
    }

    @Test
    fun momentaryPitchOffsetStaysBounded() {
        val m = MomentaryFx()
        m.setHeld(4, true)
        repeat(200) { m.advance(0.01f) }
        assertTrue(m.pitchSemitones > 0f)
        assertTrue(abs(m.pitchSemitones) <= MomentaryFx.MAX_PITCH_SEMITONES + 1e-4f)
    }

    @Test
    fun momentaryFxLayersOverOffTypeAndClearsOnRelease() {
        val fx = FxProcessor(44_100)
        fx.type = FxType.OFF
        fx.lpf.momentary = 1f
        val dark = FloatArray(256) { if (it % 2 == 0) 1f else -1f }
        fx.process(dark)
        assertTrue(dark.last() < 0.5f)
        fx.lpf.momentary = 0f
        val dry = FloatArray(16) { 0.25f }
        val expected = dry.copyOf()
        fx.process(dry)
        assertTrue(dry.contentEquals(expected))
    }
}
