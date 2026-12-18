package com.renderham.pocketchord.audio

import java.util.concurrent.atomic.AtomicInteger

/** Per-track looper state (blueprint §6). */
enum class TrackState { EMPTY, RECORDING, PLAYING, OVERDUBBING;

    /** Compact glyph: ○ empty, ● rec, ▶ play, ♦ overdub, x muted, · muted empty. */
    fun icon(muted: Boolean): Char = when (this) {
        EMPTY -> if (muted) '·' else '○'
        RECORDING -> if (muted) 'x' else '●'
        PLAYING -> if (muted) 'x' else '▶'
        OVERDUBBING -> if (muted) 'x' else '♦'
    }

    fun shortName(muted: Boolean): String = when (this) {
        EMPTY -> "EMPTY"
        RECORDING -> "REC"
        PLAYING -> "PLAY"
        OVERDUBBING -> "OVERDUB"
    } + if (muted && this != EMPTY) " MUTE" else ""
}

/** One loop layer: mono buffer + transport state. */
class LoopTrack {
    @Volatile var state: TrackState = TrackState.EMPTY
    @Volatile var muted: Boolean = false
    /** Mono layer; grows during the first take, fixed to the session after. */
    @Volatile var buffer: FloatArray = FloatArray(0)
}

/**
 * Sample-accurate multi-track recorder/looper for the whole mix (blueprint §6).
 *
 * Records the live output (synth + drums, pre-FX) and mixes loop layers back
 * into the master chain, so it captures arp, drone, seq, repeat and drums in
 * any mode — and keeps running across mode changes.
 *
 * UI thread: [transport] / [select] / [toggleMute] / [clearSelected].
 * Audio thread: [process] once per render buffer.
 */
class MultiLooper(val sampleRate: Int) {

    val trackCount = TRACK_COUNT
    val tracks: List<LoopTrack> = List(TRACK_COUNT) { LoopTrack() }

    @Volatile var selectedTrack = 0
    @Volatile var metronomeMuted = false

    /** Session length in samples (0 = no loop yet). */
    @Volatile
    var sessionLengthSamples = 0L
        private set

    /** Loop position in samples, republished every [process] for the UI. */
    @Volatile
    var uiPositionSamples = 0L
        private set

    private var originSamples = 0L
    private val pendingSteps = AtomicInteger(0)
    @Volatile private var pendingBpm = 120

    /** True while any track holds content or is recording. */
    val clockRunning: Boolean
        get() = tracks.any { it.state != TrackState.EMPTY }

    /** Queue a transport step for the selected track; applied on the next audio buffer. */
    fun transport(bpm: Int) {
        pendingBpm = bpm.coerceIn(1, 999)
        pendingSteps.incrementAndGet()
    }

    fun select(delta: Int) {
        selectedTrack = floorMod(selectedTrack + delta, trackCount + 1)
    }

    fun selectTrack(index: Int) {
        selectedTrack = index.coerceIn(0, trackCount)
    }

    /** Mute a track (0..5) or toggle the metronome (index ≥ trackCount). */
    fun toggleMute(index: Int) {
        if (index >= trackCount) {
            metronomeMuted = !metronomeMuted
        } else {
            tracks[index].muted = !tracks[index].muted
        }
    }

    /** Clear the selected track; MET clears the whole session. */
    fun clearSelected() {
        if (selectedTrack >= trackCount) {
            for (t in tracks) {
                t.state = TrackState.EMPTY
                t.buffer = FloatArray(0)
            }
            sessionLengthSamples = 0
        } else {
            val t = tracks[selectedTrack]
            t.state = TrackState.EMPTY
            t.buffer = FloatArray(0)
            if (tracks.all { it.state == TrackState.EMPTY }) sessionLengthSamples = 0
        }
    }

    /**
     * Audio thread: apply queued transport steps, capture the live buffer into
     * recording tracks, then mix playing layers back into [buf].
     */
    fun process(totalSamples: Long, buf: FloatArray) {
        while (true) {
            val steps = pendingSteps.getAndSet(0)
            if (steps == 0) break
            repeat(steps) { applyTransport(totalSamples, pendingBpm) }
        }

        val len = sessionLengthSamples
        val raw = totalSamples - originSamples
        val pos = if (len > 0) floorMod(raw, len) else raw.coerceAtLeast(0)

        for (t in tracks) {
            when (t.state) {
                TrackState.RECORDING ->
                    if (len > 0) {
                        writeWrapped(t.buffer, pos, buf, mix = false)
                    } else {
                        appendFirstTake(t, raw, buf)
                    }
                TrackState.OVERDUBBING ->
                    if (len > 0) writeWrapped(t.buffer, pos, buf, mix = true)
                else -> Unit
            }
        }

        for (t in tracks) {
            if (t.muted) continue
            if (t.state == TrackState.PLAYING || t.state == TrackState.OVERDUBBING) {
                mixLoopLayer(t.buffer, buf, pos, len)
            }
        }

        uiPositionSamples = if (clockRunning) pos else 0
    }

