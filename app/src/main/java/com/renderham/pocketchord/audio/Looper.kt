package com.renderham.pocketchord.audio

/** Per-track looper transport (blueprint §6). */
enum class TrackState { EMPTY, RECORDING, PLAYING, OVERDUBBING;

    /** Compact OLED glyph: ○ empty, ● rec, ▶ play, ♦ overdub, x muted, · muted empty. */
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

/** One scheduled note relative to loop start. */
data class LoopNote(val timeMs: Long, val frequency: Float, val noteOn: Boolean)

class LoopTrack {
    var state: TrackState = TrackState.EMPTY
    var muted: Boolean = false
    /** Reserved for per-track mix (blueprint gain staging); UI later. */
    var gain: Float = 1f
    val notes: MutableList<LoopNote> = mutableListOf()

    fun clear() {
        state = TrackState.EMPTY
        muted = false
        gain = 1f
        notes.clear()
    }

    fun isAudible(): Boolean = !muted && (state == TrackState.PLAYING || state == TrackState.OVERDUBBING)

    fun isRecording(): Boolean = state == TrackState.RECORDING || state == TrackState.OVERDUBBING

    fun hasContent(): Boolean = state != TrackState.EMPTY || notes.isNotEmpty()
}

/**
 * 6 loop tracks + metronome mute. Pure logic — all time is injected (unit-testable).
 * Selected index [trackCount] (6) is the metronome channel for mute/clear-all.
 */
class MultiLooper(val trackCount: Int = 6) {
    val tracks: List<LoopTrack> = List(trackCount) { LoopTrack() }
    var metronomeMuted: Boolean = false
    var selectedTrack: Int = 0
        private set

    var sessionLengthMs: Long = 0
        private set
    var clockOriginMs: Long = 0
        private set
    var clockRunning: Boolean = false
        private set
    var pausedPosMs: Long = 0
        private set

    fun barMs(bpm: Int): Long = TapTempo.quarterNoteMs(bpm).toLong().coerceAtLeast(1) * 4

    /** Ceiling-quantize elapsed time to whole bars (min 1 bar). */
    fun quantizeToBar(ms: Long, bpm: Int): Long {
        val bar = barMs(bpm)
        val bars = maxOf(1L, (ms + bar - 1) / bar)
        return bars * bar
    }

    fun positionMs(nowMs: Long): Long {
        // Frozen at the paused position while the clock is halted.
        if (!clockRunning) return pausedPosMs
        val elapsed = nowMs - clockOriginMs
        return if (sessionLengthMs > 0) floorMod(elapsed, sessionLengthMs) else elapsed.coerceAtLeast(0)
    }

    /** Cycle Empty → Recording → Playing → Overdubbing → Playing on the selected track. */
    fun transport(nowMs: Long, bpm: Int): TrackState {
        if (selectedTrack >= trackCount) return TrackState.EMPTY
        val t = tracks[selectedTrack]
        when (t.state) {
            TrackState.EMPTY -> {
                t.state = TrackState.RECORDING
                t.notes.clear()
                if (!clockRunning) {
                    clockOriginMs = nowMs
                    clockRunning = true
                    pausedPosMs = 0
                }
            }
            TrackState.RECORDING -> {
                val elapsed = (nowMs - clockOriginMs).coerceAtLeast(0)
                if (sessionLengthMs <= 0) {
                    sessionLengthMs = quantizeToBar(elapsed, bpm)
                    val len = sessionLengthMs
                    for (i in t.notes.indices) {
                        val n = t.notes[i]
                        t.notes[i] = n.copy(timeMs = floorMod(n.timeMs, len))
                    }
                }
                t.state = TrackState.PLAYING
            }
            TrackState.PLAYING -> t.state = TrackState.OVERDUBBING
            TrackState.OVERDUBBING -> t.state = TrackState.PLAYING
        }
        return t.state
    }

    /** Capture a live note into every track that is currently recording/overdubbing. */
    fun recordNote(nowMs: Long, frequency: Float, noteOn: Boolean) {
        if (!clockRunning) return
        val pos = positionMs(nowMs)
        for (t in tracks) {
            if (t.isRecording()) t.notes.add(LoopNote(pos, frequency, noteOn))
        }
    }

    fun select(delta: Int) {
        val max = trackCount // 0..trackCount-1 tracks, trackCount = metronome
        selectedTrack = floorMod(selectedTrack + delta, max + 1)
        demoteDeselected()
    }

