package com.renderham.pocketchord.audio

import com.renderham.pocketchord.audio.LoopState.ARMED
import com.renderham.pocketchord.audio.LoopState.CLOSING
import com.renderham.pocketchord.audio.LoopState.EMPTY
import com.renderham.pocketchord.audio.LoopState.OVERDUB
import com.renderham.pocketchord.audio.LoopState.PLAYING
import com.renderham.pocketchord.audio.LoopState.RECORDING
import com.renderham.pocketchord.audio.LoopState.STOPPED
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.tanh

/**
 * Six-track, bar-quantized looper summed into the master mix after FX
 * (blueprint §6A). The audio thread owns playback and all boundary
 * transitions; the UI thread requests arm/close/overdub/clear and owns
 * persistence. Recording taps the live post-FX mix only — never the
 * looper's own playback, so layers never feed back into each other.
 */
class Looper(
    private val sampleRate: Int,
    private val clock: BarClock,
) {
    companion object {
        const val TRACKS = 6

        /** Blueprint: tracks 1–6; UI drives [UI_TRACK] until the mixer lands. */
        const val UI_TRACK = 0

        const val MAX_BARS = 8
        const val MAX_SECONDS = 32f

        /**
         * Absolute file bound for [LoopStore] validation: 32 s at 44.1 kHz.
         * Per-instance allocation uses `MAX_SECONDS * sampleRate` instead.
         */
        const val MAX_SAMPLES = 32 * 44_100

        /** Varispeed rate time constant (~23 ms at 44.1 kHz). */
        private const val RATE_SMOOTH = 0.001f

        /** Loop-bus soft clip: six tracks summing must not blow the mix. */
        private fun clip(x: Float): Float = tanh(x)
    }

    val tracks = Array(TRACKS) { LoopTrack() }
    private val lock = Any()

    /** Buffer size for this engine's sample rate (cap = min(8 bars, 32 s)). */
    private val maxSamples = (MAX_SECONDS * sampleRate).toInt()

    /** Bumped by [wipe]; pending async saves holding an older gen are skipped. */
    @Volatile
    var gen: Int = 0
        private set

    /** False until the startup load finished — gates arm taps. */
    @Volatile
    var storeReady: Boolean = false

    /** Audio→UI: incremented on every closed take (UI tick triggers a save). */
    val closeEvents = AtomicInteger(0)

    /** Audio→UI: wall-clock until a "CAPPED" flash should show. */
    @Volatile
    var cappedUntil: Long = 0

    private val busy: Boolean
        get() = tracks.any { it.state != EMPTY }

    fun stateOf(track: Int): LoopState = tracks[track].state

    /** Audio-only mute (D3): the playhead keeps running underneath. */
    fun toggleMute(track: Int) {
        tracks[track].muted = !tracks[track].muted
    }

    /** Allocate on the UI thread, then publish ARMED to the audio thread. */
    fun requestArm(track: Int): ArmResult = synchronized(lock) {
        if (!storeReady) return ArmResult.NOT_READY
        val tr = tracks[track]
        if (tr.state != EMPTY) return ArmResult.BUSY
        val buf = runCatching { FloatArray(maxSamples) }.getOrNull()
            ?: return ArmResult.NO_MEM
        tr.dataL = buf
        tr.dataR = FloatArray(maxSamples)
        tr.length = 0
        tr.recPos = 0
        tr.playhead = 0f
        tr.rate = 1f
        tr.muted = false
        tr.state = ARMED
        ArmResult.OK
    }

    fun cancelArm(track: Int): Unit = synchronized(lock) {
        val tr = tracks[track]
        if (tr.state == ARMED) {
            tr.state = EMPTY
            tr.dataL = null
            tr.dataR = null
        }
    }

    /** RECORDING → CLOSING; the audio thread closes at the snapshot boundary. */
    fun requestClose(track: Int): Unit = synchronized(lock) {
        val tr = tracks[track]
        if (tr.state == RECORDING) tr.state = CLOSING
    }

    /** PLAYING ⇄ OVERDUB; entering overdub unmutes (you must hear the layer). */
    fun setOverdub(track: Int, on: Boolean): Unit = synchronized(lock) {
        val tr = tracks[track]
        when {
            on && tr.state == PLAYING -> {
                // One-level undo: keep the take as it sounds before this pass.
                tr.undoL = tr.dataL?.copyOf()
                tr.undoR = tr.dataR?.copyOf()
                tr.muted = false
                tr.state = OVERDUB
            }
            !on && tr.state == OVERDUB -> tr.state = PLAYING
        }
    }

    /**
     * Blueprint §6A "Undo": restore the take to how it sounded before the
     * most recent overdub pass (one level; the snapshot is consumed) and
     * drop back to plain playback so fresh input can't immediately re-dirty
     * it. The copy is in-place so the audio thread never sees torn buffer
     * refs. True when a snapshot existed.
     */
    fun undo(track: Int): Boolean = synchronized(lock) {
        val tr = tracks[track]
        val snapL = tr.undoL ?: return false
        val dl = tr.dataL ?: return false
        if (snapL.size != dl.size) return false
        snapL.copyInto(dl)
        val snapR = tr.undoR
        val dr = tr.dataR
        if (snapR != null && dr != null && snapR.size == dr.size) snapR.copyInto(dr)
        tr.undoL = null
        tr.undoR = null
        if (tr.state == OVERDUB) tr.state = PLAYING
        true
    }

    /** Blueprint "hold clears": drop the take from any state. */
    fun clear(track: Int): Unit = synchronized(lock) {
        val tr = tracks[track]
        if (tr.state == EMPTY) return
        tr.state = EMPTY
        tr.dataL = null
        tr.dataR = null
        tr.length = 0
        tr.recPos = 0
        tr.undoL = null
        tr.undoR = null
    }

    /** True while any track is PLAYING or OVERDUB (STOP chip is live). */
    fun anyActive(): Boolean = tracks.any { it.state == PLAYING || it.state == OVERDUB }

    /** True while any track holds a take at rest (STOP chip can start it). */
    fun anyStopped(): Boolean = tracks.any { it.state == STOPPED }

    /**
     * Global transport stop (STOP chip): silence every playing track and
     * rewind it to loop start — takes are kept, RECORDING/ARMED are untouched
     * (a capture in flight is never killed by the transport).
     */
    fun stopAll(): Unit = synchronized(lock) {
        tracks.forEach {
            if (it.state == PLAYING || it.state == OVERDUB) {
                it.state = STOPPED
                it.playhead = 0f
                it.rate = 1f
            }
        }
    }

    /** Global transport start: every stopped take begins together from 0. */
    fun startAll(): Unit = synchronized(lock) {
        tracks.forEach { startTrackLocked(it) }
    }

    /** Per-track start from the LOOP chip while stopped (playhead = 0). */
    fun startTrack(track: Int): Unit = synchronized(lock) {
        startTrackLocked(tracks[track])
    }

    private fun startTrackLocked(tr: LoopTrack) {
        if (tr.state == STOPPED && tr.dataL != null && tr.length > 0) {
            tr.playhead = 0f
            tr.rate = 1f
            tr.state = PLAYING
        }
    }

    /** Factory reset: drop every take, invalidate pending saves, delete the file. */
    fun wipe(dir: File): Unit = synchronized(lock) {
        tracks.forEach {
            it.state = EMPTY
            it.dataL = null
            it.dataR = null
            it.length = 0
            it.recPos = 0
            it.undoL = null
            it.undoR = null
        }
        gen++
        cappedUntil = 0
        LoopStore.delete(dir)
    }

    /** Snapshot of all tracks (copies) — any thread, ~ms under lock. */
    fun exportSession(): LoopSession = synchronized(lock) {
        LoopSession(
            Array(TRACKS) { i ->
                val tr = tracks[i]
                val dl = tr.dataL
                val dr = tr.dataR
                if (tr.state == EMPTY || dl == null || dr == null || tr.length <= 0) {
                    null
                } else {
                    StoredLoop(
                        bars = tr.bars,
                        recordedBpm = tr.recordedBpm,
                        gain = tr.gain,
                        muted = tr.muted,
                        left = dl.copyOf(tr.length),
                        right = dr.copyOf(tr.length),
                    )
                }
            },
        )
    }

    /** Replace all tracks from a loaded session (startup, IO thread). */
    fun importSession(session: LoopSession): Unit = synchronized(lock) {
        tracks.forEach {
            it.state = EMPTY
            it.dataL = null
            it.dataR = null
            it.length = 0
            it.undoL = null
            it.undoR = null
        }
        session.tracks.forEachIndexed { i, stored ->
            if (stored == null) return@forEachIndexed
            val tr = tracks[i]
            tr.dataL = stored.left.copyOf()
            tr.dataR = stored.right.copyOf()
            tr.length = stored.left.size
            tr.bars = stored.bars
            tr.recordedBpm = stored.recordedBpm.coerceAtLeast(1)
            tr.gain = stored.gain.coerceIn(0f, 1f)
            tr.muted = stored.muted
            tr.snapSpb = clock.barSamples(tr.recordedBpm)
            tr.snapBpm = tr.recordedBpm
            tr.maxLen = tr.length
            tr.playhead = 0f
            tr.rate = 1f
            tr.state = PLAYING
        }
        storeReady = true
    }

    /** Persist the session (UI thread); async write, generation-guarded. */
    fun saveTo(dir: File) {
        val g = gen
        val session = exportSession()
        LoopStore.saveAsync(dir, session, g) { gen == g }
    }

    /**
     * Audio thread, once per block, after FX and before the scope:
     * advances the bar clock, runs the transport state machine, records the
     * live input and sums playing tracks into the mix.
     */
    fun process(inL: FloatArray, inR: FloatArray?) {
        val n = inL.size
        val stereo = inR != null
        if (!busy && !clock.running) return
        if (!busy) {
            // Clock only — drum/seq phase reads need it, no looper work.
            for (i in 0 until n) clock.advanceOne()
            return
        }
        for (i in 0 until n) {
            val wrapped = clock.advanceOne()
            val l = inL[i]
            val r = if (stereo) inR!![i] else l
            var outL = 0f
            var outR = 0f
            for (t in 0 until TRACKS) {
                val tr = tracks[t]
                when (tr.state) {
                    ARMED -> {
                        if (wrapped || !clock.running) beginRecord(tr)
                    }
                    RECORDING -> writeSample(tr, l, r)
                    CLOSING -> {
                        writeSample(tr, l, r)
                        closeIfDue(tr)
                    }
                    PLAYING, OVERDUB -> {
                        val dl = tr.dataL
                        val dr = tr.dataR
                        val len = tr.length
                        if (dl != null && dr != null && len > 0) {
                            stepVarispeed(tr)
                            val ph = tr.playhead
                            val idx = ph.toInt().coerceIn(0, len - 1)
                            val frac = ph - floor(ph)
                            val sl = readAt(dl, idx, frac, len)
                            val sr = readAt(dr, idx, frac, len)
                            if (!tr.muted) {
                                val g = tr.gain
                                outL += sl * g
                                outR += sr * g
                            }
                            if (tr.state == OVERDUB) {
                                dl[idx] += l
                                dr[idx] += r
                            }
                            var next = ph + tr.rate
                            if (next >= len) next -= len
                            tr.playhead = next
                        }
                    }
                    EMPTY, STOPPED -> Unit
                }
            }
            if (outL != 0f || outR != 0f) {
                if (stereo) {
                    inL[i] += clip(outL)
                    inR!![i] += clip(outR)
                } else {
                    inL[i] += clip((outL + outR) * 0.5f)
                }
            }
        }
    }

    /** ARMED → RECORDING at a bar boundary; snapshot the grid (REQ-2). */
    private fun beginRecord(tr: LoopTrack): Unit = synchronized(lock) {
        if (tr.state != ARMED) return
        val spb = if (clock.running) {
            clock.samplesPerBar
        } else {
            // Defensive: arm without a running clock (can't happen via B1 UI).
            clock.barSamples(if (clock.lastBpm > 0) clock.lastBpm else 120)
        }
        tr.snapSpb = spb
        tr.snapBpm = if (clock.running) clock.bpm else if (clock.lastBpm > 0) clock.lastBpm else 120
        val barLimit = (MAX_BARS * spb).toInt()
        val secLimit = (MAX_SECONDS * sampleRate).toInt()
        tr.maxLen = minOf(barLimit, secLimit).coerceAtLeast(spb.toInt().coerceAtLeast(1))
        tr.recPos = 0
        tr.closeTarget = 0
        tr.state = RECORDING
    }

    /** One recorded sample; enforces the buffer cap (REQ-6). */
    private fun writeSample(tr: LoopTrack, l: Float, r: Float) {
        val dl = tr.dataL ?: return
        val dr = tr.dataR ?: return
        val pos = tr.recPos
        if (pos >= tr.maxLen || pos >= dl.size) {
            // Hit min(8 bars, 32 s): close at the cap.
            tr.state = CLOSING
            tr.closeTarget = tr.maxLen
            return
        }
        dl[pos] = l
        dr[pos] = r
        tr.recPos = pos + 1
    }

    /** Close at the next snapshot boundary once the UI asked (min 1 bar). */
    private fun closeIfDue(tr: LoopTrack) {
        if (tr.closeTarget == 0) {
            val spb = tr.snapSpb
            if (spb <= 0f) return
            val barsDone = (tr.recPos / spb).toInt()
            val boundary = ((barsDone + 1) * spb).toInt()
            tr.closeTarget = minOf(maxOf(boundary, tr.recPos + 1), tr.maxLen)
        }
        if (tr.recPos < tr.closeTarget) return
        val capped = tr.closeTarget >= tr.maxLen && tr.recPos >= tr.maxLen
        tr.length = tr.closeTarget
        tr.bars = (tr.length / tr.snapSpb).toInt().coerceAtLeast(1)
        tr.recordedBpm = tr.snapBpm
        tr.playhead = 0f
        tr.rate = 1f
        tr.recPos = 0
        tr.closeTarget = 0
        tr.state = PLAYING
        closeEvents.incrementAndGet()
        if (capped) cappedUntil = System.currentTimeMillis() + 2_000
    }

    /** Smoothed varispeed: rate → bpmNow/recordedBpm (D1 decision). */
    private fun stepVarispeed(tr: LoopTrack) {
        val now = if (clock.running) clock.bpm else clock.lastBpm
        val target = (if (now > 0) now else 120) / tr.recordedBpm.coerceAtLeast(1).toFloat()
        tr.rate += (target - tr.rate) * RATE_SMOOTH
        if (abs(tr.rate - target) < 1e-6f) tr.rate = target
    }

    /** Linear interpolation; exact sample when the fractional part is 0. */
    private fun readAt(data: FloatArray, idx: Int, frac: Float, len: Int): Float {
        if (frac == 0f) return data[idx]
        val a = data[idx]
        val b = if (idx + 1 < len) data[idx + 1] else data[0]
        return a + (b - a) * frac
    }
}
