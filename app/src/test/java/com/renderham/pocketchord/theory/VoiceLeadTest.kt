package com.renderham.pocketchord.theory

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceLeadTest {
    @Test
    fun emptyPreviousReturnsCandidate() {
        val c = intArrayOf(60, 64, 67)
        assertArrayEquals(c, VoiceLead.choose(c, IntArray(0)))
    }

    @Test
    fun prefersInversionClosestToPrevious() {
        val previous = intArrayOf(60, 64, 67)
        val gMajor = intArrayOf(55, 59, 62)
        val chosen = VoiceLead.choose(gMajor, previous)
        assertTrue(
            VoiceLead.movement(previous, chosen) <= VoiceLead.movement(previous, gMajor),
        )
        assertEquals(gMajor.size, chosen.size)
    }

    @Test
    fun movementIsNearestNoteDistance() {
        assertEquals(0, VoiceLead.movement(intArrayOf(60, 64), intArrayOf(60, 64)))
        assertEquals(1, VoiceLead.movement(intArrayOf(61), intArrayOf(60)))
        // 60→62 is 2, 72→62 is 10; movement sums per-note nearest hits
        assertEquals(12, VoiceLead.movement(intArrayOf(60, 72), intArrayOf(62)))
    }

    @Test
    fun sameNotesZeroMovement() {
        val n = intArrayOf(48, 52, 55)
        assertArrayEquals(n, VoiceLead.choose(n, n))
    }
}
