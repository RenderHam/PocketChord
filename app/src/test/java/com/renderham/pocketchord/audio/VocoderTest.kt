package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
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

    @Test
    fun configureChangesGateThreshold() {
        val v = Vocoder()
        val voice = sine(1000f, 0.04f, 1024) // rms ≈ 0.028 — over gate 31, under gate 127
        v.configure(formantSemitones = 0, q = 1f, gateMidi = 127, attackMs = 2f, releaseMs = 25f)
        repeat(4) { v.analyze(voice) }
        assertFalse(v.gateOpen)
        assertTrue(v.gainsCopy().all { it < 0.05f })
        // Manual default gate (31) opens on the same voice
        v.configure(formantSemitones = 0, q = 1f, gateMidi = 31, attackMs = 2f, releaseMs = 25f)
        repeat(4) { v.analyze(voice) }
        assertTrue(v.gateOpen)
    }

    @Test
    fun configureFormantShiftMovesBandCenters() {
        val base = Vocoder()
        repeat(4) { base.analyze(sine(1000f, 0.4f, 1024)) }
        val shifted = Vocoder()
        shifted.configure(formantSemitones = 12, q = 1f, gateMidi = 31, attackMs = 2f, releaseMs = 25f)
        repeat(4) { shifted.analyze(sine(1000f, 0.4f, 1024)) }
        val a = base.gainsCopy()
        val b = shifted.gainsCopy()
        val peakA = a.indices.maxBy { a[it] }
        val peakB = b.indices.maxBy { b[it] }
        // 1 kHz sits at band 7 when centers start at 100 Hz; with ×2 centers
        // it is captured by band 5 instead.
        assertTrue("peak band moves: $peakA -> $peakB", peakB != peakA)
        assertTrue("shifted still opens", b.max() > 0.4f)
        // Shifted filter bank must stay finite (stable SVF range).
        val buf = sine(1000f, 0.5f, 512)
        shifted.process(buf)
        assertTrue(buf.all { it == it })
    }

    @Test
    fun configureClampsToManualRanges() {
        val v = Vocoder()
        v.configure(formantSemitones = 99, q = 0f, gateMidi = -1, attackMs = 0.1f, releaseMs = 500f)
        assertEquals(2f, v.formantShift, 0f) // +12 st = ×2
        assertEquals(0.5f, v.bandQ, 0f)
        assertEquals(0.0001f, v.gateThreshold, 0f)
        assertEquals(1f, v.attackCoef, 0f) // 0.5 ms → ~instant
        assertEquals(0.11f, v.releaseCoef, 0.01f) // 200 ms → 1 − e^(−23.2/200)
        // Clamped values must keep the filter finite (no NaN from 1/Q blow-up).
        val buf = sine(1000f, 0.5f, 512)
        v.process(buf)
        assertTrue(buf.all { it == it }) // NaN check
    }

    @Test
    fun defaultConfigure_matchesManualDefaults() {
        val v = Vocoder()
        v.configure(formantSemitones = 0, q = 1f, gateMidi = 31, attackMs = 2f, releaseMs = 25f)
        assertEquals(1f, v.formantShift, 0f)
        assertEquals(1f, v.bandQ, 0f)
        assertEquals(Vocoder.GATE_RMS, v.gateThreshold, 1e-6f)
        assertEquals(1f, v.attackCoef, 1e-4f) // 2 ms → 1 − e^(−23.2/2) ≈ 0.99999
        assertEquals(0.6f, v.releaseCoef, 0.01f)
        assertEquals(1f, v.noiseAmount, 0f) // Noise Level "starts high"
    }

    @Test
    fun noiseLevelScalesTheConsonantHiss() {
        // Zero carrier: whatever comes out is the noise path alone.
        val hush = Vocoder()
        hush.configure(0, 1f, 31, 2f, 25f, noiseLevel = 0)
        repeat(4) { hush.analyze(sine(1000f, 0.4f, 1024)) }
        val quiet = FloatArray(512)
        hush.process(quiet)
        assertEquals(0f, rms(quiet), 0f)

        val loud = Vocoder()
        loud.configure(0, 1f, 31, 2f, 25f, noiseLevel = 100)
        repeat(4) { loud.analyze(sine(1000f, 0.4f, 1024)) }
        val hiss = FloatArray(512)
        loud.process(hiss)
        assertTrue("noise must be audible at 100%, rms=${rms(hiss)}", rms(hiss) > 0.01f)
    }

    @Test
    fun noiseFloorLearnsTheRoomAndGatesItOut() {
        val v = Vocoder()
        // Gate at the floor of its range: only the learned room level can close it.
        v.configure(formantSemitones = 0, q = 1f, gateMidi = 0, attackMs = 2f, releaseMs = 25f)
        val room = sine(1000f, 0.05f, 1024) // rms ≈ 0.035 — far above the bare gate
        repeat(4) { v.analyze(room) }
        assertTrue("nothing learned yet — the room opens the gate", v.gateOpen)
        repeat(2400) { v.analyze(room) } // ~55 s of steady room noise
        assertFalse("floor learns the room and closes the gate", v.gateOpen)
        assertTrue("floor sits near the noise level, floor=${v.noiseFloorCopy()}", v.noiseFloorCopy() > 0.03f)
        // A real voice still punches through the learned floor.
        repeat(4) { v.analyze(sine(1000f, 0.4f, 1024)) }
        assertTrue(v.gateOpen)
    }
}
