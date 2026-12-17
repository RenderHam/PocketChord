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
        var age = 0L
    }

    private val voices = Array(maxVoices) {
        Voice(Oscillator(sampleRate), Oscillator(sampleRate), AdsrEnvelope(sampleRate))
    }
    private var ageCounter = 0L

    /** Per-voice mix gain so N stacked notes stay under 1.0 before soft-clip. */
    private val voiceGain = 0.22f

    private var lfoPhase = 0f

    /** Sub-bass follower: sine an octave under the chord root. */
    private val subOsc = Oscillator(sampleRate)
    private val subEnv = AdsrEnvelope(sampleRate)
    @Volatile private var subFrequency = 0f

    var subMix = 0.45f

    fun setSub(frequency: Float) {
        if (frequency <= 0f) {
            if (subFrequency > 0f) subEnv.noteOff()
            subFrequency = 0f
            return
        }
        val fresh = subFrequency <= 0f
        subFrequency = frequency
        subOsc.frequency = frequency
        if (fresh) {
            subEnv.attack = 0.02f
            subEnv.decay = 0.08f
            subEnv.sustain = 0.9f
            subEnv.release = 0.12f
            subEnv.noteOn()
        }
    }

    fun subActive(): Boolean = subFrequency > 0f && !subEnv.isIdle()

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
        v.env.attack = preset.attack
        v.env.decay = preset.decay
        v.env.sustain = preset.sustain
        v.env.release = preset.release
    }

    private fun setVoiceFreq(v: Voice, frequency: Float) {
        v.frequency = frequency
        val detune = 2f.pow(preset.osc2DetuneCents / 1200f)
        v.osc1.frequency = frequency
        v.osc2.frequency = frequency * detune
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
                val env = v.env.next()
                if (v.env.isIdle()) {
                    v.active = false
                    continue
                }
                if (depthCents > 0f) {
                    val detune = 2f.pow(preset.osc2DetuneCents / 1200f)
                    v.osc1.frequency = v.frequency * pitchMod
                    v.osc2.frequency = v.frequency * detune * pitchMod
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
        // Sub-bass sits under the chord (post-mix, pre-final already tanh'd — add lightly then re-clip)
        if (subMix > 0f && subFrequency > 0f) {
            for (i in buffer.indices) {
                val env = subEnv.next()
                if (subEnv.isIdle()) {
                    subFrequency = 0f
                    break
                }
                val s = subOsc.next() * env * subMix * 0.5f
                buffer[i] = tanh(buffer[i] + s)
            }
        }
    }
}
