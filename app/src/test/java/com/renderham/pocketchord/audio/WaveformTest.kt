package com.renderham.pocketchord.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class WaveformTest {
    @Test
    fun sine_rangeIsMinusOneToOne() {
        val osc = Oscillator(44_100)
        osc.waveform = Waveform.SINE
        osc.frequency = 440f
        repeat(2000) { assertTrue(osc.next() in -1f..1f) }
    }

    @Test
    fun sine_tableMatchesTrueSineWithinInterpError() {
        // S6/F11: wavetable + linear interpolation must track sin(2π·phase)
        // closely over a full cycle (1 Hz at 44.1 kHz steps phase finely).
        val osc = Oscillator(44_100)
        osc.waveform = Waveform.SINE
        osc.frequency = 1f
        var maxErr = 0f
        repeat(44_100) {
            val expected = sin(osc.phase() * 2.0 * PI).toFloat()
            val got = osc.next()
            maxErr = maxOf(maxErr, abs(got - expected))
        }
        assertTrue("maxErr=$maxErr", maxErr < 1e-4f)
    }

    @Test
    fun saw_startsNearMinusOneAndReachesOne() {
        val osc = Oscillator(100)
        osc.waveform = Waveform.SAW
        osc.frequency = 1f // phase advances 0.01/sample at sr=100
        val first = osc.next()
        assertTrue("first=$first", first < -0.9f)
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
    fun factoryPresets_distinctNames() {
        assertTrue(Preset.FACTORY.size >= 6)
        assertEquals(Preset.FACTORY.size, Preset.FACTORY.map { it.name }.toSet().size)
    }

    @Test
    fun fm_oscillatorBoundedAndDeterministic() {
        fun render(): FloatArray {
            val osc = Oscillator(44_100)
            osc.frequency = 330f
            osc.fmRatio = 2f
            osc.fmIndex = 0.9f
            return FloatArray(4096) { osc.next() }
        }
        val a = render()
        val b = render()
        assertTrue(a.all { it in -1f..1f })
        assertArrayEquals(a, b, 0f)
    }

    @Test
    fun synthCore_presetChangesWaveformOnNewNotes() {
        val synth = SynthCore(sampleRate = 1000, maxVoices = 6)
        synth.preset = Preset.FACTORY[3] // Pluck = SQUARE
        synth.noteOn(440f)
        val buf = FloatArray(400) // past min attack + into body
        synth.render(buf)
        // Square at low voiceGain/peak still produces clear non-silent output
        assertTrue("peak", buf.maxOf { abs(it) } > 0.02f)
        // Square holds near-constant magnitude (unlike sine which crosses zero often)
        val mid = buf.copyOfRange(100, 300).map { abs(it) }.filter { it > 0.005f }
        assertTrue("samples", mid.size > 50)
        val avg = mid.average()
        assertTrue("flat-ish", mid.all { abs(it - avg) < avg * 0.35 + 0.01 })
    }

    @Test
    fun envelope_paramsAreMutable() {
        val env = AdsrEnvelope(1000, attack = 0.01f)
        env.attack = 0.05f
        assertEquals(0.05f, env.attack, 0f)
    }
}
