package com.renderham.pocketchord.audio

import kotlin.math.PI
import kotlin.math.sin

/** Post-fx bank (hardware Sound menu → stick up). */
enum class FxType(val label: String) {
    OFF("Off"),
    DELAY("Delay"),
    CHORUS("Chorus"),
    REVERB("Reverb"),
    LPF("LPF"),
    BOTH("Dly+Cho"),
    FLANGER("Flang"),
    TREMOLO("Trem"),
    DRIVE("Drive"),
}

/** Mono feedback delay. */
class DelayFx(private val sampleRate: Int) {
    private val buf = FloatArray(sampleRate) // 1 s max
    private var w = 0

    var timeMs = 320f
    var feedback = 0.38f
    var mix = 0.32f
    /** Momentary performance delay-throw depth 0..1 (Phase 43), set per block. */
    var momentary = 0f

    fun process(x: Float): Float = processInternal(x, momentaryOnly = false)

    /** Momentary-only throw layered over another FX: wet fades to exact dry at 0. */
    fun processMomentary(x: Float): Float = processInternal(x, momentaryOnly = true)

    private fun processInternal(x: Float, momentaryOnly: Boolean): Float {
        val m = momentary.coerceIn(0f, 1f)
        val fb = when {
            momentaryOnly -> (m * THROW_FEEDBACK).coerceIn(0f, MAX_FEEDBACK)
            m > 0f -> (feedback + (maxOf(feedback, THROW_FEEDBACK) - feedback) * m)
                .coerceIn(0f, MAX_FEEDBACK)
            else -> feedback
        }
        val mx = when {
            momentaryOnly -> m * THROW_MIX
            m > 0f -> (mix + (maxOf(mix, THROW_MIX) - mix) * m).coerceIn(0f, 1f)
            else -> mix
        }
        val delaySamples = (timeMs * sampleRate / 1000f).toInt().coerceIn(1, buf.size - 1)
        val r = (w - delaySamples + buf.size) % buf.size
        val delayed = buf[r]
        buf[w] = x + delayed * fb
        w = (w + 1) % buf.size
        return x * (1f - mx) + delayed * mx
    }

    private companion object {
        const val THROW_FEEDBACK = 0.82f
        const val THROW_MIX = 0.68f
        const val MAX_FEEDBACK = 0.9f
    }

    fun reset() {
        buf.fill(0f)
        w = 0
    }
}

/** Mono chorus: short modulated delay, mixed with dry. */
class ChorusFx(private val sampleRate: Int) {
    private val buf = FloatArray(sampleRate / 5) // 200 ms
    private var w = 0
    private var phase = 0.0

    var rateHz = 0.6f
    var depthMs = 4.5f
    var mix = 0.45f

    fun process(x: Float): Float {
        buf[w] = x
        phase += 2.0 * PI * rateHz / sampleRate
        if (phase > 2.0 * PI) phase -= 2.0 * PI
        val baseMs = 18f
        val ms = baseMs + depthMs * sin(phase).toFloat()
        val delaySamples = (ms * sampleRate / 1000f).toInt().coerceIn(1, buf.size - 1)
        val r = (w - delaySamples + buf.size) % buf.size
        val wet = buf[r]
        w = (w + 1) % buf.size
        return x * (1f - mix) + wet * mix
    }

    fun reset() {
        buf.fill(0f)
        w = 0
        phase = 0.0
    }
}

/**
 * Schroeder-style mono reverb: parallel damped combs → series allpasses.
 * Tuned for a small room; pure Kotlin (unit-testable).
 */
class ReverbFx(private val sampleRate: Int) {
    private class Comb(size: Int, private val feedback: Float, private val damp: Float) {
        private val buf = FloatArray(size)
        private var i = 0
        private var store = 0f

        fun process(x: Float): Float {
            val out = buf[i]
            store = out * (1f - damp) + store * damp
            buf[i] = x + store * feedback
            i = (i + 1) % buf.size
            return out
        }

