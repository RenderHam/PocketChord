package com.renderham.pocketchord.audio

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Autocorrelation pitch detector for short mono buffers (≤ ~1 s).
 * Returns the fundamental in Hz, or null when no clear pitch is found.
 */
object PitchDetector {
    const val MIN_HZ = 60f
    const val MAX_HZ = 1000f
    private const val MIN_CORR = 0.30f
    private const val WINDOW = 4096

    fun detect(samples: FloatArray, sampleRate: Int): Float? {
        val win = loudestWindow(samples) ?: return null
        var energy = 0f
        for (v in win) energy += v * v
        if (energy < 1e-6f) return null

        val minLag = (sampleRate / MAX_HZ).toInt().coerceAtLeast(2)
        val maxLag = (sampleRate / MIN_HZ).toInt().coerceAtMost(win.size / 2)
        if (maxLag <= minLag) return null

        val r = FloatArray(maxLag + 1)
        var bestLag = -1
        var bestR = 0f
        for (lag in minLag..maxLag) {
            var sum = 0f
            var e1 = 0f
            var e2 = 0f
            val n = win.size - lag
            for (i in 0 until n) {
                val a = win[i]
                val b = win[i + lag]
                sum += a * b
                e1 += a * a
                e2 += b * b
            }
            val norm = sqrt(e1 * e2)
            val corr = if (norm > 1e-9f) sum / norm else 0f
            r[lag] = corr
            if (corr > bestR) {
                bestR = corr
                bestLag = lag
            }
        }
        if (bestLag < 0 || bestR < MIN_CORR) return null

        // Octave suppression: earliest local peak near the best correlation
        // (a peak, not just any point — parabolic interpolation needs the crest).
        var chosen = bestLag
        var peak = minLag
        while (peak <= maxLag) {
            val left = if (peak > minLag) r[peak - 1] else Float.NEGATIVE_INFINITY
            val right = if (peak < maxLag) r[peak + 1] else Float.NEGATIVE_INFINITY
            if (r[peak] >= left && r[peak] > right && r[peak] >= bestR * 0.9f) {
                chosen = peak
                break
            }
            peak++
        }

        // Parabolic interpolation for sub-sample lag precision.
        val y1 = r[chosen]
        val y0 = if (chosen - 1 >= minLag) r[chosen - 1] else y1
        val y2 = if (chosen + 1 <= maxLag) r[chosen + 1] else y1
        val denom = y0 - 2f * y1 + y2
        val shift = if (abs(denom) > 1e-9f) (0.5f * (y0 - y2) / denom).coerceIn(-1f, 1f) else 0f
        val refined = (chosen + shift).coerceAtLeast(1f)
        return sampleRate / refined
    }

    /** The loudest [WINDOW]-sample block (half-overlapping); whole buffer if short. */
    private fun loudestWindow(x: FloatArray): FloatArray? {
        if (x.isEmpty()) return null
        if (x.size <= WINDOW) return x
        var bestStart = 0
        var bestE = -1f
        var start = 0
        while (start + WINDOW <= x.size) {
            var e = 0f
            for (i in start until start + WINDOW) e += x[i] * x[i]
            if (e > bestE) {
                bestE = e
                bestStart = start
            }
            start += WINDOW / 2
        }
        return x.copyOfRange(bestStart, bestStart + WINDOW)
    }
}
