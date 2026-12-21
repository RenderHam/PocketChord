package com.renderham.pocketchord.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class VocoderTest {
    private fun sine(freq: Float, amp: Float, n: Int, sampleRate: Int = 44_100) =
        FloatArray(n) { i -> (amp * sin(2.0 * PI * freq * i / sampleRate)).toFloat() }

    private fun rms(buf: FloatArray): Float {
        var sum = 0f
        for (s in buf) sum += s * s
        return sqrt(sum / buf.size)
    }

    @Test
    fun analyzeOpensGateOnVoiceLoudSine() {
        val v = Vocoder()
        val win = sine(1000f, 0.4f, 1024)
        repeat(4) { v.analyze(win) }
        val gains = v.gainsCopy()
        val peak = gains.max()
        assertTrue("peak gain=$peak", peak > 0.4f)
    }

    @Test
    fun silenceKeepsGateClosed() {
        val v = Vocoder()
        repeat(4) { v.analyze(FloatArray(1024)) }
        assertTrue(v.gainsCopy().all { it < 0.05f })
    }

    @Test
    fun quietNoiseBelowGateStaysClosed() {
        val v = Vocoder()
        // rms ≈ 0.4/sqrt(12) ≈ 0.116? no — use very quiet noise: amp 0.01 → rms ~0.006
        val win = FloatArray(1024) { i -> ((i * 31 % 17) / 17f - 0.5f) * 0.02f }
        repeat(4) { v.analyze(win) }
        assertTrue(v.gainsCopy().all { it < 0.1f })
    }

    @Test
    fun processMutesWhenGainsAreZero() {
        val v = Vocoder()
        val buf = sine(1000f, 0.5f, 2048)
        v.process(buf)
        assertTrue("rms=${rms(buf)}", rms(buf) < 1e-3f)
    }

    @Test
    fun processPassesBandContentWhenOpen() {
        val v = Vocoder()
        val win = sine(1000f, 0.4f, 1024)
        repeat(4) { v.analyze(win) }
        val buf = sine(1000f, 0.5f, 2048)
        v.process(buf)
        assertTrue("rms=${rms(buf)}", rms(buf) > 0.01f)
    }

    @Test
    fun resetClearsEverything() {
        val v = Vocoder()
        repeat(4) { v.analyze(sine(1000f, 0.4f, 1024)) }
        assertTrue(v.gateOpen)
        v.reset()
        assertFalse(v.gateOpen)
        assertTrue(v.gainsCopy().all { it == 0f })
        val buf = sine(1000f, 0.5f, 512)
        v.process(buf)
        assertTrue(rms(buf) < 1e-3f)
    }

    @Test
    fun bassFundamentalsSurviveTheBandRange() {
        val v = Vocoder()
        repeat(4) { v.analyze(sine(100f, 0.4f, 1024)) }
        val buf = sine(100f, 0.5f, 2048)
        v.process(buf)
        assertTrue("rms=${rms(buf)}", rms(buf) > 0.3f)
    }

    @Test
    fun loudVoiceKeepsSpectralShapeInsteadOfPinning() {
        val v = Vocoder()
        repeat(4) { v.analyze(sine(1000f, 0.4f, 1024)) }
        val peak = v.gainsCopy().max()
        assertTrue("peak=$peak", peak > 0.4f)
        assertTrue("soft clip stays below 1, peak=$peak", peak < 0.99f)
    }

    @Test
    fun gateHysteresisHoldsOpenAtBorderlineLevel() {
        val v = Vocoder()
        repeat(4) { v.analyze(sine(1000f, 0.4f, 1024)) }
        assertTrue(v.gateOpen)
        val borderline = sine(1000f, 0.012f * sqrt(2f), 1024)
        v.analyze(borderline)
        assertTrue("gate stays open above close threshold", v.gateOpen)
        val fresh = Vocoder()
        fresh.analyze(borderline)
        assertFalse("fresh gate must not open below open threshold", fresh.gateOpen)
    }
}
