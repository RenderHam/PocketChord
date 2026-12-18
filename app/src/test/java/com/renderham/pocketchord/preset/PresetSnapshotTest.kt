package com.renderham.pocketchord.preset

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PresetSnapshotTest {
    private val sample = PresetSnapshot(
        key = 7,
        octave = -1,
        scale = "DOR",
        inversion = 2,
        preset = 3,
        fx = "DELAY",
        env = "PLUCK",
        glide = true,
        vlead = false,
        arpRate = 120,
        arpOrder = "UPDOWN",
        repeatDiv = "E",
        bpm = 96,
        mode = "ARP",
        drumKit = "ELECTRO",
        loopGenre = "FUNK",
        seq = "1,5,0,4,6,0,3,7",
    )

    @Test
    fun roundTripPreservesEveryField() {
        assertEquals(sample, PresetSnapshot.decode(sample.encode()))
    }

    @Test
    fun decodeRejectsWrongFieldCount() {
        assertNull(PresetSnapshot.decode("1|2|3"))
        assertNull(PresetSnapshot.decode(sample.encode() + "|extra"))
    }

    @Test
    fun decodeRejectsGarbage() {
        assertNull(PresetSnapshot.decode("a|b|c|d|e|f|g|h|i|j|k|l|m|n|o|p|q"))
        assertNull(PresetSnapshot.decode(""))
    }

    @Test
    fun seqFieldMayContainCommas() {
        val decoded = PresetSnapshot.decode(sample.encode())!!
        assertEquals("1,5,0,4,6,0,3,7", decoded.seq)
    }
}
