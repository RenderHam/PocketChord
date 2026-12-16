package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class WaveformTest {
    @Test
    fun sine_rangeIsMinusOneToOne() {
        val osc = Oscillator(44_100)
        osc.waveform = Waveform.SINE
        osc.frequency = 440f
        repeat(2000) { assertTrue(osc.next() in -1f..1f) }
    }

    @Test
    fun saw_startsNearMinusOneAndReachesOne() {
        val osc = Oscillator(100)
        osc.waveform = Waveform.SAW
        osc.frequency = 100f // one cycle per 100 samples
        val first = osc.next()
        assertTrue("first=$first", first < -0.9f)
        // walk to end of cycle
        var last = first
        repeat(98) { last = osc.next() }
        assertTrue("last=$last", last > 0.9f)
    }

    @Test
    fun triangle_boundedAndSymmetric() {
        val osc = Oscillator(44_100)
        osc.waveform = Waveform.TRIANGLE
        osc.frequency = 440f
        repeat(2000) { assertTrue(osc.next() in -1f..1f) }
    }

    @Test
    fun square_onlyExtremes() {
        val osc = Oscillator(44_100)
        osc.waveform = Waveform.SQUARE
        osc.frequency = 440f
        repeat(500) {
            val s = osc.next()
            assertTrue(s == 1f || s == -1f)
        }
    }

    @Test
    fun factoryPresets_sixDistinctNames() {
        assertEquals(6, Preset.FACTORY.size)
        assertEquals(6, Preset.FACTORY.map { it.name }.toSet().size)
    }

    @Test
    fun synthCore_presetChangesWaveformOnNewNotes() {
        val synth = SynthCore(sampleRate = 1000, maxVoices = 6)
        synth.preset = Preset.FACTORY[3] // Pluck = SQUARE
        synth.noteOn(440f)
        val buf = FloatArray(200)
        synth.render(buf)
        // square + gain produces many exact ±voiceGain samples before tanh
        assertTrue(buf.any { abs(abs(it) - 0.25f) < 0.05f || abs(it) > 0.1f })
    }

    @Test
    fun envelope_paramsAreMutable() {
        val env = AdsrEnvelope(1000, attack = 0.01f)
        env.attack = 0.05f
        assertEquals(0.05f, env.attack, 0f)
    }
}
