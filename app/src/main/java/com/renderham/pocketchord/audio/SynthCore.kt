package com.renderham.pocketchord.audio

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pure synth core: up to [maxVoices] dual-osc voices with ADSR + pitch LFO.
 * Renders into float buffers — no Android dependencies (unit-testable).
 */
class SynthCore(
    val sampleRate: Int = 44_100,
    val maxVoices: Int = 6,
) {
    private class Voice(
        val osc1: Oscillator,
        val osc2: Oscillator,
        val env: AdsrEnvelope,
    ) {
        var active = false
        var frequency = 0f
        var currentFrequency = 0f
        var age = 0L
    }

    private val voices = Array(maxVoices) {
        Voice(Oscillator(sampleRate), Oscillator(sampleRate), AdsrEnvelope(sampleRate))
    }
    private var ageCounter = 0L

    /** Per-voice mix gain so N stacked notes stay under 1.0 before soft-clip. */
    private val voiceGain = 0.22f

    private var lfoPhase = 0f

    /** Portamento time in ms (0 = off). */
    var glideMs = 0f

    /** When set, overrides preset ADSR curves (hardware envelope presets). */
    var envelopeOverride: EnvelopePreset? = null
        set(value) {
            field = value
            for (v in voices) applyPreset(v)
        }

    var preset: Preset = Preset.FACTORY.first()
        set(value) {
            field = value
            for (v in voices) {
                applyPreset(v)
            }
        }

    private fun applyPreset(v: Voice) {
        v.osc1.waveform = preset.waveform
        v.osc2.waveform = preset.waveform
        val e = envelopeOverride
        if (e != null) {
            v.env.attack = e.attack
            v.env.decay = e.decay
            v.env.sustain = e.sustain
            v.env.release = e.release
        } else {
            v.env.attack = preset.attack
            v.env.decay = preset.decay
            v.env.sustain = preset.sustain
            v.env.release = preset.release
        }
    }

    private fun setVoiceFreq(v: Voice, frequency: Float) {
        v.frequency = frequency
        if (glideMs <= 0f || v.currentFrequency <= 0f || !v.active) {
            v.currentFrequency = frequency
        }
        applyOscFreq(v)
    }

    private fun applyOscFreq(v: Voice) {
        val detune = 2f.pow(preset.osc2DetuneCents / 1200f)
        v.osc1.frequency = v.currentFrequency
        v.osc2.frequency = v.currentFrequency * detune
    }

    /** Number of currently sounding (non-idle) voices. For tests. */
    fun activeVoices(): Int = voices.count { it.active && !it.env.isIdle() }

    fun noteOn(frequency: Float) {
        val v = voices.firstOrNull { it.active && it.frequency == frequency }
            ?: voices.firstOrNull { !it.active || it.env.isIdle() }
            ?: voices.minBy { it.age } // steal oldest

        setVoiceFreq(v, frequency)
        applyPreset(v)
        // Phase is left continuous — resetting mid-wave causes an audible click.
        v.env.noteOn()
        v.active = true
        v.age = ageCounter++
    }

    fun noteOff(frequency: Float) {
        voices.filter { it.active && it.frequency == frequency }.forEach { it.env.noteOff() }
    }

    /** Immediate release of every voice (app pause / audio focus loss). */
    fun allNotesOff() {
        voices.forEach { if (it.active) it.env.noteOff() }
    }

    /**
     * Fills [buffer] with mixed mono output in -1..1.
     * Soft-clip (tanh) instead of hard clip so stacked chords don't crunch.
     */
    fun render(buffer: FloatArray) {
        buffer.fill(0f)
        val mix = preset.osc2Mix.coerceIn(0f, 1f)
        val depthCents = preset.lfoDepthCents
        val lfoHz = preset.lfoRateHz
        val lfoInc = lfoHz / sampleRate
        val glideStep = if (glideMs > 0f) {
            1f / (glideMs * 0.001f * sampleRate).coerceAtLeast(1f)
        } else {
            1f
        }

        for (i in buffer.indices) {
            // Shared pitch LFO (sine, -1..1)
            val lfo = sin(lfoPhase * 2.0 * PI).toFloat()
            lfoPhase += lfoInc
            if (lfoPhase >= 1f) lfoPhase -= 1f
            val pitchMod = if (depthCents > 0f) {
                2f.pow((lfo * depthCents) / 1200f)
            } else {
                1f
            }

            var sample = 0f
            for (v in voices) {
                if (!v.active) continue
                if (v.env.isIdle()) {
                    v.active = false
                    continue
                }
                if (glideMs > 0f && v.currentFrequency != v.frequency) {
                    val delta = v.frequency - v.currentFrequency
                    val step = delta * glideStep
                    v.currentFrequency += if (kotlin.math.abs(step) < kotlin.math.abs(delta)) {
                        step
                    } else {
                        delta
                    }
                    applyOscFreq(v)
                }
                val env = v.env.next()
                if (v.env.isIdle()) {
                    v.active = false
                    continue
                }
                if (depthCents > 0f) {
                    val detune = 2f.pow(preset.osc2DetuneCents / 1200f)
                    v.osc1.frequency = v.currentFrequency * pitchMod
                    v.osc2.frequency = v.currentFrequency * detune * pitchMod
                }
                var voice = v.osc1.next()
                if (mix > 0f) {
                    voice += v.osc2.next() * mix
                    voice /= (1f + mix)
                }
                sample += voice * env * voiceGain
            }
            buffer[i] = tanh(sample)
        }
    }
}
