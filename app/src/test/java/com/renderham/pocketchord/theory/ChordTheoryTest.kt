package com.renderham.pocketchord.theory

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChordTheoryTest {

    @Test
    fun degreeRoot_majorScaleInC() {
        val expected = intArrayOf(0, 2, 4, 5, 7, 9, 11) // C D E F G A B
        for (d in 1..7) {
            assertEquals(expected[d - 1], ChordTheory.degreeRoot(0, d))
        }
    }

    @Test
    fun degreeRoot_wrapsAllKeys() {
        for (key in 0..11) {
            for (d in 1..7) {
                val pc = ChordTheory.degreeRoot(key, d)
                assertTrue("key=$key d=$d pc=$pc", pc in 0..11)
            }
        }
    }

    @Test
    fun defaultQuality_diatonicTriadsInC() {
        // I IV V major; ii iii vi minor; vii dim
        fun pcs(d: Int) = ChordTheory.chordMidis(0, d, Quality.DEFAULT)
            .map { it % 12 }.toIntArray()
        assertArrayEquals(intArrayOf(0, 4, 7), pcs(1))    // C
        assertArrayEquals(intArrayOf(2, 5, 9), pcs(2))    // Dm
        assertArrayEquals(intArrayOf(4, 7, 11), pcs(3))   // Em
        assertArrayEquals(intArrayOf(5, 9, 0), pcs(4))    // F
        assertArrayEquals(intArrayOf(7, 11, 2), pcs(5))   // G
        assertArrayEquals(intArrayOf(9, 0, 4), pcs(6))    // Am
        assertArrayEquals(intArrayOf(11, 2, 5), pcs(7))   // Bdim
    }

    @Test
    fun everyDegreeEveryQualityEveryKey_validAndAscending() {
        for (key in 0..12) {
            val k = key % 12
            for (d in 1..7) {
                for (q in Quality.entries) {
                    val midis = ChordTheory.chordMidis(k, d, q)
                    assertTrue(midis.isNotEmpty())
                    for (i in 1 until midis.size) {
                        assertTrue(
                            "not ascending: ${midis.toList()}",
                            midis[i] > midis[i - 1],
                        )
                    }
                    for (m in midis) {
                        assertTrue(m in 36..96)
                        val freq = ChordTheory.midiToFreq(m)
                        assertTrue(freq in 20f..4000f)
                    }
                }
            }
        }
    }

    @Test
    fun chordSize_matchesQuality() {
        assertEquals(3, ChordTheory.chordMidis(0, 1, Quality.MAJOR).size)
        assertEquals(4, ChordTheory.chordMidis(0, 1, Quality.DOM7).size)
        assertEquals(5, ChordTheory.chordMidis(0, 1, Quality.NINE).size)
    }

    @Test
    fun midiToFreq_a4Is440() {
        assertEquals(440f, ChordTheory.midiToFreq(69), 0.01f)
        assertEquals(261.63f, ChordTheory.midiToFreq(60), 0.1f) // C4
    }

    @Test
    fun keyName_cToB() {
        assertEquals("C", ChordTheory.keyName(0))
        assertEquals("F♯", ChordTheory.keyName(6))
        assertEquals("B", ChordTheory.keyName(11))
    }

    @Test
    fun fSharp_I_V_vi_IV_shapes() {
        // key F♯ = 6: I=F♯(6), V=C♯(1), vi=D♯(3), IV=B(11)
        assertEquals(6, ChordTheory.degreeRoot(6, 1))
        assertEquals(1, ChordTheory.degreeRoot(6, 5))
        assertEquals(3, ChordTheory.degreeRoot(6, 6))
        assertEquals(11, ChordTheory.degreeRoot(6, 4))
    }

    @Test
    fun freqToMidi_roundTripsEveryNote() {
        for (m in 12..108) {
            assertEquals("midi=$m", m, ChordTheory.freqToMidi(ChordTheory.midiToFreq(m)))
        }
    }

    @Test
    fun freqToMidi_knownNotesAndClamps() {
        assertEquals(69, ChordTheory.freqToMidi(440f)) // A4
        assertEquals(60, ChordTheory.freqToMidi(261.63f)) // C4
        assertEquals(81, ChordTheory.freqToMidi(880f)) // A5
        assertTrue(ChordTheory.freqToMidi(1f) >= 0)
        assertTrue(ChordTheory.freqToMidi(100_000f) <= 127)
    }
}
