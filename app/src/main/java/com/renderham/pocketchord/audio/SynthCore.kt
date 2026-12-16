package com.renderham.pocketchord.audio

import kotlin.math.tanh

/**
 * Pure synth core: up to [maxVoices] sine voices with ADSR.
 * Renders into float buffers — no Android dependencies (unit-testable).
 */
class SynthCore(
    val sampleRate: Int = 44_100,
    val maxVoices: Int = 6,
) {
    private class Voice(val osc: Oscillator, val env: AdsrEnvelope) {
        var active = false
        var frequency = 0f
        var age = 0L
    }

    private val voices = Array(maxVoices) {
        Voice(Oscillator(sampleRate), AdsrEnvelope(sampleRate))
    }
    private var ageCounter = 0L

    /** Per-voice mix gain so N stacked sines stay under 1.0 before soft-clip. */
    private val voiceGain = 0.25f

    /** Number of currently sounding (non-idle) voices. For tests. */
    fun activeVoices(): Int = voices.count { it.active && !it.env.isIdle() }

    fun noteOn(frequency: Float) {
        val v = voices.firstOrNull { it.active && it.frequency == frequency }
            ?: voices.firstOrNull { !it.active || it.env.isIdle() }
            ?: voices.minBy { it.age } // steal oldest

        v.frequency = frequency
        v.osc.frequency = frequency
        // Phase is left continuous — resetting mid-wave causes an audible click.
        v.env.noteOn()
        v.active = true
        v.age = ageCounter++
    }

    fun noteOff(frequency: Float) {
        voices.filter { it.active && it.frequency == frequency }.forEach { it.env.noteOff() }
    }

    /**
     * Fills [buffer] with mixed mono output in -1..1.
     * Soft-clip (tanh) instead of hard clip so stacked chords don't crunch.
     */
    fun render(buffer: FloatArray) {
        buffer.fill(0f)
        for (v in voices) {
            if (!v.active) continue
            for (i in buffer.indices) {
                val env = v.env.next()
                if (v.env.isIdle()) {
                    v.active = false
                    break
                }
                buffer[i] += v.osc.next() * env * voiceGain
            }
        }
        for (i in buffer.indices) {
            buffer[i] = tanh(buffer[i])
        }
    }
}
