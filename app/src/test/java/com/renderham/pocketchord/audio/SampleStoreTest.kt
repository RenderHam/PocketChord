package com.renderham.pocketchord.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

class SampleStoreTest {
    private val sr = 44_100

    private fun sine(seconds: Float, amp: Float = 0.5f, freq: Float = 440f) =
        FloatArray((seconds * sr).toInt()) { i -> (amp * sin(2.0 * PI * freq * i / sr)).toFloat() }

    @Test
    fun trimCutsSilenceCapsAndNormalizes() {
        val lead = FloatArray(sr / 4) // 0.25 s silence
        val body = sine(0.5f)
        val tail = FloatArray(sr / 10)
        val raw = lead + body + tail
        val out = SampleStore.trim(raw, sr)
        assertTrue(out.isNotEmpty())
        // capped at 1 s: 0.25 silence + 0.5 sound + up to 0.25 more = ≤ 1 s
        assertTrue("size=${out.size}", out.size <= sr)
        // leading silence gone
        assertTrue(kotlin.math.abs(out[0]) > 0.01f || kotlin.math.abs(out[10]) > 0.01f)
        // peak-normalized to 0.85
        var peak = 0f
        for (v in out) peak = maxOf(peak, kotlin.math.abs(v))
        assertEquals(SampleStore.PEAK, peak, 0.05f)
    }

    @Test
    fun trimKeepsShortBlip() {
        val raw = FloatArray(sr / 2) + sine(0.15f) + FloatArray(sr / 4)
        val out = SampleStore.trim(raw, sr)
        assertTrue(out.isNotEmpty())
        assertTrue(out.size <= (0.15f * sr).toInt() + 64)
    }

    @Test
    fun trimRejectsAllSilence() {
        assertTrue(SampleStore.trim(FloatArray(sr), sr).isEmpty())
    }

    @Test
    fun trimRejectsTooShortSound() {
        // 50 ms < 120 ms minimum
        val raw = FloatArray(sr / 4) + sine(0.05f)
        assertTrue(SampleStore.trim(raw, sr).isEmpty())
    }

    @Test
    fun saveLoadRoundtrip() {
        val dir = File(System.getProperty("java.io.tmpdir"), "pc-${System.nanoTime()}").apply { mkdirs() }
        try {
            val data = sine(0.3f)
            SampleStore.save(dir, data, 440f)
            val back = SampleStore.load(dir)
            assertTrue(back != null)
            assertEquals(440f, back!!.second, 0f)
            assertArrayEquals(data, back.first, 0f)
        } finally {
            SampleStore.delete(dir)
            dir.delete()
        }
    }

    @Test
    fun loadMissingFileReturnsNull() {
        val dir = File(System.getProperty("java.io.tmpdir"), "pc-m-${System.nanoTime()}").apply { mkdirs() }
        try {
            assertNull(SampleStore.load(dir))
        } finally {
            dir.delete()
        }
    }
}
