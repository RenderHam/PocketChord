package com.renderham.pocketchord.theory

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepSequencerTest {
    @Test
    fun writePatternFillsAllSteps() {
        val seq = StepSequencer(length = 8)
        val pattern = intArrayOf(1, 2, 0, 3, 4, 0, 5, 6)
        assertTrue(seq.writePattern(pattern))
        assertArrayEquals(pattern, seq.steps)
        assertEquals("12·34·56", seq.patternLabel())
        assertEquals(6, seq.filledSteps())
    }

    @Test
    fun writePatternRejectsWrongLength() {
        val seq = StepSequencer(length = 8)
        assertFalse(seq.writePattern(intArrayOf(1, 2, 3)))
        assertTrue(seq.steps.all { it == 0 })
    }

    @Test
    fun writePatternRejectsBadDegrees() {
        val seq = StepSequencer(length = 8)
        assertFalse(seq.writePattern(intArrayOf(1, 2, 3, 4, 5, 6, 7, 8)))
        assertFalse(seq.writePattern(intArrayOf(-1, 0, 0, 0, 0, 0, 0, 0)))
    }

    @Test
    fun writePatternNoopWhilePlaying() {
        val seq = StepSequencer(length = 8)
        assertTrue(seq.write(3))
        assertTrue(seq.togglePlay())
        assertFalse(seq.writePattern(IntArray(8) { 1 }))
        assertEquals("3·······", seq.patternLabel())
    }

    @Test
    fun writePatternResetsWriteCursor() {
        val seq = StepSequencer(length = 8)
        assertTrue(seq.write(1))
        assertTrue(seq.write(2))
        assertTrue(seq.writePattern(IntArray(8) { 5 }))
        assertEquals(0, seq.writePos)
        assertTrue(seq.write(7))
        assertEquals(7, seq.steps[0])
        assertEquals(1, seq.writePos)
    }
}
