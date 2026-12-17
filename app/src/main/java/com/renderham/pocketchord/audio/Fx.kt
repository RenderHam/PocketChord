package com.renderham.pocketchord.audio

import kotlin.math.PI
import kotlin.math.sin

/** Post-fx bank (hardware Sound menu → stick up). */
enum class FxType(val label: String) {
    OFF("Off"),
    DELAY("Delay"),
    CHORUS("Chorus"),
    BOTH("Dly+Cho"),
}

/** Mono feedback delay. */
class DelayFx(private val sampleRate: Int) {
    private val buf = FloatArray(sampleRate) // 1 s max
    private var w = 0

    var timeMs = 320f
    var feedback = 0.38f
    var mix = 0.32f

    fun process(x: Float): Float {
        val delaySamples = (timeMs * sampleRate / 1000f).toInt().coerceIn(1, buf.size - 1)
        val r = (w - delaySamples + buf.size) % buf.size
        val delayed = buf[r]
        buf[w] = x + delayed * feedback
        w = (w + 1) % buf.size
        return x * (1f - mix) + delayed * mix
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

/** Runs the active [FxType] over a rendered block. Safe to change type mid-stream. */
class FxProcessor(sampleRate: Int) {
    val delay = DelayFx(sampleRate)
    val chorus = ChorusFx(sampleRate)

    @Volatile
    var type: FxType = FxType.OFF

    fun process(buffer: FloatArray) {
        when (type) {
            FxType.OFF -> Unit
            FxType.DELAY -> for (i in buffer.indices) buffer[i] = delay.process(buffer[i])
            FxType.CHORUS -> for (i in buffer.indices) buffer[i] = chorus.process(buffer[i])
            FxType.BOTH -> for (i in buffer.indices) {
                buffer[i] = chorus.process(buffer[i])
                buffer[i] = delay.process(buffer[i])
            }
        }
    }

    fun reset() {
        delay.reset()
        chorus.reset()
    }
}
