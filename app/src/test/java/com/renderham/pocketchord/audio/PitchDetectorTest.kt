package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class PitchDetectorTest {
    private val sr = 44_100

    private fun sine(freq: Float, seconds: Float = 0.5f, amp: Float = 0.5f) =
        FloatArray((seconds * sr).toInt()) { i -> (amp * sin(2.0 * PI * freq * i / sr)).toFloat() }

    @Test
    fun detectsSine440() {
        val f0 = PitchDetector.detect(sine(440f), sr)
        assertNotNull("expected a pitch", f0)
        assertTrue("f0=$f0", abs(f0!! - 440f) < 9f)
    }

    @Test
    fun detectsSine220() {
        val f0 = PitchDetector.detect(sine(220f), sr)
        assertNotNull(f0)
        assertTrue("f0=$f0", abs(f0!! - 220f) < 5f)
    }

    @Test
    fun silenceReturnsNull() {
        assertNull(PitchDetector.detect(FloatArray(8192), sr))
    }

    @Test
    fun noiseReturnsNull() {
        val rnd = java.util.Random(7)
        val noise = FloatArray(8192) { (rnd.nextFloat() * 2f - 1f) * 0.3f }
        assertNull(PitchDetector.detect(noise, sr))
    }

    @Test
    fun tooShortBufferReturnsNull() {
        assertNull(PitchDetector.detect(FloatArray(4), sr))
    }
}
