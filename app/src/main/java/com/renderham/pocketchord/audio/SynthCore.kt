package com.renderham.pocketchord.audio

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Pure synth core: up to [maxVoices] dual-osc voices with ADSR + pitch LFO.
 * An optional [sampler] is layered underneath the voices (see [renderCore]).
 * Renders into float buffers — no Android dependencies (unit-testable).
 */
class SynthCore(
    val sampleRate: Int = 44_100,
    val maxVoices: Int = 8,
    var sampler: Sampler? = null,
) {
    private class Voice(
        val osc1: Oscillator,
        val osc2: Oscillator,
        val env: AdsrEnvelope,
        coreSampleRate: Int,
    ) {
        // Right-channel pair — always advanced so stereo can engage mid-note
        // without a phase jump; only rendered when the engine runs stereo.
        val osc1R = Oscillator(coreSampleRate)
        val osc2R = Oscillator(coreSampleRate)
        var active = false
        var frequency = 0f
        var currentFrequency = 0f
        var velocity = 1f
        var age = 0L
    }

    private val voices = Array(maxVoices) {
        Voice(Oscillator(sampleRate), Oscillator(sampleRate), AdsrEnvelope(sampleRate), sampleRate)
    }
    private var ageCounter = 0L

    /** Per-voice mix gain so N stacked notes stay under 1.0 before soft-clip. */
    private val voiceGain = 0.18f

    /** Max sample-to-sample jump on the master bus — softens clicks/bursts. */
    private val maxSlew = 0.12f
    private var prevOut = 0f
    private var prevOutR = 0f

    private var lfoPhase = 0f

    /** Portamento time in ms (0 = off). */
    var glideMs = 0f

    /** Momentary performance pitch offset in semitones (Phase 43, 0 = dry). */
    var pitchOffsetSemitones = 0f
        set(value) {
            val clamped = value.coerceIn(-MAX_PITCH_OFFSET_SEMITONES, MAX_PITCH_OFFSET_SEMITONES)
            if (field == clamped) return
            field = clamped
            for (v in voices) applyOscFreq(v)
        }

    /** Voices allowed to sound (device OSC menu: 8/4/2/1). Lowering it does not cut
     *  already-sounding voices — they release normally; new notes use the smaller pool. */
    var voiceLimit: Int = maxVoices
        set(value) {
            field = value.coerceIn(1, maxVoices)
        }

    /** Fine-tune attack override in seconds (device +wheel); null = preset value. */
    var envAttackSeconds: Float? = null
        set(value) {
            field = value
            for (v in voices) applyPreset(v)
        }

    /** Fine-tune release override in seconds (device +wheel); null = preset value. */
    var envReleaseSeconds: Float? = null
        set(value) {
            field = value
            for (v in voices) applyPreset(v)
        }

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
        v.osc1R.waveform = preset.waveform
        v.osc2R.waveform = preset.waveform
        v.osc1.fmRatio = preset.fmRatio
        v.osc2.fmRatio = preset.fmRatio
        v.osc1R.fmRatio = preset.fmRatio
        v.osc2R.fmRatio = preset.fmRatio
        v.osc1.fmIndex = preset.fmIndex
        v.osc2.fmIndex = preset.fmIndex
        v.osc1R.fmIndex = preset.fmIndex
        v.osc2R.fmIndex = preset.fmIndex
        val e = envelopeOverride
        if (e != null) {
            v.env.attack = e.attack
            v.env.decay = e.decay
            v.env.sustain = e.sustain
            v.env.release = e.release
            v.env.peak = e.peak
        } else {
            v.env.attack = preset.attack
            v.env.decay = preset.decay
            v.env.sustain = preset.sustain
            v.env.release = preset.release
            // Cap attack peak near sustain so factory presets cannot burst either.
            v.env.peak = minOf(1f, preset.sustain + 0.25f)
        }
        envAttackSeconds?.let { v.env.attack = it }
        envReleaseSeconds?.let { v.env.release = it }
    }

    private fun setVoiceFreq(v: Voice, frequency: Float) {
        v.frequency = frequency
        if (glideMs <= 0f || v.currentFrequency <= 0f || !v.active) {
            v.currentFrequency = frequency
        }
        applyOscFreq(v)
    }

    private fun momentaryPitchScale(): Float =
        if (pitchOffsetSemitones == 0f) 1f else 2f.pow(pitchOffsetSemitones / 12f)

    private fun applyOscFreq(v: Voice) {
        val detune = 2f.pow(preset.osc2DetuneCents / 1200f)
        val shift = momentaryPitchScale()
        v.osc1.frequency = v.currentFrequency * shift
        v.osc2.frequency = v.currentFrequency * detune * shift
        // Manual stereo: right side rides slightly sharp of center — the left
        // (and mono) path keeps the exact base frequency.
        v.osc1R.frequency = v.currentFrequency * shift * (1f + STEREO_DETUNE)
        v.osc2R.frequency = v.currentFrequency * detune * shift * (1f + STEREO_DETUNE)
    }

    /** Number of currently sounding (non-idle) voices. For tests. */
    fun activeVoices(): Int = voices.count { it.active && !it.env.isIdle() }

    fun noteOn(frequency: Float, velocity: Float = 1f) {
        // Pool is capped by voiceLimit; prefer an exact re-use, then a truly idle
        // voice, then the quietest active (not the oldest — stealing a loud
        // releasing voice causes a volume burst).
        val pool = voices.take(voiceLimit)
        val v = pool.firstOrNull { it.active && it.frequency == frequency && !it.env.isIdle() }
            ?: pool.firstOrNull { !it.active || it.env.isIdle() }
            ?: pool.minBy { it.env.level }

        val wasIdle = !v.active || v.env.isIdle() || v.env.level < 0.02f
        val freqChanged = v.frequency != frequency && v.active && !v.env.isIdle()

        setVoiceFreq(v, frequency)
        applyPreset(v)
        v.velocity = velocity.coerceIn(0f, 1f)

        if (wasIdle || freqChanged) {
            // Fresh start: silence first, then ramp — avoids stepping a loud old level.
            v.osc1.reset()
            v.osc2.reset()
            v.osc1R.reset()
            v.osc2R.reset()
            v.env.noteOnFromZero()
        } else {
            // Same note retriggered while still sounding — keep level, no click.
            v.env.noteOn()
        }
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
    fun render(buffer: FloatArray) = renderCore(buffer, null)

    /** Stereo pair: identical voice mix, right channel detuned (STEREO_DETUNE). */
    fun renderStereo(outL: FloatArray, outR: FloatArray) = renderCore(outL, outR)

    /**
     * Blend rule: a loaded [sampler] is rendered once per block and summed under
     * the synth voices at [HYBRID_LAYER_GAIN] (mono layer on both stereo
     * channels), before the shared tanh soft-clip and master slew. With no
     * synth voices the layer plays alone; final output stays in -1..1.
     */
    private fun renderCore(outL: FloatArray, outR: FloatArray?) {
        outL.fill(0f)
        outR?.fill(0f)
        val hybrid = if (sampler?.loaded == true) sampler else null
        if (hybrid != null) hybrid.render(outL)
        val layerGain = if (hybrid != null) HYBRID_LAYER_GAIN else 0f
        val mix = preset.osc2Mix.coerceIn(0f, 1f)
        val depthCents = preset.lfoDepthCents
        val lfoHz = preset.lfoRateHz
        val lfoInc = lfoHz / sampleRate
        val glideStep = if (glideMs > 0f) {
            1f / (glideMs * 0.001f * sampleRate).coerceAtLeast(1f)
        } else {
            1f
        }

        // S6 (F10/F12): the detune factor is a preset constant and the shared
        // pitch LFO only needs control-rate updates — compute both once per
        // block here instead of pow()/sin() per voice per sample below. The
        // per-voice frequency writes stay in the loop (cheap stores) so glide
        // interaction is unchanged.
        val detune = 2f.pow(preset.osc2DetuneCents / 1200f)
        val pitchShift = momentaryPitchScale()
        val pitchMod = if (depthCents > 0f) {
            2f.pow(sin(lfoPhase * 2.0 * PI).toFloat() * depthCents / 1200f) * pitchShift
        } else {
            pitchShift
        }
        lfoPhase += lfoInc * outL.size
        if (lfoPhase >= 1f) lfoPhase %= 1f

        for (i in outL.indices) {
            val layer = outL[i] * layerGain
            var sample = layer
            var sampleR = layer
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
                if (depthCents > 0f || pitchShift != 1f) {
                    v.osc1.frequency = v.currentFrequency * pitchMod
                    v.osc2.frequency = v.currentFrequency * detune * pitchMod
                    v.osc1R.frequency = v.currentFrequency * pitchMod * (1f + STEREO_DETUNE)
                    v.osc2R.frequency = v.currentFrequency * detune * pitchMod * (1f + STEREO_DETUNE)
                }
                var voice = v.osc1.next()
                var voiceR = v.osc1R.next()
                if (mix > 0f) {
                    voice += v.osc2.next() * mix
                    voice /= (1f + mix)
                    voiceR += v.osc2R.next() * mix
                    voiceR /= (1f + mix)
                }
                sample += voice * env * voiceGain * v.velocity
                sampleR += voiceR * env * voiceGain * v.velocity
            }
            outL[i] = tanh(sample)
            // Slew-limit the master so stacked note-ons cannot step into a burst.
            val d = outL[i] - prevOut
            outL[i] = prevOut + d.coerceIn(-maxSlew, maxSlew)
            prevOut = outL[i]
            if (outR != null) {
                outR[i] = tanh(sampleR)
                val dr = outR[i] - prevOutR
                outR[i] = prevOutR + dr.coerceIn(-maxSlew, maxSlew)
                prevOutR = outR[i]
            }
        }
    }

    companion object {
        /** Stereo spread: right oscillators ride this much sharp of center (~5 cents). */
        const val STEREO_DETUNE = 0.003f

        /** Sampler layer gain when blended under synth voices (see [renderCore]). */
        const val HYBRID_LAYER_GAIN = 0.5f

        /** Hard bound for the momentary pitch riser (Phase 43). */
        const val MAX_PITCH_OFFSET_SEMITONES = 12f
    }
}
