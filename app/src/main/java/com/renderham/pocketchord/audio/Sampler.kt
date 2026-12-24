package com.renderham.pocketchord.audio

import kotlin.math.exp

/**
 * Polyphonic sample playback with linear-interpolation resampling and short
 * ramps (no clicks). The take is stored at its original pitch; [baseFreq]
 * is the detected f0 — playback rate-shifts from there. Up to [VOICES]
 * simultaneous notes (chords), oldest voice stolen when full.
 */
class Sampler(private val sampleRate: Int = 44_100) {
    private var data = FloatArray(0)
    var baseFreq: Float = 0f
        private set
    val loaded: Boolean get() = data.isNotEmpty()
    val activeVoices: Int get() = voices.count { it.active || it.level > 0f }

    private class Voice {
        var pos = 0.0
        var rate = 1.0
        var level = 0f
        var goal = 0f
        var active = false
        var freq = 0f
        var age = 0L
    }

    private val voices = Array(VOICES) { Voice() }
    private var ageCounter = 0L

    fun load(samples: FloatArray, f0: Float) {
        data = samples.copyOf()
        baseFreq = f0
        releaseAll()
    }

    fun clear() {
        data = FloatArray(0)
        baseFreq = 0f
        releaseAll()
    }

    fun noteOn(freq: Float, velocity: Float = 1f) {
        if (!loaded || baseFreq <= 0f || freq <= 0f) return
        val v = voices.firstOrNull { it.active && it.freq == freq }
            ?: voices.firstOrNull { !it.active && it.level == 0f }
            ?: voices.minBy { it.age } // steal the oldest
        v.pos = 0.0
        v.rate = (freq / baseFreq).toDouble()
        v.freq = freq
        v.level = 0f
        v.goal = velocity.coerceIn(0f, 1f)
        v.active = true
        v.age = ageCounter++
    }

    fun noteOff(freq: Float) {
        for (v in voices) {
            if (v.active && v.freq == freq) {
                v.active = false
                v.goal = 0f
            }
        }
    }

    fun noteOff() = releaseAll()

    private fun releaseAll() {
        for (v in voices) {
            v.active = false
            v.goal = 0f
        }
    }

    /** Mix the voices into [buf] (additive — the synth may be silent). */
    fun render(buf: FloatArray) {
        if (!loaded) return
        val atk = 1f - exp(-1f / (ATTACK_S * sampleRate))
        val rel = 1f - exp(-1f / (RELEASE_S * sampleRate))
        for (i in buf.indices) {
            var mix = 0f
            var alive = false
            for (v in voices) {
                if (v.level == 0f && !v.active) continue
                val goal = if (v.active) v.goal else 0f
                v.level += (goal - v.level) * if (v.active) atk else rel
                val i0 = v.pos.toInt()
                val s = when {
                    i0 + 1 < data.size -> {
                        val frac = (v.pos - i0).toFloat()
                        data[i0] + (data[i0 + 1] - data[i0]) * frac
                    }
                    i0 < data.size -> {
                        // Natural end: hold the last sample so the release ramps smoothly.
                        v.active = false
                        v.goal = 0f
                        data[i0]
                    }
                    else -> {
                        v.active = false
                        v.goal = 0f
                        0f
                    }
                }
                if (v.active) v.pos += v.rate
                mix += s * v.level
                if (v.active || v.level >= 0.0005f) {
                    alive = true
                } else {
                    v.level = 0f
                }
            }
            buf[i] += mix
            if (!alive) return
        }
    }

    companion object {
        const val VOICES = 8
        const val ATTACK_S = 0.005f
        const val RELEASE_S = 0.015f
    }
}
