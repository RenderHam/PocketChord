package com.renderham.pocketchord.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

enum class Waveform { SINE, SAW, TRIANGLE, SQUARE }

/** Phase-accumulating oscillator in 0..1 with selectable waveform. */
class Oscillator(private val sampleRate: Int) {
    var frequency: Float = 440f
        set(value) {
            field = value.coerceIn(0f, sampleRate / 2f)
        }

    var waveform: Waveform = Waveform.SINE

    /** FM modulator:carrier frequency ratio (musical ratio, used when [fmIndex] > 0). */
    var fmRatio: Float = 1f

    /** FM modulation index in cycles; 0 disables FM (plain [waveform]). */
    var fmIndex: Float = 0f

    private var phase: Float = 0f
    private var modPhase: Float = 0f

    /** Advances one sample and returns it in -1..1. */
    fun next(): Float {
        val fm = fmIndex > 0f
        val sample = if (fm) {
            val mod = sineTable(modPhase)
            val p = phase + fmIndex * mod
            sineTable(p - floor(p))
        } else {
            when (waveform) {
                Waveform.SINE -> sineTable(phase)
                Waveform.SAW -> 2f * phase - 1f
                Waveform.TRIANGLE -> 4f * abs(phase - 0.5f) - 1f
                Waveform.SQUARE -> if (phase < 0.5f) 1f else -1f
            }
        }
        phase += frequency / sampleRate
        if (phase >= 1f) phase -= 1f
        if (fm) {
            modPhase += frequency * fmRatio / sampleRate
            if (modPhase >= 1f) modPhase %= 1f
        }
        return sample
    }

    /** Current phase in 0..1 (for tests). */
    fun phase(): Float = phase

    fun reset() {
        phase = 0f
        modPhase = 0f
    }

    companion object {
        /**
         * One cycle of sine generated once (S6/F11): the render loop runs up
         * to 32 oscillators, so a per-sample `sin()` cost ~1.4 M calls/s.
         * Linear interpolation over 1024 points keeps max error ~5e-6.
         */
        private const val TABLE_SIZE = 1024

        private val TABLE = FloatArray(TABLE_SIZE) { i ->
            sin(i.toDouble() / TABLE_SIZE * 2.0 * PI).toFloat()
        }

        /** Sine at phase 0..1 via the shared table. */
        private fun sineTable(phase: Float): Float {
            val x = phase * TABLE_SIZE
            val i = x.toInt().coerceIn(0, TABLE_SIZE - 1)
            val frac = x - i
            val a = TABLE[i]
            val b = TABLE[(i + 1) % TABLE_SIZE]
            return a + (b - a) * frac
        }
    }
}
