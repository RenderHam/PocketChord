package com.renderham.pocketchord.theory

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlashInvertTest {

    @Test
    fun sixth_quality_intervals() {
        // C6 = C E G A → pcs 0,4,7,9
        val midis = ChordTheory.chordMidis(0, 1, Quality.SIXTH)
        assertArrayEquals(intArrayOf(0, 4, 7, 9), midis.map { it % 12 }.toIntArray())
        assertEquals(4, midis.size)
    }

    @Test
    fun invert_rootPositionUnchanged() {
        val m = intArrayOf(60, 64, 67)
        assertArrayEquals(m, ChordTheory.invert(m, 0))
    }

    @Test
    fun invert_firstMovesLowestUpOctave() {
        val out = ChordTheory.invert(intArrayOf(60, 64, 67), 1)
        assertArrayEquals(intArrayOf(64, 67, 72), out)
    }

    @Test
    fun invert_secondMovesTwo() {
        val out = ChordTheory.invert(intArrayOf(60, 64, 67), 2)
        assertArrayEquals(intArrayOf(67, 72, 76), out)
    }

    @Test
    fun invert_wrapsWithinChordSize() {
        val m = intArrayOf(60, 64, 67)
        // 3.mod(3)=0 → root
        assertArrayEquals(m, ChordTheory.invert(m, 3))
    }

    @Test
    fun chordMidis_appliesInversion() {
        val root = ChordTheory.chordMidis(0, 1, Quality.MAJOR, inversion = 0)
        val first = ChordTheory.chordMidis(0, 1, Quality.MAJOR, inversion = 1)
        assertEquals(root[0] + 12, first.last())
        assertEquals(root[1], first[0])
    }

    @Test
    fun slash_bassIsRootOfFirstDegree_lowerThanUpper() {
        // C: hold 1 (C) then 3 (Em) → Em/C
        val midis = ChordTheory.slashMidis(0, bassDegree = 1, upperDegree = 3, Quality.DEFAULT)
        assertEquals(0, midis.first() % 12) // bass is C
        assertTrue(midis.first() < 48) // below C3
        // upper still contains E G B
        val pcs = midis.map { it % 12 }.toSet()
        assertTrue(pcs.containsAll(listOf(0, 4, 7, 11))) // C + E G B
    }

    @Test
    fun slash_bassBelowUpperChordAlways() {
        for (a in 1..7) {
            for (b in 1..7) {
                val m = ChordTheory.slashMidis(0, a, b, Quality.DEFAULT)
                assertTrue("a=$a b=$b", m.first() < m.last())
                assertTrue(m.size in 3..5)
            }
        }
    }

    @Test
    fun inversionNames() {
        assertEquals("R", ChordTheory.inversionName(0))
        assertEquals("1st", ChordTheory.inversionName(1))
        assertEquals("3rd", ChordTheory.inversionName(3))
        assertEquals("R", ChordTheory.inversionName(4))
    }
}
