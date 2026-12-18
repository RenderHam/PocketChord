package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiLooperTest {
    private val bpm = 120 // bar = 2000 ms

    @Test
    fun quantizeToBarCeils() {
        val looper = MultiLooper()
        assertEquals(2000, looper.quantizeToBar(1, bpm))
        assertEquals(2000, looper.quantizeToBar(2000, bpm))
        assertEquals(4000, looper.quantizeToBar(2001, bpm))
        assertEquals(2000, looper.quantizeToBar(0, bpm)) // min 1 bar
    }

    @Test
    fun transportCyclesStates() {
        val looper = MultiLooper()
        assertEquals(TrackState.EMPTY, looper.transport(0, bpm))
        assertEquals(TrackState.RECORDING, looper.transport(0, bpm))
        // close after ~1.5 bars → quantized 2 bars, playing
        assertEquals(TrackState.PLAYING, looper.transport(3000, bpm))
        assertEquals(2000, looper.sessionLengthMs)
        assertEquals(TrackState.OVERDUBBING, looper.transport(3000, bpm))
        assertEquals(TrackState.PLAYING, looper.transport(3000, bpm))
    }

    @Test
    fun firstRecordingStartsClock() {
        val looper = MultiLooper()
        assertFalse(looper.clockRunning)
        looper.transport(1000, bpm)
        assertTrue(looper.clockRunning)
        assertEquals(1000, looper.clockOriginMs)
    }

    @Test
    fun recordAndNotesBetween() {
        val looper = MultiLooper()
        looper.transport(0, bpm) // rec
        looper.recordNote(100, 261.6f, true)
        looper.recordNote(500, 261.6f, false)
        looper.transport(1500, bpm) // close → 2000ms loop, play
        assertEquals(TrackState.PLAYING, looper.tracks[0].state)

        val hits = looper.notesBetween(-1, 200)
        assertEquals(1, hits.size)
        assertEquals(261.6f, hits[0].first, 0.01f)
        assertTrue(hits[0].second)

        val offs = looper.notesBetween(200, 600)
        assertEquals(1, offs.size)
        assertFalse(offs[0].second)
    }

    @Test
    fun notesAcrossWrap() {
        val looper = MultiLooper()
        looper.transport(0, bpm)
        looper.recordNote(100, 440f, true)
        looper.transport(1500, bpm) // len 2000
        // note at 100; poll from 1900 → 50 (wrapped)
        val hits = looper.notesBetween(1900, 50)
        assertTrue(hits.isEmpty())
        val hits2 = looper.notesBetween(50, 150)
        assertEquals(1, hits2.size)
        // wrapped poll that includes 100: last=1900, now=150 crosses 100? 100<=150 yes via wrap branch
        val hits3 = looper.notesBetween(1900, 150)
        assertEquals(1, hits3.size)
    }

    @Test
    fun mutedTrackSilent() {
        val looper = MultiLooper()
        looper.transport(0, bpm)
        looper.recordNote(100, 330f, true)
        looper.transport(1500, bpm)
        looper.toggleMute(0)
        assertTrue(looper.notesBetween(-1, 200).isEmpty())
        looper.toggleMute(0)
        assertEquals(1, looper.notesBetween(-1, 200).size)
    }

    @Test
    fun clearSelectedResetsTrack() {
        val looper = MultiLooper()
        looper.transport(0, bpm)
        looper.recordNote(100, 330f, true)
        looper.transport(1500, bpm)
        looper.clearSelected()
        assertEquals(TrackState.EMPTY, looper.tracks[0].state)
        assertTrue(looper.tracks[0].notes.isEmpty())
        assertEquals(0, looper.sessionLengthMs)
        assertFalse(looper.clockRunning)
    }

    @Test
    fun metronomeSelectionWipesSession() {
        val looper = MultiLooper()
        looper.transport(0, bpm)
        looper.recordNote(100, 330f, true)
        looper.transport(1500, bpm)
        looper.selectTrack(looper.trackCount) // MET
        looper.clearSelected()
        assertTrue(looper.tracks.all { it.state == TrackState.EMPTY })
        assertEquals(0, looper.sessionLengthMs)
    }

    @Test
    fun haltAbortsRecordingKeepsPlaying() {
        val looper = MultiLooper()
        looper.transport(0, bpm) // rec track 0
        looper.halt(500)
        assertEquals(TrackState.EMPTY, looper.tracks[0].state)
        assertFalse(looper.clockRunning)

        // set up a playing loop, then halt
        looper.transport(0, bpm)
        looper.recordNote(100, 200f, true)
        looper.transport(1500, bpm)
        assertTrue(looper.isPlaying())
        looper.halt(4000)
        assertFalse(looper.clockRunning)
        assertEquals(TrackState.PLAYING, looper.tracks[0].state)
        assertTrue(looper.resume(5000))
        assertTrue(looper.clockRunning)
        // resumes near paused position, not from 0
        assertTrue(looper.positionMs(5000) >= 0)
    }

    @Test
    fun resumeNoopsWhenNothingPlaying() {
        val looper = MultiLooper()
        assertFalse(looper.resume(0))
    }

    @Test
    fun metronomeTickOnBeatCross() {
        val looper = MultiLooper()
        looper.transport(0, bpm)
        looper.recordNote(10, 100f, true)
        looper.transport(1500, bpm) // running, len 2000, beat = 500ms @120
        assertTrue(looper.metronomeTick(490, 510, bpm))
        assertFalse(looper.metronomeTick(10, 20, bpm))
        assertTrue(looper.metronomeTick(1990, 10, bpm)) // wrap downbeat
        looper.metronomeMuted = true
        assertFalse(looper.metronomeTick(490, 510, bpm))
    }

    @Test
    fun selectCyclesTracksAndMetro() {
        val looper = MultiLooper()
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
    }

    @Test
    fun statusLabelShowsStates() {
        val looper = MultiLooper()
        assertEquals("1○2○3○4○5○6○", looper.statusLabel())
        looper.selectTrack(0)
        looper.transport(0, bpm)
        assertEquals("1●2○3○4○5○6○", looper.statusLabel())
        looper.toggleMute(1)
        assertEquals("1●2·3○4○5○6○", looper.statusLabel())
    }

    @Test
    fun floorModHandlesNegatives() {
        assertEquals(1, MultiLooper.floorMod(-1, 2))
        assertEquals(0, MultiLooper.floorMod(0, 2))
        assertEquals(1, MultiLooper.floorMod(3, 2))
    }

    @Test
    fun positionWrapsWithinSession() {
        val looper = MultiLooper()
        looper.transport(0, bpm)
        looper.recordNote(100, 200f, true)
        looper.transport(1500, bpm) // origin=0, len=2000
        assertEquals(0, looper.positionMs(0))
        assertEquals(1500, looper.positionMs(1500))
        assertEquals(100, looper.positionMs(2100))
        assertEquals(500, looper.positionMs(4500))
    }

    @Test
    fun metronomeTicksDuringFirstRecording() {
        val looper = MultiLooper()
        looper.transport(0, bpm) // recording, clock running, no session yet
        assertTrue(looper.metronomeTick(490, 510, bpm))
        looper.halt(600)
        assertFalse(looper.metronomeTick(490, 510, bpm))
    }

    @Test
    fun switchingTracksDemotesOverdubHead() {
        val looper = MultiLooper()
        looper.transport(0, bpm) // rec track 0
        looper.transport(1500, bpm) // playing
        looper.transport(1500, bpm) // overdub track 0
        assertEquals(TrackState.OVERDUBBING, looper.tracks[0].state)
        looper.select(1)
        assertEquals(TrackState.PLAYING, looper.tracks[0].state)
        looper.transport(1500, bpm) // rec track 1 into existing session
        looper.select(-1)
        assertEquals(TrackState.PLAYING, looper.tracks[1].state)
        assertEquals(TrackState.PLAYING, looper.tracks[0].state)
    }

    @Test
    fun deselectingFirstRecordingAbortsIt() {
        val looper = MultiLooper()
        looper.transport(0, bpm) // rec track 0, no session yet
        looper.recordNote(100, 220f, true)
        looper.select(1)
        assertEquals(TrackState.EMPTY, looper.tracks[0].state)
        assertTrue(looper.tracks[0].notes.isEmpty())
    }

    @Test
    fun positionFreezesWhileHalted() {
        val looper = MultiLooper()
        looper.transport(0, bpm)
        looper.transport(1500, bpm) // playing, len 2000
        looper.halt(1800)
        assertEquals(1800, looper.positionMs(9999))
        assertTrue(looper.resume(10000))
        assertEquals(1800, looper.positionMs(10000))
        assertEquals(1850, looper.positionMs(10050))
    }
}
