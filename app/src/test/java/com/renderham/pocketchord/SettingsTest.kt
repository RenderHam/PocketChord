package com.renderham.pocketchord

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTest {

    @Test
    fun glideFromStored_namesAndLegacyBooleans() {
        assertEquals(GlideLevel.OFF, GlideLevel.fromStored(null))
        assertEquals(GlideLevel.MEDIUM, GlideLevel.fromStored("true")) // legacy pref/snapshot
        assertEquals(GlideLevel.OFF, GlideLevel.fromStored("false"))
        assertEquals(GlideLevel.SHORT, GlideLevel.fromStored("SHORT"))
        assertEquals(GlideLevel.MEDIUM, GlideLevel.fromStored("MEDIUM"))
        assertEquals(GlideLevel.LONG, GlideLevel.fromStored("LONG"))
    }

    @Test
    fun glideLevelsFollowDeviceCycleAndLegacyTiming() {
        assertArrayEquals(
            arrayOf("OFF", "SHORT", "MEDIUM", "LONG"),
            GlideLevel.entries.map { it.label }.toTypedArray(),
        )
        assertEquals(0f, GlideLevel.OFF.ms, 0f)
        // Old boolean glideOn mapped to a fixed 80 ms — MEDIUM must keep that sound.
        assertEquals(80f, GlideLevel.MEDIUM.ms, 0f)
    }

    @Test
    fun bassModesFollowDeviceCycle() {
        assertArrayEquals(
            arrayOf("OFF", "ROOT", "SLASH"),
            BassMode.entries.map { it.label }.toTypedArray(),
        )
    }

    @Test
    fun voiceOptionsMatchOscMenu() {
        assertArrayEquals(intArrayOf(8, 4, 2, 1), AppSettings.VOICES.toIntArray())
        assertEquals(8, AppSettings().voice)
    }

    @Test
    fun defaultsMatchManualParameters() {
        val s = AppSettings()
        assertEquals(45, s.strumMs)
        assertEquals(null, s.envAttackMs)
        assertEquals(null, s.envReleaseMs)
        assertEquals(0, s.formantSt)
        assertEquals(1f, s.bandQ, 0f)
        assertEquals(31, s.gate)
        assertEquals(2f, s.vocAttackMs, 0f)
        assertEquals(25f, s.vocReleaseMs, 0f)
        assertEquals(false, s.outLine)
    }
}
