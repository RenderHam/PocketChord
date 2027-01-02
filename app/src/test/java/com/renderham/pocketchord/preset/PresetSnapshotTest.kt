package com.renderham.pocketchord.preset

import com.renderham.pocketchord.audio.Preset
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
        glide = "MEDIUM",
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

    @Test
    fun decodeAcceptsLegacyBooleanGlide() {
        // Old snapshots stored a boolean in field 7 — decode keeps it verbatim;
        // GlideLevel.fromStored maps "true"/"false" at apply time.
        val parts = sample.encode().split("|").toMutableList()
        parts[7] = "true"
        val decoded = PresetSnapshot.decode(parts.joinToString("|"))
        assertEquals("true", decoded?.glide)
    }

    @Test
    fun decodeAcceptsLegacySlotWithoutGrid() {
        // Slots saved before Phase 41 have 17 fields and fall back to all-gate.
        val legacy = sample.encode().split("|").take(17).joinToString("|")
        val decoded = PresetSnapshot.decode(legacy)!!
        assertEquals("1,1,1,1,1,1,1,1,1,1,1,1,1,1,1,1", decoded.arpGrid)
    }

    @Test
    fun legacySampleIndexRemapsToCurrentSampleSound() {
        // Pre-Phase-42 slots stored 6 for the Sample sentinel; WURLI/PIANO now
        // occupy 6/7, so legacy slots remap to the current sample index.
        val parts = sample.encode().split("|").take(18).toMutableList()
        parts[4] = "6"
        val decoded = PresetSnapshot.decode(parts.joinToString("|"))!!
        assertEquals(Preset.FACTORY.size, decoded.preset)
    }

    @Test
    fun rev2SlotKeepsFmPresetIndex() {
        // Phase 42+ slots store WURLI/PIANO (6/7) verbatim — no remap.
        val parts = sample.encode().split("|").toMutableList()
        parts[4] = "6"
        parts[parts.lastIndex] = PresetSnapshot.REV_CURRENT.toString()
        val decoded = PresetSnapshot.decode(parts.joinToString("|"))!!
        assertEquals(6, decoded.preset)
    }
}
