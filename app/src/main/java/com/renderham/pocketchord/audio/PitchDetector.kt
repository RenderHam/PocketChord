package com.renderham.pocketchord.audio

import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.round
import kotlin.math.sqrt

/** Nearest note label + cent offset for a detected frequency. */
data class NoteReading(val note: String, val cents: Float)

/**
 * Monophonic pitch detection via normalized autocorrelation.
 * Tuner-only: one window in, one frequency out (0 = silence or unconfident).
 */
object PitchDetector {
    const val MIN_FREQ = 60f
    const val MAX_FREQ = 1500f

    private val NOTE_NAMES =
        arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    /** Detected frequency in Hz, or 0 when the signal is too quiet or uncertain. */
    fun detect(samples: FloatArray, sampleRate: Int): Float {
        val n = samples.size
        if (n < 512 || sampleRate <= 0) return 0f

        var energy = 0f
        for (s in samples) energy += s * s
        if (sqrt(energy / n) < 0.01f) return 0f

        val minLag = (sampleRate / MAX_FREQ).toInt().coerceAtLeast(2)
        val maxLag = (sampleRate / MIN_FREQ).toInt().coerceAtMost(n - 2)
        if (maxLag <= minLag + 4) return 0f

        // Normalized autocorrelation r(lag) over [minLag, maxLag].
        val r = FloatArray(maxLag + 1)
        var globalMax = 0f
        for (lag in minLag..maxLag) {
            var sum = 0f
            var e1 = 0f
            var e2 = 0f
            val lim = n - lag
            var i = 0
            while (i < lim) {
                val a = samples[i]
                val b = samples[i + lag]
                sum += a * b
                e1 += a * a
                e2 += b * b
                i++
            }
            val v = if (e1 > 0f && e2 > 0f) sum / sqrt(e1 * e2) else 0f
            r[lag] = v
            if (v > globalMax) globalMax = v
        }
        if (globalMax < 0.6f) return 0f // uncorrelated: noise

        // First local peak at ≥90% of the global max (avoids octave-up picks).
        var lag = minLag + 1
        while (
            lag < maxLag &&
            !(r[lag] >= 0.9f * globalMax && r[lag] >= r[lag - 1] && r[lag] >= r[lag + 1])
        ) {
            lag++
        }
        if (lag >= maxLag) return 0f

        // Parabolic interpolation around the peak.
        val y0 = r[lag - 1]
        val y1 = r[lag]
        val y2 = r[lag + 1]
        val denom = y0 - 2f * y1 + y2
        val delta =
            if (abs(denom) > 1e-12f) (0.5f * (y0 - y2) / denom).coerceIn(-1f, 1f) else 0f
        val freq = sampleRate / (lag + delta)
        return if (freq in MIN_FREQ..MAX_FREQ) freq else 0f
    }

    /** Nearest note + cent offset for [freq]; null when freq ≤ 0. */
    fun reading(freq: Float): NoteReading? {
        if (freq <= 0f) return null
        val midiExact = 69.0 + 12.0 * log2(freq / 440.0)
        val nearest = round(midiExact).toInt()
        val cents = (1200.0 * (midiExact - nearest)).toFloat()
        val name = NOTE_NAMES[(nearest % 12 + 12) % 12] + (nearest / 12 - 1)
        return NoteReading(name, cents)
    }
}