        fun reset() {
            buf.fill(0f)
            i = 0
            store = 0f
        }
    }

    private class AllPass(size: Int, private val feedback: Float) {
        private val buf = FloatArray(size)
        private var i = 0

        fun process(x: Float): Float {
            val bufOut = buf[i]
            val out = -x + bufOut
            buf[i] = x + bufOut * feedback
            i = (i + 1) % buf.size
            return out
        }

        fun reset() {
            buf.fill(0f)
            i = 0
        }
    }

    private fun scale(n: Int): Int = (n * sampleRate / 44_100).coerceAtLeast(1)

    private val combs = listOf(
        Comb(scale(1116), 0.84f, 0.28f),
        Comb(scale(1188), 0.83f, 0.28f),
        Comb(scale(1277), 0.82f, 0.28f),
        Comb(scale(1356), 0.81f, 0.28f),
        Comb(scale(1422), 0.80f, 0.28f),
        Comb(scale(1491), 0.79f, 0.28f),
    )
    private val allPasses = listOf(
        AllPass(scale(556), 0.5f),
        AllPass(scale(441), 0.5f),
        AllPass(scale(341), 0.5f),
        AllPass(scale(225), 0.5f),
    )

    var mix = 0.4f

    fun process(x: Float): Float {
        var acc = 0f
        for (c in combs) acc += c.process(x)
        acc /= combs.size
        for (a in allPasses) acc = a.process(acc)
        return x * (1f - mix) + acc * mix
    }

    fun reset() {
        combs.forEach { it.reset() }
        allPasses.forEach { it.reset() }
    }
}

/** One-pole low-pass filter (softens highs — hardware LPF). */
class LpfFx(private val sampleRate: Int = 44_100) {
    /** 0..1 — higher = brighter (more open). */
    var cutoff = 0.35f
    /** Filter LFO (blueprint §3B): sweep rate in Hz; 0 = static cutoff. */
    var lfoRateHz = 0f
    /** Filter LFO depth 0..1 — how far the sweep opens [cutoff] toward fully open. */
    var lfoDepth = 0f
    /** Momentary performance LPF-sweep depth 0..1 (Phase 43), set per block. */
    var momentary = 0f
    private var y = 0f
    private var phase = 0.0

    fun process(x: Float): Float = processInternal(x, openBase = false)

    /** Momentary-only sweep layered over another FX: opens back to exact dry at 0. */
    fun processMomentary(x: Float): Float = processInternal(x, openBase = true)

    private fun processInternal(x: Float, openBase: Boolean): Float {
        var c = if (openBase) 1f else cutoff
        if (lfoDepth > 0f && lfoRateHz > 0f) {
            phase += 2.0 * Math.PI * lfoRateHz / sampleRate
            if (phase > 2.0 * Math.PI) phase -= 2.0 * Math.PI
            val lfo = (0.5 + 0.5 * kotlin.math.sin(phase)).toFloat()
            c += (1f - c) * lfoDepth * lfo
        }
        val m = momentary
        if (m > 0f) c *= 1f - m.coerceIn(0f, 1f)
        c = c.coerceIn(0.01f, 1f)
        y += c * (x - y)
        return y
    }

    fun reset() {
        y = 0f
        phase = 0.0
    }
}

/** Flanger: short modulated delay mixed with dry. */
class FlangerFx(private val sampleRate: Int) {
    private val buf = FloatArray((sampleRate * 0.02).toInt().coerceAtLeast(64)) // 20 ms max
    private var w = 0
    private var phase = 0.0

    var rateHz = 0.25f
    var depth = 0.6f // 0..1
    var mix = 0.5f