    fun selectTrack(index: Int) {
        selectedTrack = index.coerceIn(0, trackCount)
        demoteDeselected()
    }

    /** Only the selected track may hold the record head. */
    private fun demoteDeselected() {
        for (i in tracks.indices) {
            if (i == selectedTrack) continue
            when (tracks[i].state) {
                TrackState.OVERDUBBING -> tracks[i].state = TrackState.PLAYING
                TrackState.RECORDING ->
                    if (sessionLengthMs > 0) {
                        tracks[i].state = TrackState.PLAYING
                    } else {
                        tracks[i].state = TrackState.EMPTY
                        tracks[i].notes.clear()
                    }
                else -> Unit
            }
        }
    }

    fun toggleMute(index: Int) {
        if (index >= trackCount) {
            metronomeMuted = !metronomeMuted
        } else {
            tracks[index].muted = !tracks[index].muted
        }
    }

    fun toggleMuteSelected() = toggleMute(selectedTrack)

    /** Clear selected track; metronome selection wipes the whole session. */
    fun clearSelected() {
        if (selectedTrack >= trackCount) {
            wipeSession()
            return
        }
        tracks[selectedTrack].clear()
        if (tracks.all { it.state == TrackState.EMPTY }) wipeSession()
    }

    fun wipeSession() {
        for (t in tracks) t.clear()
        sessionLengthMs = 0
        clockRunning = false
        pausedPosMs = 0
    }

    /** Pause clock (mode exit / focus loss). Aborts incomplete recordings. */
    fun halt(nowMs: Long) {
        for (t in tracks) {
            if (t.state == TrackState.RECORDING) {
                t.state = TrackState.EMPTY
                t.notes.clear()
            }
        }
        if (clockRunning) {
            pausedPosMs = if (sessionLengthMs > 0) positionMs(nowMs) else 0
            clockRunning = false
        }
    }

    /** Resume clock if any track is playing. Returns true when clock is running. */
    fun resume(nowMs: Long): Boolean {
        if (clockRunning) return true
        if (sessionLengthMs <= 0) return false
        if (tracks.none { it.state == TrackState.PLAYING || it.state == TrackState.OVERDUBBING }) {
            return false
        }
        clockOriginMs = nowMs - pausedPosMs
        clockRunning = true
        return true
    }

    fun isPlaying(): Boolean = tracks.any { it.state == TrackState.PLAYING || it.state == TrackState.OVERDUBBING }

    fun anyRecording(): Boolean = tracks.any { it.state == TrackState.RECORDING }

    /**
     * Note events in (lastPos, nowPos] across audible tracks.
     * [lastPos] may be -1 on the first poll so position 0 fires.
     */
    fun notesBetween(lastPos: Long, nowPos: Long): List<Pair<Float, Boolean>> {
        if (sessionLengthMs <= 0) return emptyList()
        val result = mutableListOf<Pair<Float, Boolean>>()
        for (t in tracks) {
            if (!t.isAudible()) continue
            for (n in t.notes) {
                val inRange = if (lastPos < 0) {
                    n.timeMs in 0..nowPos
                } else if (lastPos <= nowPos) {
                    n.timeMs > lastPos && n.timeMs <= nowPos
                } else {
                    n.timeMs > lastPos || n.timeMs <= nowPos
                }
                if (inRange) result.add(n.frequency to n.noteOn)
            }
        }
        return result
    }

    /** True when a quarter-note beat boundary was crossed in (lastPos, nowPos]. Clicks during first recording too. */
    fun metronomeTick(lastPos: Long, nowPos: Long, bpm: Int): Boolean {
        if (metronomeMuted || !clockRunning) return false
        if (lastPos < 0) return nowPos >= 0
        if (nowPos < lastPos) return true // wrap → downbeat
        val beat = TapTempo.subdivisionMs(bpm, 1f).toLong().coerceAtLeast(1)
        return (lastPos / beat) != (nowPos / beat)
    }

    /** Compact `1○2▶3●…` status for the OLED (○ empty, ● rec, ▶ play, ♦ od, x muted, · muted empty). */
    fun statusLabel(): String {
        val sb = StringBuilder()
        for (i in tracks.indices) {
            sb.append(i + 1)
            sb.append(tracks[i].state.icon(tracks[i].muted))
        }
        return sb.toString()
    }

    fun selectionLabel(): String =
        if (selectedTrack >= trackCount) "MET" else "T${selectedTrack + 1}"

    companion object {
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
    }
}
