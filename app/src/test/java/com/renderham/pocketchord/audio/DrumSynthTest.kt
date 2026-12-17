package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrumSynthTest {
    private val sr = 44_100

    @Test
    fun allVoicesRenderNonSilentFiniteBuffers() {
        for (voice in DrumVoice.entries) {
            for (kit in DrumKit.entries) {
                val buf = DrumSynth.renderHit(voice, kit, sr)
                assertTrue("$voice/$kit empty", buf.isNotEmpty())
                val peak = buf.maxOf { kotlin.math.abs(it) }
                assertTrue("$voice/$kit silent peak=$peak", peak > 0.05f)
                assertTrue("$voice/$kit not finite", buf.all { it.isFinite() })
                assertTrue("$voice/$kit clipped", peak <= 1f)
            }
        }
    }

    @Test
    fun kickIsLowFrequency() {
        // Zero crossings in first 50 ms should be few for a low sine
        val buf = DrumSynth.renderHit(DrumVoice.KICK, DrumKit.CLASSIC, sr)
        val window = buf.copyOfRange(0, sr / 20)
        var crossings = 0
        for (i in 1 until window.size) {
            if ((window[i - 1] < 0) != (window[i] < 0)) crossings++
        }
        assertTrue("too many crossings=$crossings", crossings < 30)
    }

    @Test
    fun differentKitsDiffer() {
        val a = DrumSynth.renderHit(DrumVoice.KICK, DrumKit.CLASSIC, sr)
        val b = DrumSynth.renderHit(DrumVoice.KICK, DrumKit.ELECTRO, sr)
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun voiceForDegreeMapsHardwareOrder() {
        assertEquals(DrumVoice.KICK, DrumSynth.voiceForDegree(1))
        assertEquals(DrumVoice.SNARE, DrumSynth.voiceForDegree(2))
        assertEquals(DrumVoice.HAT_CH, DrumSynth.voiceForDegree(3))
        assertEquals(DrumVoice.HAT_OH, DrumSynth.voiceForDegree(4))
        assertEquals(DrumVoice.CLAP, DrumSynth.voiceForDegree(5))
        assertEquals(DrumVoice.TOM, DrumSynth.voiceForDegree(6))
        assertEquals(DrumVoice.PERC, DrumSynth.voiceForDegree(7))
    }

    @Test
    fun mixIntoAddsEnergyAndFinishes() {
        val drums = DrumSynth(sr)
        drums.trigger(DrumVoice.KICK, DrumKit.CLASSIC)
        assertEquals(1, drums.activeCount())

        val buf = FloatArray(sr / 10)
        drums.mixInto(buf)
        assertTrue(buf.any { kotlin.math.abs(it) > 0.01f })

        // Drain: kick is 0.35s, keep mixing until done
        repeat(20) { drums.mixInto(FloatArray(sr / 10)) }
        assertEquals(0, drums.activeCount())
    }

    @Test
    fun polyphonyIsCapped() {
        val drums = DrumSynth(sr)
        repeat(20) { drums.trigger(DrumVoice.SNARE, DrumKit.CLASSIC) }
        assertTrue(drums.activeCount() <= 8)
    }

    @Test
    fun resetClearsActive() {
        val drums = DrumSynth(sr)
        drums.trigger(DrumVoice.CLAP, DrumKit.ROOM)
        drums.reset()
        assertEquals(0, drums.activeCount())
    }
}
