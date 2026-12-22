package com.renderham.pocketchord.audio

import kotlin.math.ceil

/** Phase-aligned entry point into a pattern laid across one bar. */
data class PatternEntry(
    /** Pattern index that should sound at the next grid boundary. */
    val index: Int,
    /** Wait for that boundary as a fraction of one pattern step (0 = already there). */
    val waitFraction: Float,
)

/**
 * Sample-accurate bar clock shared by the looper, metronome and UI
 * sequencers (blueprint: "Global Tempo governs … Looper quantization").
 *
 * Phase accumulates on the audio thread; a BPM change only re-derives the
 * bar length, never jumps the phase. UI reads [barEpoch]/[step16] via the
 * volatile [pos] for phase-offset pattern starts.
 */
class BarClock(private val sampleRate: Int) {
    /** Current clock BPM; 0 = stopped. */
    @Volatile
    var bpm: Int = 0
        private set

    /** Last BPM that was > 0 — looper varispeed keeps this when BPM clears. */
    @Volatile
    var lastBpm: Int = 0
        private set

    /** Incremented at every bar wrap (UI: detect a fresh downbeat). */
    @Volatile
    var barEpoch: Int = 0
        private set

    /** Samples into the current bar (audio-thread written; UI reads for phase). */
    @Volatile
    var pos: Float = 0f
        private set

    /** Samples per bar at the current BPM (0 while stopped). */
    @Volatile
    var samplesPerBar: Float = 0f
        private set

    val running: Boolean get() = bpm > 0

    fun setBpm(value: Int) {
        val v = if (value <= 0) 0 else value.coerceIn(TapTempo.MIN_BPM, TapTempo.MAX_BPM)
        bpm = v
        if (v > 0) {
            lastBpm = v
            samplesPerBar = barSamples(v)
        }
        // phase (pos) is preserved across BPM changes — continuous grid
    }

    /** Audio thread: advance one sample; true exactly on a bar wrap. */
    fun advanceOne(): Boolean {
        val spb = samplesPerBar
        if (bpm <= 0 || spb <= 0f) return false
        val p = pos + 1f
        return if (p >= spb) {
            pos = p - spb
            barEpoch++
            true
        } else {
            pos = p
            false
        }
    }

    /** Current 16th-note index within the bar (0..15); 0 while stopped. */
    val step16: Int
        get() {
            val spb = samplesPerBar
            if (spb <= 0f) return 0
            return ((pos / spb) * 16f).toInt().coerceIn(0, 15)
        }

    /**
     * Phase-aligned entry into a pattern of [steps] steps per bar (must
     * divide 16: 16 for Drum Loops, 8 for the eighth-note sequencer).
     * Returns the index that owns the current grid position and how long
     * to wait for its boundary as a fraction of one pattern step.
     */
    fun patternEntry(steps: Int): PatternEntry {
        val s = steps.coerceAtLeast(1)
        val perStep = 16f / s
        val spb = samplesPerBar
        val x = if (spb <= 0f) 0f else pos * 16f / spb
        val k = ceil(x / perStep - 1e-4f).toInt().coerceAtLeast(0)
        val next = k * perStep
        val wait = if (next <= x) 0f else ((next - x) / perStep).coerceIn(0f, 1f)
        return PatternEntry(index = ((k % s) + s) % s, waitFraction = wait)
    }

    fun barSamples(bpm: Int): Float = 4f * 60f / bpm.coerceAtLeast(1) * sampleRate
}
