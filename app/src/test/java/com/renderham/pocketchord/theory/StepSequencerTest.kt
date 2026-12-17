package com.renderham.pocketchord.theory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepSequencerTest {

    @Test
    fun writeAdvancesCursorAndStoresDegree() {
        val seq = StepSequencer(8)
        assertTrue(seq.write(1))
        assertTrue(seq.write(5))
        assertEquals(1, seq.steps[0])
        assertEquals(5, seq.steps[1])
        assertEquals(2, seq.writePos)
        assertEquals(2, seq.filledSteps())
    }

    @Test
    fun writeWrapsAtLength() {
        val seq = StepSequencer(4)
        repeat(4) { assertTrue(seq.write(it + 1)) }
        assertEquals(0, seq.writePos)
        assertTrue(seq.write(7))
        assertEquals(7, seq.steps[0])
        assertEquals(1, seq.writePos)
    }

    @Test
    fun writeRejectsInvalidDegree() {
        val seq = StepSequencer(8)
        assertFalse(seq.write(8))
        assertFalse(seq.write(-1))
        assertEquals(0, seq.filledSteps())
        // 0 is a valid explicit rest
        assertTrue(seq.write(0))
        assertEquals(0, seq.filledSteps())
        assertEquals(1, seq.writePos)
    }

    @Test
    fun writeRejectedWhilePlaying() {
        val seq = StepSequencer(8)
        seq.write(3)
        assertTrue(seq.togglePlay())
        assertFalse(seq.write(4))
        assertEquals(3, seq.steps[0])
        assertEquals(0, seq.steps[1])
    }

    @Test
    fun advanceWalksPatternAndWraps() {
        val seq = StepSequencer(3)
        seq.write(1)
        seq.write(0) // rest
        seq.write(7)
        assertTrue(seq.togglePlay())
        assertEquals(1, seq.advance())
        assertEquals(0, seq.advance())
        assertEquals(7, seq.advance())
        assertEquals(1, seq.advance()) // wrapped
        assertEquals(1, seq.playPos) // after 4th advance: pos was 0 → 1
    }

    @Test
    fun advanceReturnsZeroWhenStopped() {
        val seq = StepSequencer(8)
        seq.write(2)
        assertEquals(0, seq.advance())
    }

    @Test
    fun togglePlayRewinds() {
        val seq = StepSequencer(4)
        seq.write(1)
        seq.write(2)
        assertTrue(seq.togglePlay())
        seq.advance()
        seq.advance()
        assertFalse(seq.togglePlay()) // stop
        assertTrue(seq.togglePlay()) // start again → pos 0
        assertEquals(0, seq.playPos)
        assertEquals(1, seq.advance())
    }

    @Test
    fun clearResetsEverything() {
        val seq = StepSequencer(8)
        seq.write(1)
        seq.write(2)
        assertTrue(seq.togglePlay())
        seq.clear()
        assertEquals(0, seq.filledSteps())
        assertFalse(seq.playing)
        assertEquals(0, seq.writePos)
        assertEquals(0, seq.playPos)
    }

    @Test
    fun patternLabelShowsRestsAndDegrees() {
        val seq = StepSequencer(4)
        seq.write(1)
        seq.write(3)
        assertEquals("13··", seq.patternLabel())
    }

    @Test
    fun isNotEmptyTracksFilledSteps() {
        val seq = StepSequencer(8)
        assertFalse(seq.isNotEmpty())
        seq.write(4)
        assertTrue(seq.isNotEmpty())
    }
}
