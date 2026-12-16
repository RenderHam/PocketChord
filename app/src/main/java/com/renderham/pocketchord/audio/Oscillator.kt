package com.renderham.pocketchord.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

enum class Waveform { SINE, SAW, TRIANGLE, SQUARE }

/** Phase-accumulating oscillator in 0..1 with selectable waveform. */
class Oscillator(private val sampleRate: Int) {
    var frequency: Float = 440f
        set(value) {
            field = value.coerceIn(0f, sampleRate / 2f)
        }

    var waveform: Waveform = Waveform.SINE

    private var phase: Float = 0f

    /** Advances one sample and returns it in -1..1. */
    fun next(): Float {
        val sample = when (waveform) {
            Waveform.SINE -> sin(phase * 2.0 * PI).toFloat()
            Waveform.SAW -> 2f * phase - 1f
            Waveform.TRIANGLE -> 4f * abs(phase - 0.5f) - 1f
            Waveform.SQUARE -> if (phase < 0.5f) 1f else -1f
        }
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
