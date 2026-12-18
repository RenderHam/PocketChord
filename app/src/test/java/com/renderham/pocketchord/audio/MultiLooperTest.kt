package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiLooperTest {
    // 1 kHz sample rate → 1000 samples = 1 s; bpm 120 → bar = 2000 samples.
    private val looper = MultiLooper(1000)

    private fun fill(v: Float, n: Int) = FloatArray(n) { v }

    @Test
    fun ceilToBarRoundsUpToBarMultiples() {
        assertEquals(0L, MultiLooper.ceilToBar(0, 2000))
        assertEquals(2000L, MultiLooper.ceilToBar(1, 2000))
        assertEquals(2000L, MultiLooper.ceilToBar(2000, 2000))
        assertEquals(4000L, MultiLooper.ceilToBar(2001, 2000))
    }

    @Test
    fun floorModWrapsNegativeAndPositive() {
        assertEquals(6, MultiLooper.floorMod(-1, 7))
        assertEquals(0, MultiLooper.floorMod(7, 7))
        assertEquals(1999L, MultiLooper.floorMod(-1L, 2000L))
    }

    @Test
    fun freshLooperIsIdle() {
        assertFalse(looper.clockRunning)
        assertEquals(0L, looper.sessionLengthSamples)
        looper.process(500, FloatArray(10))
        assertEquals(0L, looper.uiPositionSamples)
    }

    @Test
    fun transportCyclesStates() {
        looper.transport(120)
        looper.process(0, FloatArray(10))
        assertEquals(TrackState.RECORDING, looper.tracks[0].state)
        assertTrue(looper.clockRunning)

        // Close after 1 s → quantized up to 1 bar (2000), playing.
        looper.transport(120)
        looper.process(1000, FloatArray(10))
        assertEquals(TrackState.PLAYING, looper.tracks[0].state)
        assertEquals(2000L, looper.sessionLengthSamples)

        looper.transport(120)
        looper.process(3000, FloatArray(10))
        assertEquals(TrackState.OVERDUBBING, looper.tracks[0].state)

        looper.transport(120)
        looper.process(5000, FloatArray(10))
        assertEquals(TrackState.PLAYING, looper.tracks[0].state)
    }

    @Test
    fun transportOnMetIsNoOp() {
        looper.selectTrack(looper.trackCount) // MET selected
        looper.transport(120)
        looper.process(0, FloatArray(10))
        for (t in looper.tracks) assertEquals(TrackState.EMPTY, t.state)
        assertFalse(looper.clockRunning)
        assertEquals(0L, looper.sessionLengthSamples)
    }

    @Test
    fun firstTakePadsToBar() {
        looper.transport(120)
        looper.process(0, fill(0.5f, 1000)) // 1 s of material
        looper.transport(120)
        looper.process(1000, FloatArray(10))
        assertEquals(2000L, looper.sessionLengthSamples)
        val buf = looper.tracks[0].buffer
        assertEquals(2000, buf.size)
        assertEquals(0.5f, buf[999], 1e-6f)
        assertEquals(0f, buf[1000], 1e-6f) // padded silence
    }

    @Test
    fun instantDoubleTapYieldsNoSession() {
        looper.transport(120)
        looper.process(0, FloatArray(10))
        looper.transport(120)
        looper.process(0, FloatArray(10))
        assertEquals(TrackState.EMPTY, looper.tracks[0].state)
        assertEquals(0L, looper.sessionLengthSamples)
        assertFalse(looper.clockRunning)
    }

    @Test
    fun playbackRepeatsRecordedAudio() {
        looper.transport(120)
        looper.process(0, fill(0.5f, 500))
        looper.transport(120)
        looper.process(500, FloatArray(500)) // close → 1 bar
        // Loop restarts at totalSamples 2000 (origin 0, len 2000).
        val out = FloatArray(500)
        looper.process(2000, out)
        assertTrue(out.all { it == 0.5f })
        // Second half of the bar is padded silence.
        val tail = FloatArray(500)
        looper.process(2500, tail)
        assertTrue(tail.all { it == 0f })
    }

    @Test
    fun overdubMixesIntoExistingBuffer() {
        looper.transport(120)
        looper.process(0, fill(0.5f, 500))
        looper.transport(120)
        looper.process(500, FloatArray(10)) // playing, len 2000
        looper.transport(120)
        looper.process(1000, FloatArray(10)) // overdub
        assertEquals(TrackState.OVERDUBBING, looper.tracks[0].state)
        looper.process(2000, fill(0.25f, 100)) // pos 0 → sum into first 100
        assertEquals(0.75f, looper.tracks[0].buffer[0], 1e-6f)
        assertEquals(0.5f, looper.tracks[0].buffer[100], 1e-6f)
    }

    @Test
    fun muteSilencesPlayback() {
        looper.transport(120)
        looper.process(0, fill(0.5f, 500))
        looper.transport(120)
        looper.process(500, FloatArray(10))
        looper.toggleMute(0)
        val out = FloatArray(500)
        looper.process(2000, out)
        assertTrue(out.all { it == 0f })
        looper.toggleMute(0)
        val back = FloatArray(500)
        looper.process(4000, back)
        assertTrue(back.all { it == 0.5f })
    }

    @Test
    fun metronomeTogglesViaTrackCountIndex() {
        assertFalse(looper.metronomeMuted)
        looper.toggleMute(looper.trackCount)
        assertTrue(looper.metronomeMuted)
        looper.toggleMute(looper.trackCount)
        assertFalse(looper.metronomeMuted)
    }

    @Test
    fun newLayerRecordsIntoExistingSession() {
        // Take 1 on track 0.
        looper.transport(120)
        looper.process(0, fill(0.5f, 500))
        looper.transport(120)
        looper.process(500, FloatArray(10)) // len 2000, track 0 playing
        // Track 1 joins the session.
        looper.selectTrack(1)
        looper.transport(120)
        looper.process(1000, FloatArray(10))
        assertEquals(TrackState.RECORDING, looper.tracks[1].state)
        assertEquals(2000, looper.tracks[1].buffer.size)
        looper.process(1500, fill(1f, 100)) // writes at pos 1500
        assertEquals(1f, looper.tracks[1].buffer[1500], 0f)
        looper.transport(120)
        looper.process(2000, FloatArray(10)) // close layer → playing
        assertEquals(TrackState.PLAYING, looper.tracks[1].state)
        // Both layers mix at loop pos 0.
        val out = FloatArray(100)
        looper.process(2000, out)
        assertEquals(0.5f, out[0], 1e-6f)
    }

    @Test
    fun recordWrapsAtLoopEnd() {
        looper.transport(120)
        looper.process(0, fill(0.5f, 500))
        looper.transport(120)
        looper.process(500, FloatArray(10)) // len 2000
        looper.selectTrack(1)
        looper.transport(120)
        looper.process(1000, FloatArray(10))
        looper.process(3950, fill(1f, 100)) // pos 1950 → wraps past 2000
        assertEquals(1f, looper.tracks[1].buffer[1999], 0f)
        assertEquals(1f, looper.tracks[1].buffer[49], 0f)
        assertEquals(0f, looper.tracks[1].buffer[50], 0f)
    }

    @Test
    fun clearSelectedResetsTrackAndSession() {
        looper.transport(120)
        looper.process(0, fill(0.5f, 500))
        looper.transport(120)
        looper.process(500, FloatArray(10))
        assertEquals(2000L, looper.sessionLengthSamples)
        looper.clearSelected() // track 0 is selected → last track gone → session reset
        assertEquals(TrackState.EMPTY, looper.tracks[0].state)
        assertEquals(0L, looper.sessionLengthSamples)
        assertFalse(looper.clockRunning)
    }

    @Test
    fun clearMetWipesWholeSession() {
        looper.transport(120)
        looper.process(0, fill(0.5f, 500))
        looper.transport(120)
        looper.process(500, FloatArray(10))
        looper.selectTrack(1)
        looper.transport(120)
        looper.process(1000, FloatArray(10)) // second layer recording
        looper.selectTrack(looper.trackCount) // MET
        looper.clearSelected()
        assertTrue(looper.tracks.all { it.state == TrackState.EMPTY })
        assertEquals(0L, looper.sessionLengthSamples)
    }

    @Test
    fun clearDuringFirstTakeAborts() {
        looper.transport(120)
        looper.process(0, fill(0.5f, 100))
        looper.clearSelected()
        assertEquals(TrackState.EMPTY, looper.tracks[0].state)
        assertEquals(0, looper.tracks[0].buffer.size)
        assertEquals(0L, looper.sessionLengthSamples)
        // A fresh take starts cleanly afterwards.
        looper.transport(120)
        looper.process(2000, FloatArray(10))
        assertEquals(TrackState.RECORDING, looper.tracks[0].state)
    }

    @Test
    fun selectCyclesTracksAndMetro() {
        assertEquals(0, looper.selectedTrack)
        looper.select(1)
        assertEquals(1, looper.selectedTrack)
        looper.selectTrack(5)
        looper.select(1)
        assertEquals(6, looper.selectedTrack) // metronome
        looper.select(1)
        assertEquals(0, looper.selectedTrack)
        looper.select(-1)
        assertEquals(6, looper.selectedTrack)
        looper.selectTrack(99)
        assertEquals(6, looper.selectedTrack)
    }

    @Test
    fun positionFollowsSampleClock() {
        looper.transport(120)
        looper.process(0, fill(0.5f, 500))
        looper.transport(120)
        looper.process(500, FloatArray(10)) // len 2000, origin 0
        looper.process(750, FloatArray(10))
        assertEquals(750L, looper.uiPositionSamples)
        looper.process(2100, FloatArray(10))
        assertEquals(100L, looper.uiPositionSamples) // wrapped
    }
}
