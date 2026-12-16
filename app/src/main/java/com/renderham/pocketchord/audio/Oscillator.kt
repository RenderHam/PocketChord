package com.renderham.pocketchord.audio

import kotlin.math.PI
import kotlin.math.sin

/** Band-limited-ish sine oscillator with phase accumulation in 0..1. */
class Oscillator(private val sampleRate: Int) {
    var frequency: Float = 440f
        set(value) {
            field = value.coerceIn(0f, sampleRate / 2f)
        }

    private var phase: Float = 0f

    /** Advances one sample and returns it in -1..1. */
    fun next(): Float {
        val sample = sin(phase * 2.0 * PI).toFloat()
        phase += frequency / sampleRate
        if (phase >= 1f) phase -= 1f
        return sample
    }

    /** Current phase in 0..1 (for tests). */
    fun phase(): Float = phase

    fun reset() {
        phase = 0f
    }
}
