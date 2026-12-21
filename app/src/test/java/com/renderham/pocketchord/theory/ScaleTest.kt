package com.renderham.pocketchord.theory

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScaleTest {

    @Test
    fun degreeRoot_minorInC() {
        // C natural minor: C D Eb F G Ab Bb
        val expected = intArrayOf(0, 2, 3, 5, 7, 8, 10)
        for (d in 1..7) {
            assertEquals(expected[d - 1], ChordTheory.degreeRoot(0, d, Scale.MINOR))
        }
    }

    @Test
    fun degreeRoot_dorianInD() {
        // D dorian: D E F G A B C → pcs 2,4,5,7,9,11,0
        val expected = intArrayOf(2, 4, 5, 7, 9, 11, 0)
        for (d in 1..7) {
            assertEquals(expected[d - 1], ChordTheory.degreeRoot(2, d, Scale.DORIAN))
        }
    }

    @Test
    fun minorDiatonicTriadsInC() {
        fun pcs(d: Int) = ChordTheory.chordMidis(0, d, Quality.DEFAULT, scale = Scale.MINOR)
            .map { it % 12 }.toIntArray()
        assertArrayEquals(intArrayOf(0, 3, 7), pcs(1)) // Cm
        assertArrayEquals(intArrayOf(2, 5, 8), pcs(2)) // D°
        assertArrayEquals(intArrayOf(3, 7, 10), pcs(3)) // Eb
        assertArrayEquals(intArrayOf(5, 8, 0), pcs(4)) // Fm
        assertArrayEquals(intArrayOf(7, 10, 2), pcs(5)) // Gm
        assertArrayEquals(intArrayOf(8, 0, 3), pcs(6)) // Ab
        assertArrayEquals(intArrayOf(10, 2, 5), pcs(7)) // Bb
    }

    @Test
    fun mixolydian_degreeVIsMajor() {
        // G mixolydian degree 7 = F major triad pcs 5,9,0
        val pcs = ChordTheory.chordMidis(7, 7, Quality.DEFAULT, scale = Scale.MIXOLYDIAN)
            .map { it % 12 }.toIntArray()
        assertArrayEquals(intArrayOf(5, 9, 0), pcs)
    }

    @Test
    fun harmonicMinor_dominantV() {
        // C harmonic minor degree 5 = G major (raised leading tone)
        val pcs = ChordTheory.chordMidis(0, 5, Quality.DEFAULT, scale = Scale.HARMONIC_MINOR)
            .map { it % 12 }.toIntArray()
        assertArrayEquals(intArrayOf(7, 11, 2), pcs)
    }

    @Test
    fun lydian_degreeIVisDim() {
        // C lydian degree 4 = F#° (F# A C)
        val pcs = ChordTheory.chordMidis(0, 4, Quality.DEFAULT, scale = Scale.LYDIAN)
            .map { it % 12 }.toIntArray()
        assertArrayEquals(intArrayOf(6, 9, 0), pcs)
    }

    @Test
    fun locrian_degreeIisDim() {
        val triad = ChordTheory.diatonicTriad(Scale.LOCRIAN, 1)
        assertArrayEquals(intArrayOf(0, 3, 6), triad)
    }

    @Test
    fun allScales_allDegrees_allKeys_valid() {
        for (scale in Scale.entries) {
            for (key in 0..11) {
                for (d in 1..7) {
                    val root = ChordTheory.degreeRoot(key, d, scale)
                    assertTrue(root in 0..11)
                    val midis = ChordTheory.chordMidis(key, d, Quality.DEFAULT, scale = scale)
                    assertEquals(3, midis.size)
                    for (i in 1 until midis.size) {
                        assertTrue(midis[i] > midis[i - 1])
                    }
                }
            }
        }
    }

    @Test
    fun slash_usesScaleRoots() {
        // C minor: hold 1 (C) then 3 (Eb) → Eb/C
        val midis = ChordTheory.slashMidis(
            0, bassDegree = 1, upperDegree = 3,
            Quality.DEFAULT, scale = Scale.MINOR,
        )
        assertEquals(0, midis.first() % 12)
        val pcs = midis.map { it % 12 }.toSet()
        assertTrue(pcs.containsAll(listOf(0, 3, 7, 10)))
    }

    @Test
    fun scaleLabels() {
        assertEquals("Maj", Scale.MAJOR.label)
        assertEquals("Min", Scale.MINOR.label)
        assertEquals("Dor", Scale.DORIAN.label)
        assertEquals("Mix", Scale.MIXOLYDIAN.label)
        assertEquals("Harm", Scale.HARMONIC_MINOR.label)
        assertEquals("Mel", Scale.MELODIC_MINOR.label)
        assertEquals("Phr", Scale.PHRYGIAN.label)
        assertEquals("Lyd", Scale.LYDIAN.label)
        assertEquals("Loc", Scale.LOCRIAN.label)
        assertEquals("MPent", Scale.MAJOR_PENTATONIC.label)
        assertEquals("mPent", Scale.MINOR_PENTATONIC.label)
        assertEquals("Blues", Scale.BLUES.label)
    }

    @Test
    fun pentatonicDegrees_wrapCyclically() {
        // C major pentatonic: C D E G A — degrees 6/7 duplicate 1/2 (same pcs).
        val pcs = (1..7).map { ChordTheory.degreeRoot(0, it, Scale.MAJOR_PENTATONIC) }
        assertArrayEquals(intArrayOf(0, 2, 4, 7, 9, 0, 2), pcs.toIntArray())
        // Wrap uses the next octave offset: degree 6 root pc still matches degree 1.
        assertEquals(ChordTheory.scaleNoteOffset(Scale.MAJOR_PENTATONIC, 1) + 12,
            ChordTheory.scaleNoteOffset(Scale.MAJOR_PENTATONIC, 6))
    }

    @Test
    fun minorPentatonic_triadsStackInScaleSpace() {
        // Diatonic stacking skips one scale note: degree 1 → C F Bb (quartal in pentatonic).
        val d1 = ChordTheory.chordMidis(0, 1, Quality.DEFAULT, scale = Scale.MINOR_PENTATONIC)
            .map { it % 12 }.toIntArray()
        assertArrayEquals(intArrayOf(0, 5, 10), d1)
        // Degree 2 (Eb): Eb → G → C = Cm in first inversion.
        val d2 = ChordTheory.chordMidis(0, 2, Quality.DEFAULT, scale = Scale.MINOR_PENTATONIC)
            .map { it % 12 }.toIntArray()
        assertArrayEquals(intArrayOf(3, 7, 0), d2)
    }

    @Test
    fun bluesDegreeSeven_duplicatesDegreeOne() {
        // Blues has 6 notes: degree 7 wraps onto degree 1's pc.
        assertEquals(
            ChordTheory.degreeRoot(0, 1, Scale.BLUES),
            ChordTheory.degreeRoot(0, 7, Scale.BLUES),
        )
    }

    @Test
    fun explicitQuality_overridesShortScaleTriad() {
        // Forced MAJOR on pentatonic degree 1 still yields a plain C major triad.
        val pcs = ChordTheory.chordMidis(0, 1, Quality.MAJOR, scale = Scale.MAJOR_PENTATONIC)
            .map { it % 12 }.toIntArray()
        assertArrayEquals(intArrayOf(0, 4, 7), pcs)
    }

    @Test
    fun newScales_keepSevenNoteBehaviorUnchanged() {
        // Regression: 7-note scales must behave exactly as before the cyclic wrap.
        for (scale in Scale.entries.filter { it.intervals.size == 7 }) {
            for (d in 1..7) {
                assertEquals(scale.intervals[d - 1], ChordTheory.scaleNoteOffset(scale, d))
                assertEquals((scale.intervals[d - 1] + 12) % 12,
                    ChordTheory.scaleNoteOffset(scale, d) % 12)
            }
        }
    }
}