    fun process(x: Float): Float {
        phase += 2.0 * Math.PI * rateHz / sampleRate
        if (phase > 2.0 * Math.PI) phase -= 2.0 * Math.PI
        val lfo = (0.5 + 0.5 * kotlin.math.sin(phase)).toFloat()
        val delayMs = 1f + depth * 4f * lfo // 1–5 ms
        val delaySamples = (delayMs * sampleRate / 1000f).toInt().coerceIn(1, buf.size - 1)
        buf[w] = x
        val r = (w - delaySamples + buf.size) % buf.size
        val out = x * (1f - mix) + buf[r] * mix
        w = (w + 1) % buf.size
        return out
    }

    fun reset() {
        buf.fill(0f)
        w = 0
        phase = 0.0
    }
}

/** Amplitude tremolo. */
class TremoloFx(private val sampleRate: Int) {
    var rateHz = 5f
    var depth = 0.5f // 0..1
    private var phase = 0.0

    fun process(x: Float): Float {
        phase += 2.0 * Math.PI * rateHz / sampleRate
        if (phase > 2.0 * Math.PI) phase -= 2.0 * Math.PI
        val lfo = (0.5 + 0.5 * kotlin.math.sin(phase)).toFloat()
        val gain = 1f - depth * (1f - lfo)
        return x * gain
    }

    fun reset() {
        phase = 0.0
    }
}

/** Soft-clip drive / saturation. */
class DriveFx {
    /** 1..8 — higher = more gain into the clipper. */
    var amount = 2.5f
    var mix = 0.7f

    fun process(x: Float): Float {
        val g = amount.coerceIn(1f, 8f)
        val driven = kotlin.math.tanh(x * g)
        return x * (1f - mix) + driven * mix
    }

    fun reset() = Unit
}

/** Runs the active [FxType] over a rendered block. Safe to change type mid-stream. */
class FxProcessor(sampleRate: Int) {
    val delay = DelayFx(sampleRate)
    val chorus = ChorusFx(sampleRate)
    val reverb = ReverbFx(sampleRate)
    val lpf = LpfFx(sampleRate)
    val flanger = FlangerFx(sampleRate)
    val tremolo = TremoloFx(sampleRate)
    val drive = DriveFx()

    @Volatile
    var type: FxType = FxType.OFF

    private var momentaryDelayActive = false

    fun process(buffer: FloatArray) {
        when (type) {
            FxType.OFF -> Unit
            FxType.DELAY -> for (i in buffer.indices) buffer[i] = delay.process(buffer[i])
            FxType.CHORUS -> for (i in buffer.indices) buffer[i] = chorus.process(buffer[i])
            FxType.REVERB -> for (i in buffer.indices) buffer[i] = reverb.process(buffer[i])
            FxType.LPF -> for (i in buffer.indices) buffer[i] = lpf.process(buffer[i])
            FxType.BOTH -> for (i in buffer.indices) {
                buffer[i] = chorus.process(buffer[i])
                buffer[i] = delay.process(buffer[i])
            }
            FxType.FLANGER -> for (i in buffer.indices) buffer[i] = flanger.process(buffer[i])
            FxType.TREMOLO -> for (i in buffer.indices) buffer[i] = tremolo.process(buffer[i])
            FxType.DRIVE -> for (i in buffer.indices) buffer[i] = drive.process(buffer[i])
        }
        // Momentary performance FX (Phase 43) layer on top of the selected bank
        // effect while held; released envelopes drop back to exactly dry/base.
        val typeHasDelay = type == FxType.DELAY || type == FxType.BOTH
        if (delay.momentary > 0f && !typeHasDelay) {
            for (i in buffer.indices) buffer[i] = delay.processMomentary(buffer[i])
            momentaryDelayActive = true
        } else if (momentaryDelayActive) {
            momentaryDelayActive = false
            if (!typeHasDelay) delay.reset()
        }
        if (lpf.momentary > 0f && type != FxType.LPF) {
            for (i in buffer.indices) buffer[i] = lpf.processMomentary(buffer[i])
        }
    }

