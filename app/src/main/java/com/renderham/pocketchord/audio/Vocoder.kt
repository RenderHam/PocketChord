package com.renderham.pocketchord.audio

import java.util.Arrays
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 12-band vocoder: [analyze] turns a mic window into per-band gains
 * (voice gate + attack/release smoothing), [process] rescales the
 * carrier's spectrum to match — the classic talk-box effect.
 * Pure DSP — unit-testable.
 */
class Vocoder(private val sampleRate: Int = 44_100) {
    val bandCount = 12

    private val f = FloatArray(bandCount) // SVF f = 2*sin(pi*fc/sr)
    private val q1 = FloatArray(bandCount) // 1/Q

    // State-variable filter states (low/band pairs) per band.
    private val aLow = FloatArray(bandCount)
    private val aBand = FloatArray(bandCount)
    private val sLow = FloatArray(bandCount)
    private val sBand = FloatArray(bandCount)

    private val gainLock = Any()
    private val gains = FloatArray(bandCount)

    @Volatile
    var gateOpen: Boolean = false
        private set

    private var scratch = FloatArray(0)

    init {
        val lo = 100.0
        val ratio = Math.pow(4000.0 / lo, 1.0 / (bandCount - 1))
        var freq = lo
        for (b in 0 until bandCount) {
            f[b] = (2.0 * sin(PI * freq / sampleRate)).toFloat()
            q1[b] = 1f / BAND_Q
            freq *= ratio
        }
    }

    /** Latest analysis gains (0..1) — copied out under a lock. */
    fun gainsCopy(): FloatArray = synchronized(gainLock) { gains.copyOf() }

    /** Analyze one mic window (~23 ms at 1024 samples): update band gains. */
    fun analyze(samples: FloatArray) {
        val n = samples.size
        if (n == 0) return
        var level = 0f
        for (s in samples) level += s * s
        level = sqrt(level / n)
        synchronized(gainLock) {
            gateOpen = if (gateOpen) level >= GATE_RMS * GATE_CLOSE_RATIO else level >= GATE_RMS
            for (b in 0 until bandCount) {
                var sumSq = 0f
                var low = aLow[b]
                var band = aBand[b]
                val fb = f[b]
                val q = q1[b]
                for (i in 0 until n) {
                    low += fb * band
                    val high = samples[i] - low - q * band
                    band += fb * high
                    sumSq += band * band
                }
                aLow[b] = low
                aBand[b] = band
                val rms = sqrt(sumSq / n)
                val target = if (gateOpen) 1f - exp(-rms * MAKEUP) else 0f
                val coef = if (target > gains[b]) ATTACK else RELEASE
                gains[b] += (target - gains[b]) * coef
            }
        }
    }

    /** Scale the carrier's bands by the latest gains, in place. */
    fun process(buf: FloatArray) {
        if (scratch.size < buf.size) scratch = FloatArray(buf.size)
        buf.copyInto(scratch, 0, 0, buf.size)
        synchronized(gainLock) {
            for (b in 0 until bandCount) {
                val gain = gains[b]
                var low = sLow[b]
                var band = sBand[b]
                val fb = f[b]
                val q = q1[b]
                for (i in buf.indices) {
                    low += fb * band
                    val high = scratch[i] - low - q * band
                    band += fb * high
                    if (b == 0) buf[i] = band * gain else buf[i] += band * gain
                }
                sLow[b] = low
                sBand[b] = band
            }
        }
    }

    /** Clear gains + filter memory (vocoder off, or mic went silent). */
    fun reset() {
        synchronized(gainLock) {
            Arrays.fill(gains, 0f)
            Arrays.fill(aLow, 0f)
            Arrays.fill(aBand, 0f)
            Arrays.fill(sLow, 0f)
            Arrays.fill(sBand, 0f)
            gateOpen = false
        }
    }

    companion object {
        /** Band Q: 1.0 = balanced tracking (manual default). */
        const val BAND_Q = 1f

        /** Mic RMS below this = hiss/breath → gate closes, output mutes. */
        const val GATE_RMS = 0.015f

        /** Hysteresis: once open, gate stays open until level drops below this ratio. */
        const val GATE_CLOSE_RATIO = 0.66f

        const val MAKEUP = 4f
        const val ATTACK = 0.9f
        const val RELEASE = 0.25f
    }
}