    private fun applyTransport(totalSamples: Long, bpm: Int) {
        if (selectedTrack >= trackCount) return // MET: metronome toggle is handled on the UI thread
        val t = tracks[selectedTrack]
        when (t.state) {
            TrackState.EMPTY -> {
                if (sessionLengthSamples > 0) {
                    // New layer into an existing session: pre-size to the loop.
                    if (t.buffer.size.toLong() != sessionLengthSamples) {
                        t.buffer = FloatArray(sessionLengthSamples.toInt())
                    }
                } else {
                    originSamples = totalSamples
                    t.buffer = FloatArray(0)
                }
                t.state = TrackState.RECORDING
            }
            TrackState.RECORDING -> {
                if (sessionLengthSamples == 0L) {
                    val recorded = totalSamples - originSamples
                    val len = ceilToBar(recorded, barSamples(sampleRate, bpm))
                    if (len <= 0) {
                        t.state = TrackState.EMPTY
                        t.buffer = FloatArray(0)
                        return
                    }
                    t.buffer = t.buffer.copyOf(len.toInt())
                    sessionLengthSamples = len
                }
                t.state = TrackState.PLAYING
            }
            TrackState.PLAYING -> t.state = TrackState.OVERDUBBING
            TrackState.OVERDUBBING -> t.state = TrackState.PLAYING
        }
    }

    /** First take: append into a growing buffer (padded to a bar on stop). */
    private fun appendFirstTake(t: LoopTrack, raw: Long, buf: FloatArray) {
        val idx = raw.toInt()
        if (idx < 0) return
        val need = idx + buf.size
        if (need > t.buffer.size) {
            val newSize = (t.buffer.size * 2).coerceAtLeast(need).coerceAtLeast(1024)
            t.buffer = t.buffer.copyOf(newSize)
        }
        buf.copyInto(t.buffer, idx)
    }

    /** Overwrite (record) or sum (overdub) [src] into [dst] at loop position [pos], wrapping. */
    private fun writeWrapped(dst: FloatArray, pos: Long, src: FloatArray, mix: Boolean) {
        val n = dst.size
        if (n == 0) return
        var i = (pos % n).toInt()
        if (i < 0) i += n
        for (v in src) {
            dst[i] = if (mix) dst[i] + v else v
            i++
            if (i >= n) i = 0
        }
    }

    /** Additively play [src] layer into [dst] starting at loop position [pos], wrapping. */
    private fun mixLoopLayer(src: FloatArray, dst: FloatArray, pos: Long, len: Long) {
        if (src.isEmpty() || len <= 0) return
        val n = src.size
        var i = (pos % n).toInt()
        if (i < 0) i += n
        for (k in dst.indices) {
            dst[k] += src[i]
            i++
            if (i >= n) i = 0
        }
    }

    companion object {
        const val TRACK_COUNT = 6

        fun floorMod(a: Int, b: Int): Int {
            if (b <= 0) return 0
            val r = a % b
            return if (r < 0) r + b else r
        }

        fun floorMod(a: Long, b: Long): Long {
            if (b <= 0) return 0
            val r = a % b
            return if (r < 0) r + b else r
        }

        /** Smallest bar multiple ≥ [samples] (bar = 4 quarters). */
        fun ceilToBar(samples: Long, barSamples: Long): Long {
            if (barSamples <= 0 || samples <= 0) return samples.coerceAtLeast(0)
            return ((samples + barSamples - 1) / barSamples) * barSamples
        }

        fun barSamples(sampleRate: Int, bpm: Int): Long =
            sampleRate.toLong() * 240 / bpm.coerceIn(1, 999)

        fun quarterSamples(sampleRate: Int, bpm: Int): Long =
            sampleRate.toLong() * 60 / bpm.coerceIn(1, 999)
    }
}