    fun reset() {
        delay.reset()
        chorus.reset()
        reverb.reset()
        lpf.reset()
        flanger.reset()
        tremolo.reset()
        drive.reset()
        momentaryDelayActive = false
    }
}

/**
 * Momentary performance FX envelopes (Phase 43) for the yellow pads 2/4/6:
 * 2 = LPF sweep, 4 = pitch riser, 6 = delay throw. Advanced once per audio
 * block on the render thread (control rate, allocation-free).
 */
class MomentaryFx {
    private var lpfHeld = false
    private var pitchHeld = false
    private var delayHeld = false

    private var lpfPhase = 0f
    private var lpfRaw = 0f
    private var pitchRaw = 0f
    private var delayRaw = 0f

    /** Per-block FX depths 0..1 after the shared sum cap; 0 = exactly dry. */
    var lpf = 0f
        private set
    var pitch = 0f
        private set
    var delay = 0f
        private set

    /** Pitch riser offset in semitones, bounded by [MAX_PITCH_SEMITONES]. */
    val pitchSemitones: Float
        get() = pitch * MAX_PITCH_SEMITONES

    /** Combined held depth, capped at [MAX_SUM]. */
    val total: Float
        get() = lpf + pitch + delay

    /** Pad press/release for degrees 2 (LPF), 4 (pitch), 6 (delay). */
    fun setHeld(degree: Int, held: Boolean) {
        when (degree) {
            2 -> {
                if (held && !lpfHeld) lpfPhase = 0f
                lpfHeld = held
            }
            4 -> pitchHeld = held
            6 -> delayHeld = held
        }
    }

    /** Advance all envelopes by one audio block. Render thread only. */
    fun advance(blockSeconds: Float) {
        val dt = blockSeconds.coerceAtLeast(0f)
        val releaseStep = dt / RELEASE_SECONDS
        val attackStep = dt / ATTACK_SECONDS

        if (lpfHeld) {
            lpfPhase += dt / LPF_SWEEP_SECONDS
            lpfRaw = when {
                lpfPhase >= 1f -> 0f
                lpfPhase < LPF_DOWN_POS -> lpfPhase / LPF_DOWN_POS
                else -> 1f - (lpfPhase - LPF_DOWN_POS) / (1f - LPF_DOWN_POS)
            }
        } else if (lpfRaw > 0f) {
            lpfRaw = (lpfRaw - releaseStep).coerceAtLeast(0f)
        }

        if (pitchHeld) {
            pitchRaw = (pitchRaw + dt / PITCH_RAMP_SECONDS).coerceAtMost(1f)
        } else if (pitchRaw > 0f) {
            pitchRaw = (pitchRaw - releaseStep).coerceAtLeast(0f)
        }

        if (delayHeld) {
            delayRaw = (delayRaw + attackStep).coerceAtMost(1f)
        } else if (delayRaw > 0f) {
            delayRaw = (delayRaw - releaseStep).coerceAtLeast(0f)
        }

        val rawSum = lpfRaw + pitchRaw + delayRaw
        val scale = if (rawSum > MAX_SUM) MAX_SUM / rawSum else 1f
        lpf = lpfRaw * scale
        pitch = pitchRaw * scale
        delay = delayRaw * scale
    }

    fun reset() {
        lpfHeld = false
        pitchHeld = false
        delayHeld = false
        lpfPhase = 0f
        lpfRaw = 0f
        pitchRaw = 0f
        delayRaw = 0f
        lpf = 0f
        pitch = 0f
        delay = 0f
    }

    companion object {
        /** Release ramp time; envelopes hit exactly 0 well inside ~100 ms. */
        const val RELEASE_SECONDS = 0.06f
        const val ATTACK_SECONDS = 0.04f
        const val LPF_SWEEP_SECONDS = 0.50f
        const val LPF_DOWN_POS = 0.3f
        const val PITCH_RAMP_SECONDS = 0.60f
        const val MAX_PITCH_SEMITONES = 12f
        const val MAX_SUM = 1.5f
    }
}
