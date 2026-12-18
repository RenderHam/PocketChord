package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class PitchDetectorTest {
    private fun sine(freq: Float, amp: Float = 0.5f, n: Int = 4096, sampleRate: Int = 44_100) =
        FloatArray(n) { i -> (amp * sin(2.0 * PI * freq * i / sampleRate)).toFloat() }

    private fun assertFreq(expected: Float, actual: Float) {
        assertTrue("expected $expected got $actual", abs(actual - expected) / expected < 0.01f)
    }

    @Test
    fun a440Detected() = assertFreq(440f, PitchDetector.detect(sine(440f), 44_100))

    @Test
    fun lowE82Detected() = assertFreq(82.41f, PitchDetector.detect(sine(82.41f), 44_100))

    @Test
    fun highC1047Detected() = assertFreq(1046.5f, PitchDetector.detect(sine(1046.5f), 44_100))

    @Test
    fun silenceIsZero() {
        assertEquals(0f, PitchDetector.detect(FloatArray(4096), 44_100), 0f)
    }

    @Test
    fun quietSignalIsZero() {
        assertEquals(0f, PitchDetector.detect(sine(440f, amp = 0.001f), 44_100), 0f)
    }

    @Test
    fun noiseIsZero() {
        val rnd = Random(42)
        val noise = FloatArray(4096) { (rnd.nextFloat() * 2f - 1f) * 0.5f }
        assertEquals(0f, PitchDetector.detect(noise, 44_100), 0f)
    }

    @Test
    fun readingMapsNoteAndCents() {
        val a4 = PitchDetector.reading(440f)!!
        assertEquals("A4", a4.note)
        assertTrue(abs(a4.cents) < 0.5f)
        assertEquals("A#4", PitchDetector.reading(466.16f)!!.note)
        assertEquals("C4", PitchDetector.reading(261.63f)!!.note)
        assertEquals("E2", PitchDetector.reading(82.41f)!!.note)
    }

    @Test
    fun readingShowsCentsOffset() {
        // 2% sharp of A4 ≈ +34 cents
        val r = PitchDetector.reading(448.8f)!!
        assertEquals("A4", r.note)
        assertTrue("cents=${r.cents}", r.cents > 30f && r.cents < 40f)
    }

    @Test
    fun readingRejectsZero() {
        assertEquals(null, PitchDetector.reading(0f))
    }
}
