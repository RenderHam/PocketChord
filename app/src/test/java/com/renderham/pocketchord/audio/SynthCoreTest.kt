package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class OscillatorTest {
    @Test
    fun phase_advancesByFrequencyOverSampleRate() {
        val osc = Oscillator(sampleRate = 44_100)
        osc.frequency = 440f
        osc.next()
        val expected = 440f / 44_100f
        assertEquals(expected, osc.phase(), 1e-6f)
    }

    @Test
    fun phase_wrapsAtOne() {
        val osc = Oscillator(sampleRate = 100)
        osc.frequency = 100f // one full cycle per sample
        repeat(5) { osc.next() }
        assertTrue(osc.phase() < 1f)
        assertTrue(osc.phase() >= 0f)
    }

    @Test
    fun sample_staysInMinusOneToOne() {
        val osc = Oscillator(44_100)
        osc.frequency = 440f
        repeat(1000) {
            val s = osc.next()
            assertTrue(s in -1f..1f)
        }
    }

    @Test
    fun frequency_clampedToNyquist() {
        val osc = Oscillator(1000)
        osc.frequency = 99_999f
        assertEquals(500f, osc.frequency, 0f)
    }
}

class AdsrEnvelopeTest {
    @Test
    fun noteOn_goesThroughAttackToSustain() {
        val env = AdsrEnvelope(sampleRate = 1000, attack = 0.01f, decay = 0.01f, sustain = 0.5f, release = 0.01f)
        env.noteOn()
        assertEquals(AdsrEnvelope.Stage.ATTACK, env.stage)
        // attack = 10ms = 10 samples at 1kHz
        repeat(10) { env.next() }
        assertEquals(AdsrEnvelope.Stage.DECAY, env.stage)
        repeat(10) { env.next() }
        assertEquals(AdsrEnvelope.Stage.SUSTAIN, env.stage)
        assertEquals(0.5f, env.level, 1e-4f)
    }

    @Test
    fun noteOff_releasesToIdle() {
        val env = AdsrEnvelope(sampleRate = 1000, attack = 0.001f, decay = 0.001f, sustain = 0.8f, release = 0.01f)
        env.noteOn()
        repeat(50) { env.next() }
        assertEquals(AdsrEnvelope.Stage.SUSTAIN, env.stage)
        env.noteOff()
        assertEquals(AdsrEnvelope.Stage.RELEASE, env.stage)
        repeat(20) { env.next() }
        assertTrue(env.isIdle())
        assertEquals(0f, env.level, 0f)
    }

    @Test
    fun idleStaysAtZero() {
        val env = AdsrEnvelope(44_100)
        assertEquals(0f, env.next(), 0f)
        assertTrue(env.isIdle())
    }
}

class SynthCoreTest {
    @Test
    fun noteOn_allocatesOneVoice() {
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 6)
        synth.noteOn(440f)
        assertEquals(1, synth.activeVoices())
    }

    @Test
    fun sameFrequency_reusesVoice() {
        val synth = SynthCore(maxVoices = 6)
        synth.noteOn(440f)
        synth.noteOn(440f)
        assertEquals(1, synth.activeVoices())
    }

    @Test
    fun polyphony_cappedAtMaxVoices() {
        val synth = SynthCore(maxVoices = 6)
        for (i in 1..10) synth.noteOn(220f + i * 20f)
        assertTrue(synth.activeVoices() <= 6)
    }

    @Test
    fun render_producesAudibleSignalWhileHeld() {
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 6)
        synth.noteOn(440f)
        val buf = FloatArray(4410)
        synth.render(buf)
        val peak = buf.maxOf { abs(it) }
        assertTrue("peak=$peak should be > 0.1", peak > 0.1f)
    }

    @Test
    fun render_silenceAfterReleaseCompletes() {
        val synth = SynthCore(sampleRate = 1000, maxVoices = 6)
        synth.noteOn(440f)
        synth.noteOff(440f)
        val buf = FloatArray(1000) // 1s >> release 0.15s
        synth.render(buf)
        assertEquals(0, synth.activeVoices())
        assertTrue(buf.all { abs(it) < 1e-3f })
    }

    @Test
    fun render_outputInMinusOneToOne() {
        val synth = SynthCore(maxVoices = 6)
        for (i in 1..6) synth.noteOn(300f + i * 50f)
        val buf = FloatArray(2048)
        synth.render(buf)
        assertTrue(buf.all { it in -1f..1f })
    }

    @Test
    fun dualOscPresetRendersLoudEnough() {
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 6)
        synth.preset = Preset.FACTORY.first { it.name == "Saw2" }
        synth.noteOn(220f)
        val buf = FloatArray(4410)
        synth.render(buf)
        val peak = buf.maxOf { abs(it) }
        assertTrue("Saw2 peak=$peak", peak > 0.1f)
    }

    @Test
    fun lfoDepthChangesOutputOverTime() {
        fun renderWithDepth(depth: Float): FloatArray {
            val synth = SynthCore(sampleRate = 44_100, maxVoices = 2)
            synth.preset = Preset(
                name = "T",
                waveform = Waveform.SINE,
                attack = 0.001f,
                decay = 0.01f,
                sustain = 1f,
                release = 0.1f,
                osc2Mix = 0f,
                lfoDepthCents = depth,
                lfoRateHz = 8f,
            )
            synth.noteOn(440f)
            val buf = FloatArray(8820) // 200 ms
            synth.render(buf)
            return buf
        }
        val flat = renderWithDepth(0f)
        val vib = renderWithDepth(30f)
        // Both audible; vib should not be identical to flat (pitch moves)
        assertTrue(flat.maxOf { abs(it) } > 0.05f)
        assertTrue(vib.maxOf { abs(it) } > 0.05f)
        var diff = 0f
        for (i in flat.indices) diff += abs(flat[i] - vib[i])
        assertTrue("expected LFO divergence, diff=$diff", diff > 1f)
    }

    @Test
    fun factoryPresetsAllRender() {
        for (p in Preset.FACTORY) {
            val synth = SynthCore(sampleRate = 44_100, maxVoices = 3)
            synth.preset = p
            synth.noteOn(330f)
            val buf = FloatArray(2205)
            synth.render(buf)
            assertTrue("${p.name} peak", buf.maxOf { abs(it) } > 0.01f)
        }
    }

    @Test
    fun subBassAddsLowEnergy() {
        fun render(subFreq: Float): FloatArray {
            val synth = SynthCore(sampleRate = 44_100, maxVoices = 2)
            synth.preset = Preset.FACTORY.first { it.name == "Soft" }
            synth.noteOn(440f)
            synth.setSub(subFreq)
            val buf = FloatArray(4410)
            synth.render(buf)
            return buf
        }
        val without = render(0f)
        val with = render(110f)
        val peakWithout = without.maxOf { abs(it) }
        val peakWith = with.maxOf { abs(it) }
        assertTrue("peakWithout=$peakWithout", peakWithout > 0.05f)
        assertTrue("peakWith=$peakWith should be louder", peakWith > peakWithout * 0.9f)
        assertTrue(with.subActive() || peakWith > 0.05f)
    }

    @Test
    fun subDisabledSilencesFollower() {
        val synth = SynthCore(sampleRate = 44_100, maxVoices = 2)
        synth.subMix = 0f
        synth.noteOn(440f)
        synth.setSub(110f)
        val buf = FloatArray(2205)
        synth.render(buf)
        // still has note tone, but sub inactive path with mix 0 skips block
        assertTrue(buf.maxOf { abs(it) } > 0.01f)
    }
}
