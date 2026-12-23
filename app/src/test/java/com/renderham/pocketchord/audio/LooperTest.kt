package com.renderham.pocketchord.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class LooperTest {
    private val sr = 1_000 // 120 BPM → 2_000 samples/bar: fast, exact
    private val clock = BarClock(sr)
    private val looper = Looper(sr, clock)

    init {
        looper.storeReady = true
        clock.setBpm(120)
    }

    /** Push n samples of constant input through the looper (in place). */
    private fun run(n: Int, l: Float = 0.25f, r: Float = l) {
        looper.process(FloatArray(n) { l }, FloatArray(n) { r })
    }

    /** Arm, then consume exactly the samples needed to hit the next bar wrap. */
    private fun armAndStartRecord() {
        assertEquals(ArmResult.OK, looper.requestArm(Looper.UI_TRACK))
        run(2_000) // wrap at sample 2_000 → RECORDING
        assertEquals(LoopState.RECORDING, looper.stateOf(Looper.UI_TRACK))
    }

    @Test
    fun armRefusesBeforeStoreReady() {
        val fresh = Looper(sr, BarClock(sr))
        assertEquals(ArmResult.NOT_READY, fresh.requestArm(0))
        assertEquals(LoopState.EMPTY, fresh.stateOf(0))
    }

    @Test
    fun armRejectsWhenTrackNotEmpty() {
        armAndStartRecord()
        assertEquals(ArmResult.BUSY, looper.requestArm(Looper.UI_TRACK))
    }

    @Test
    fun recordStartsAtBarBoundaryAndCapturesInput() {
        armAndStartRecord()
        run(10, l = 0.3f, r = 0.6f)
        val tr = looper.tracks[Looper.UI_TRACK]
        assertEquals(10, tr.recPos)
        assertEquals(0.3f, tr.dataL!![0], 0f)
        assertEquals(0.6f, tr.dataR!![9], 0f)
        assertEquals(120, tr.snapBpm)
        assertEquals(2_000f, tr.snapSpb, 0f)
    }

    @Test
    fun armWaitsForTheNextDownbeat() {
        assertEquals(ArmResult.OK, looper.requestArm(Looper.UI_TRACK))
        run(1_999)
        assertEquals("still counting in", LoopState.ARMED, looper.stateOf(Looper.UI_TRACK))
        run(1)
        assertEquals(LoopState.RECORDING, looper.stateOf(Looper.UI_TRACK))
    }

    @Test
    fun closeQuantizesToWholeBar() {
        armAndStartRecord()
        run(1_500) // mid-bar close request
        looper.requestClose(Looper.UI_TRACK)
        assertEquals(LoopState.CLOSING, looper.stateOf(Looper.UI_TRACK))
        run(499) // one short of the boundary
        assertEquals(LoopState.CLOSING, looper.stateOf(Looper.UI_TRACK))
        run(1)
        val tr = looper.tracks[Looper.UI_TRACK]
        assertEquals(LoopState.PLAYING, tr.state)
        assertEquals(2_000, tr.length) // exactly one bar at the snapshot grid
        assertEquals(1, tr.bars)
        assertEquals(120, tr.recordedBpm)
        assertEquals(1, looper.closeEvents.get())
    }

    @Test
    fun closeHonoursMinimumOneBar() {
        armAndStartRecord()
        run(10)
        looper.requestClose(Looper.UI_TRACK)
        run(1_989) // still one sample short of a full bar
        assertEquals(LoopState.CLOSING, looper.stateOf(Looper.UI_TRACK))
        run(1)
        assertEquals(LoopState.PLAYING, looper.stateOf(Looper.UI_TRACK))
        assertEquals(2_000, looper.tracks[Looper.UI_TRACK].length)
    }

    @Test
    fun tapCyclePlayToOverdubAndBack() {
        armAndStartRecord()
        run(100)
        looper.requestClose(Looper.UI_TRACK)
        run(1_900)
        assertEquals(LoopState.PLAYING, looper.stateOf(Looper.UI_TRACK))
        looper.setOverdub(Looper.UI_TRACK, true)
        assertEquals(LoopState.OVERDUB, looper.stateOf(Looper.UI_TRACK))
        looper.setOverdub(Looper.UI_TRACK, false)
        assertEquals(LoopState.PLAYING, looper.stateOf(Looper.UI_TRACK))
    }

    @Test
    fun overdubAddsOntoStoredLayer() {
        armAndStartRecord()
        run(100, l = 0.25f)
        looper.requestClose(Looper.UI_TRACK)
        run(1_900, l = 0.25f)
        val tr = looper.tracks[Looper.UI_TRACK]
        assertEquals(0.25f, tr.dataL!![0], 1e-6f)
        looper.setOverdub(Looper.UI_TRACK, true)
        run(1, l = 0.5f) // playhead sits at 0 right after close
        assertEquals(0.75f, tr.dataL!![0], 1e-6f)
        assertEquals(0.75f, tr.dataR!![0], 1e-6f) // 0.25 recorded + 0.5 overdubbed
    }

    @Test
    fun enteringOverdubUnmutes() {
        armAndStartRecord()
        run(100)
        looper.requestClose(Looper.UI_TRACK)
        run(1_900)
        val tr = looper.tracks[Looper.UI_TRACK]
        tr.muted = true
        looper.setOverdub(Looper.UI_TRACK, true)
        assertFalse("overdub must be audible", tr.muted)
        assertEquals(LoopState.OVERDUB, tr.state)
    }

    @Test
    fun recordedInputExcludesOtherTracksPlayback() {
        // Track 0 plays a loud constant; track 1 records silence-level input.
        looper.importSession(
            LoopSession(
                arrayOf(
                    StoredLoop(bars = 1, recordedBpm = 120, gain = 1f, muted = false,
                        left = FloatArray(2_000) { 1f }, right = FloatArray(2_000) { 1f }),
                    null, null, null, null, null,
                ),
            ),
        )
        assertEquals(ArmResult.OK, looper.requestArm(1))
        run(2_000, l = 0.3f) // wrap → track 1 starts recording
        assertEquals(LoopState.RECORDING, looper.stateOf(1))
        run(10, l = 0.3f)
        val rec = looper.tracks[1].dataL!!
        for (i in 0 until 10) {
            assertEquals("sample $i must be the live input only", 0.3f, rec[i], 1e-6f)
        }
    }

    @Test
    fun mutedTrackStaysSilentButKeepsPhase() {
        looper.importSession(
            LoopSession(
                arrayOf(
                    StoredLoop(bars = 1, recordedBpm = 120, gain = 1f, muted = true,
                        left = FloatArray(2_000) { 1f }, right = FloatArray(2_000) { 1f }),
                    null, null, null, null, null,
                ),
            ),
        )
        val tr = looper.tracks[0]
        val buf = FloatArray(500) { 0.1f }
        looper.process(buf, null)
        for (v in buf) assertEquals("muted adds nothing", 0.1f, v, 1e-6f)
        assertEquals("playhead keeps running", 500f, tr.playhead, 1e-3f)
    }

    @Test
    fun varispeedCompletesBarsAtHalfTempo() {
        armAndStartRecord()
        run(100)
        looper.requestClose(Looper.UI_TRACK)
        run(1_900)
        val tr = looper.tracks[Looper.UI_TRACK]
        clock.setBpm(60) // rate target = 60/120 = 0.5
        tr.rate = 0.5f // skip the ramp for a deterministic assertion
        run(4_000, l = 0f)
        assertEquals("two half-speed bars land back on zero", 0f, tr.playhead, 1e-4f)
        assertEquals(60, clock.bpm)
        assertEquals("recorded grid stays frozen", 120, tr.recordedBpm)
    }

    @Test
    fun varispeedRateRampsTowardNewTempo() {
        armAndStartRecord()
        run(100)
        looper.requestClose(Looper.UI_TRACK)
        run(1_900)
        val tr = looper.tracks[Looper.UI_TRACK]
        clock.setBpm(60)
        run(5_000, l = 0f)
        assertTrue("rate=${tr.rate} should approach 0.5", abs(tr.rate - 0.5f) < 0.01f)
    }

    @Test
    fun rateOneReadsExactSamples() {
        armAndStartRecord()
        run(100, l = 0.4f)
        looper.requestClose(Looper.UI_TRACK)
        run(1_900, l = 0.4f)
        val buf = FloatArray(10) { 0f }
        looper.process(buf, null)
        // dry0 + tanh(track 0.4)
        val expected = kotlin.math.tanh(0.4f)
        for (v in buf) assertEquals(expected, v, 1e-5f)
    }

    @Test
    fun capClosesAtEightWholeBars() {
        armAndStartRecord() // wrap consumed; recording from here
        // 16_000 samples fill the cap; the next hits it (CLOSING) and the
        // one after runs closeIfDue — the cap itself never closes inline.
        run(16_002)
        val tr = looper.tracks[Looper.UI_TRACK]
        assertEquals(LoopState.PLAYING, tr.state)
        assertEquals(16_000, tr.length)
        assertEquals(8, tr.bars)
        assertTrue("capped flag set", looper.cappedUntil > 0)
    }

    @Test
    fun clearDropsTheTakeFromAnyState() {
        armAndStartRecord()
        looper.clear(Looper.UI_TRACK)
        assertEquals(LoopState.EMPTY, looper.stateOf(Looper.UI_TRACK))
        assertNull(looper.tracks[Looper.UI_TRACK].dataL)
        assertTrue(looper.exportSession().isEmpty())
        // and the track can be re-armed
        assertEquals(ArmResult.OK, looper.requestArm(Looper.UI_TRACK))
    }

    @Test
    fun exportImportRoundtrip() {
        armAndStartRecord()
        run(64, l = 0.75f)
        looper.requestClose(Looper.UI_TRACK)
        run(1_936, l = 0.75f)
        val session = looper.exportSession()
        val fresh = Looper(sr, BarClock(sr))
        fresh.storeReady = true
        fresh.importSession(session)
        val back = fresh.exportSession().tracks[0]!!
        assertEquals(1, back.bars)
        assertEquals(120, back.recordedBpm)
        assertArrayEquals(
            looper.tracks[0].dataL!!.copyOf(2_000),
            back.left,
            0f,
        )
        assertEquals(LoopState.PLAYING, fresh.stateOf(0))
        assertTrue(fresh.storeReady)
    }

    @Test
    fun wipeBumpsGenerationAndClearsTracks() {
        armAndStartRecord()
        run(10)
        val dir = File(System.getProperty("java.io.tmpdir"), "pc-lw-${System.nanoTime()}").apply { mkdirs() }
        try {
            val before = looper.gen
            looper.wipe(dir)
            assertEquals(before + 1, looper.gen)
            assertEquals(LoopState.EMPTY, looper.stateOf(Looper.UI_TRACK))
            assertTrue(looper.exportSession().isEmpty())
        } finally {
            dir.delete()
        }
    }

    @Test
    fun saveAfterWipeCannotResurrectTheFile() {
        armAndStartRecord()
        run(64, l = 0.5f)
        looper.requestClose(Looper.UI_TRACK)
        run(1_936, l = 0.5f)
        val dir = File(System.getProperty("java.io.tmpdir"), "pc-lr-${System.nanoTime()}").apply { mkdirs() }
        try {
            looper.saveTo(dir) // queues an async write
            looper.wipe(dir) // bumps gen + deletes before the write lands
            Thread.sleep(300) // let the store thread drain
            assertNull("stale save must be skipped", LoopStore.load(dir))
        } finally {
            LoopStore.delete(dir)
            dir.delete()
        }
    }

    /** Arm → record 1 bar → close, so the UI track sits in PLAYING. */
    private fun playOneBar() {
        armAndStartRecord()
        run(64, l = 0.5f)
        looper.requestClose(Looper.UI_TRACK)
        run(1_936, l = 0.5f)
        assertEquals(LoopState.PLAYING, looper.stateOf(Looper.UI_TRACK))
    }

    @Test
    fun stopAllRewindsPlayingTracksAndKeepsTakes() {
        playOneBar()
        run(100) // move the playhead off the downbeat
        val tr = looper.tracks[Looper.UI_TRACK]
        assertTrue(tr.playhead > 0f)
        assertTrue(looper.anyActive())

        looper.stopAll()

        assertEquals(LoopState.STOPPED, tr.state)
        assertEquals(0f, tr.playhead, 0f)
        assertEquals(1f, tr.rate, 0f)
        assertTrue("take must survive the stop", tr.dataL != null)
        assertFalse(looper.anyActive())
        assertTrue(looper.anyStopped())
    }

    @Test
    fun startAllRestartsStoppedTakesFromZero() {
        playOneBar()
        run(100)
        looper.stopAll()
        val tr = looper.tracks[Looper.UI_TRACK]
        assertEquals(LoopState.STOPPED, tr.state)

        looper.startAll()

        assertEquals(LoopState.PLAYING, tr.state)
        assertEquals(0f, tr.playhead, 0f)
    }

    @Test
    fun startTrackPlaysOnlyTheAskedTrack() {
        playOneBar()
        looper.stopAll()

        looper.startTrack(1) // EMPTY track: no-op

        assertEquals(LoopState.EMPTY, looper.stateOf(1))
        assertEquals(LoopState.STOPPED, looper.stateOf(Looper.UI_TRACK))
        looper.startTrack(Looper.UI_TRACK)
        assertEquals(LoopState.PLAYING, looper.stateOf(Looper.UI_TRACK))
    }

    @Test
    fun stopAllLeavesRecordingAlone() {
        armAndStartRecord() // capture in flight
        looper.stopAll()
        assertEquals(LoopState.RECORDING, looper.stateOf(Looper.UI_TRACK))
    }

    @Test
    fun undoRestoresTakeBeforeLastOverdub() {
        playOneBar()
        val tr = looper.tracks[Looper.UI_TRACK]
        val before = tr.dataL!!.copyOf()

        looper.setOverdub(Looper.UI_TRACK, true)
        run(50, l = 0.9f) // dl[idx] += input — mutates the take
        assertFalse("overdub must change the take", before.contentEquals(tr.dataL))

        assertTrue(looper.undo(Looper.UI_TRACK))
        assertArrayEquals(before, tr.dataL!!, 0f)
        assertEquals(LoopState.PLAYING, tr.state)

        assertFalse("snapshot is one-level", looper.undo(Looper.UI_TRACK))
    }

    @Test
    fun undoFailsWithoutSnapshot() {
        playOneBar()
        assertFalse(looper.undo(Looper.UI_TRACK))
    }

    @Test
    fun clearDropsUndoSnapshot() {
        playOneBar()
        looper.setOverdub(Looper.UI_TRACK, true)
        looper.clear(Looper.UI_TRACK)
        assertFalse(looper.undo(Looper.UI_TRACK))
        assertEquals(LoopState.EMPTY, looper.stateOf(Looper.UI_TRACK))
    }
}
