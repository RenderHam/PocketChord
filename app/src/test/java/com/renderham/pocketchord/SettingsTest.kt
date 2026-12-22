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
        assertEquals(100, s.noiseLevel) // manual: Noise Level "starts high"
        assertEquals(false, s.midiIn) // manual: MIDI In gate defaults OFF
        assertEquals(false, s.stereo) // manual: Stereo OFF (mono) by default
        assertEquals(false, s.outLine)
    }

    @Test
    fun wheelPositionRoundTripsTheAdsrRange() {
        assertEquals(0f, wheelTFromMs(WHEEL_MIN_MS), 1e-6f)
        assertEquals(1f, wheelTFromMs(WHEEL_MAX_MS), 1e-6f)
        assertEquals(100f, msFromWheelT(wheelTFromMs(100f)), 0.5f)
        assertEquals(5f, msFromWheelT(wheelTFromMs(5f)), 0.05f)
        assertEquals(0.1f, msFromWheelT(0f), 0f) // sub-10 ms rounds to 0.1 ms steps
        assertEquals(5000f, msFromWheelT(1f), 0f)
    }

    @Test
    fun wheelAngleSweeps270DegreesFromTopLeft() {
        assertEquals(0f, wheelTFromAngle(-135f), 0f)
        assertEquals(0.5f, wheelTFromAngle(0f), 1e-6f) // top = middle of the sweep
        assertEquals(1f, wheelTFromAngle(135f), 0f)
        assertEquals(1f, wheelTFromAngle(180f), 0f) // bottom gap clamps to the ends
        assertEquals(0f, wheelTFromAngle(-180f), 0f)
    }
}
