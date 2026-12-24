package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SamplerTest {
    private val sr = 44_100

    private fun sine(freq: Float, seconds: Float = 1f) =
        FloatArray((seconds * sr).toInt()) { i -> sin(2.0 * PI * freq * i / sr).toFloat() }

    private fun zcr(buf: FloatArray): Int {
        var z = 0
        for (i in 1 until buf.size) if ((buf[i - 1] < 0f) != (buf[i] < 0f)) z++
        return z
    }

    private fun energy(buf: FloatArray): Float {
        var e = 0f
        for (v in buf) e += v * v
        return e
    }

    private fun renderAfterWarmup(s: Sampler, freq: Float, measure: Int = 8192): FloatArray {
        s.noteOn(freq)
        s.render(FloatArray(4096)) // settle the attack ramp
        val buf = FloatArray(measure)
        s.render(buf)
        return buf
    }

    @Test
    fun playsAtBasePitch() {
        val s = Sampler(sr)
        s.load(sine(440f), 440f)
        val buf = renderAfterWarmup(s, 440f)
        assertTrue("energy=${energy(buf)}", energy(buf) > 1f)
        val z = zcr(buf)
        // 8192 samples @440 Hz ≈ 162 zero crossings
        assertTrue("zcr=$z", z in 120..210)
    }

    @Test
    fun octaveUpDoublesZeroCrossings() {
        val s = Sampler(sr)
        s.load(sine(440f), 440f)
        val z1 = zcr(renderAfterWarmup(s, 440f))
        val z2 = zcr(renderAfterWarmup(s, 880f))
        assertTrue("z1=$z1 z2=$z2", z2 > z1 * 3 / 2)
    }

    @Test
    fun noteOffReleasesToSilence() {
        val s = Sampler(sr)
        s.load(sine(440f), 440f)
        s.noteOn(440f)
        s.render(FloatArray(4096))
        s.noteOff()
        val tail = FloatArray(8192)
        s.render(tail)
        val late = tail.copyOfRange(6000, 8192)
        assertTrue("energy=${energy(late)}", energy(late) < 1e-3f)
    }

    @Test
    fun unloadedIsSilentAndSafe() {
        val s = Sampler(sr)
        val buf = FloatArray(1024)
        s.noteOn(440f)
        s.render(buf)
        s.noteOff()
        s.render(buf)
        assertEquals(0f, energy(buf), 0f)
        assertTrue(!s.loaded)
    }

    @Test
    fun retriggerRestartsFromStart() {
        val s = Sampler(sr)
        s.load(sine(440f), 440f)
        s.noteOn(440f)
        s.render(FloatArray(50_000)) // runs past the 1 s sample → ended
        s.noteOn(440f)
        val buf = FloatArray(8192)
        s.render(buf)
        assertTrue("energy=${energy(buf)}", energy(buf) > 1f)
    }

    @Test
    fun chordVoicesSoundTogether() {
        fun energyAfter(vararg freqs: Float): Float {
            val s = Sampler(sr)
            s.load(sine(440f), 440f)
            freqs.forEach { s.noteOn(it) }
            s.render(FloatArray(4096)) // settle the attack ramp
            val buf = FloatArray(8192)
            s.render(buf)
            return energy(buf)
        }
        val single = energyAfter(440f)
        val chord = energyAfter(440f, 660f)
        assertTrue("single=$single chord=$chord", chord > single * 1.5f)
    }

    @Test
    fun noteOffOneVoiceKeepsOthers() {
        val s = Sampler(sr)
        s.load(sine(440f), 440f)
        s.noteOn(440f)
        s.noteOn(880f)
        s.render(FloatArray(4096))
        s.noteOff(440f)
        val buf = FloatArray(8192)
        s.render(buf)
        val z = zcr(buf)
        // 880 Hz alone ≈ 325 crossings in 8192 samples; 440+880 would be ≈ 486.
        assertTrue("zcr=$z", z in 250..400)
        assertTrue("energy=${energy(buf)}", energy(buf) > 1f)
    }

    @Test
    fun voiceStealCapsAtEight() {
        val s = Sampler(sr)
        s.load(sine(440f), 440f)
        val freqs = floatArrayOf(440f, 554f, 659f, 740f, 880f, 988f, 1109f, 1245f, 1319f)
        freqs.forEach { s.noteOn(it) }
        assertEquals(Sampler.VOICES, s.activeVoices)
        val buf = FloatArray(4096)
        s.render(buf)
        assertTrue(buf.all { !it.isNaN() })
    }
}
