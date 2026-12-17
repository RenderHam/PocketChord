package com.renderham.pocketchord.theory

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VoiceLeadTest {
    @Test
    fun emptyPreviousReturnsCandidate() {
        val c = intArrayOf(60, 64, 67)
        assertContentEquals(c, VoiceLead.choose(c, IntArray(0)))
    }

    @Test
    fun prefersInversionClosestToPrevious() {
        // Previous: C major near C4. New candidate: G major root at G3 (far).
        val previous = intArrayOf(60, 64, 67)
        val gMajor = intArrayOf(55, 59, 62)
        val chosen = VoiceLead.choose(gMajor, previous)
        // Inversion that puts notes nearer C4 should win over root position
        assertTrue(VoiceLead.movement(previous, chosen) <= VoiceLead.movement(previous, gMajor))
        assertEquals(gMajor.size, chosen.size)
    }

    @Test
    fun movementIsNearestNoteDistance() {
        assertEquals(0, VoiceLead.movement(intArrayOf(60, 64), intArrayOf(60, 64)))
        assertEquals(1, VoiceLead.movement(intArrayOf(61), intArrayOf(60)))
        // each from-note measured to nearest to-note
        assertEquals(2, VoiceLead.movement(intArrayOf(60, 72), intArrayOf(62)))
    }

    @Test
    fun sameNotesZeroMovement() {
        val n = intArrayOf(48, 52, 55)
        assertContentEquals(n, VoiceLead.choose(n, n))
    }
}
