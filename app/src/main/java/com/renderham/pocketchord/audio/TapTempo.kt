package com.renderham.pocketchord.audio

import kotlin.math.roundToInt

/** Pure tap-tempo math (unit-testable). */
object TapTempo {
    const val MIN_BPM = 40
    const val MAX_BPM = 300

    /** Keep taps inside [windowMs] of [now], at most [maxTaps]. */
    fun recent(times: List<Long>, now: Long, windowMs: Long = 2000, maxTaps: Int = 4): List<Long> =
        times.filter { now - it in 0..windowMs }.takeLast(maxTaps)

    /** Average interval → BPM in range, or null if no usable intervals. */
    fun bpm(times: List<Long>): Int? {
        if (times.size < 2) return null
        val intervals = times.zipWithNext { a, b -> (b - a).toDouble() }
        if (intervals.any { it <= 0 }) return null
        val avg = intervals.average()
        val bpm = (60_000.0 / avg).roundToInt()
        return bpm.coerceIn(MIN_BPM, MAX_BPM)
    }

    /** Quarter-note delay time in ms for [bpm]. */
    fun quarterNoteMs(bpm: Int): Float = 60_000f / bpm.coerceIn(MIN_BPM, MAX_BPM)

    /**
     * Length of one step in ms: [beatsPerStep] × quarter note at [bpm].
     * `beatsPerStep` 1 = quarter, 0.5 = eighth, etc.
     */
    fun subdivisionMs(bpm: Int, beatsPerStep: Float): Int {
        val q = quarterNoteMs(bpm)
        return (q * beatsPerStep).toInt().coerceIn(25, 2_000)
    }

    /** Gate (note-on) length for a chop/repeat step — ~45% of the step, min 15 ms when possible. */
    fun gateMs(stepMs: Int): Int {
        if (stepMs <= 15) return stepMs.coerceAtLeast(1)
        return (stepMs * 0.45f).toInt().coerceIn(15, stepMs)
    }
}
