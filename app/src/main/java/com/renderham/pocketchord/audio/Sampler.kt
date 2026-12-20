package com.renderham.pocketchord.audio

import kotlin.math.exp

/**
 * Mono sample playback with linear-interpolation resampling and short
 * ramps (no clicks). The take is stored at its original pitch;
 * [baseFreq] is the detected f0 — playback rate-shifts from there.
 */
class Sampler(private val sampleRate: Int = 44_100) {
    private var data = FloatArray(0)
    var baseFreq: Float = 0f
        private set
    val loaded: Boolean get() = data.isNotEmpty()

    private var pos = 0.0
    private var rate = 1.0
    private var level = 0f
    private var active = false

    fun load(samples: FloatArray, f0: Float) {
        data = samples.copyOf()
        baseFreq = f0
    }

    fun clear() {
        data = FloatArray(0)
        baseFreq = 0f
        active = false
        level = 0f
    }

    fun noteOn(freq: Float) {
        if (!loaded || baseFreq <= 0f || freq <= 0f) return
        pos = 0.0
        rate = (freq / baseFreq).toDouble()
        level = 0f // clean attack ramp
        active = true
    }

    fun noteOff() {
        active = false
    }

    /** Mix the voice into [buf] (additive — the synth may be silent). */
    fun render(buf: FloatArray) {
        if (!loaded) return
        val atk = 1f - exp(-1f / (ATTACK_S * sampleRate))
        val rel = 1f - exp(-1f / (RELEASE_S * sampleRate))
        for (i in buf.indices) {
            val goal = if (active) 1f else 0f
            level += (goal - level) * if (active) atk else rel
            val i0 = pos.toInt()
            val s = when {
                i0 + 1 < data.size -> {
                    val frac = (pos - i0).toFloat()
                    data[i0] + (data[i0 + 1] - data[i0]) * frac
                }
                i0 < data.size -> {
                    // Natural end: hold the last sample so the release ramps smoothly.
                    active = false
                    data[i0]
                }
                else -> {
                    active = false
                    0f
                }
            }
            if (active) pos += rate
            buf[i] += s * level
            if (!active && level < 0.0005f) {
                level = 0f
                return
            }
        }
    }

    companion object {
        const val ATTACK_S = 0.005f
        const val RELEASE_S = 0.015f
    }
}
