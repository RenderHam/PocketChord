package com.renderham.pocketchord.audio

import java.util.Arrays
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 12-band vocoder: [analyze] turns a mic window into per-band gains
 * (voice gate + attack/release smoothing), [process] rescales the
 * carrier's spectrum to match — the classic talk-box effect.
 * Pure DSP — unit-testable. Parameters are set once via [configure].
 */
class Vocoder(private val sampleRate: Int = 44_100) {
    val bandCount = 12

    /** Band center frequencies (Hz) — formant shift multiplies these. */
    private val fc = FloatArray(bandCount)

    // Manual vocoder parameters (volatile: set from UI, read on audio thread).
    @Volatile var formantShift: Float = 1f
        private set
    @Volatile var bandQ: Float = BAND_Q
        private set
    @Volatile var gateThreshold: Float = GATE_RMS
        private set
    @Volatile var attackCoef: Float = ATTACK
        private set
    @Volatile var releaseCoef: Float = RELEASE
        private set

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
            fc[b] = freq.toFloat()
            freq *= ratio
        }
    }

    /**
     * Apply the manual's vocoder parameters (Companion-App ranges):
     * [formantSemitones] −12..+12 (default 0), [q] band Q 0.5–3.0 (default 1.0),
     * [gateMidi] 0–127 (default 31), [attackMs] 0.5–50 (default 2),
     * [releaseMs] 1–200 (default 25). Values are clamped to the manual's
     * ranges; formant/Q additionally stay inside the filter's stable region.
     */
    fun configure(formantSemitones: Int, q: Float, gateMidi: Int, attackMs: Float, releaseMs: Float) {
        formantShift = 2f.pow(formantSemitones.coerceIn(-12, 12) / 12f)
        bandQ = q.coerceIn(0.5f, 3f)
        gateThreshold = (gateMidi.coerceIn(0, 127) * (GATE_RMS / 31f)).coerceAtLeast(0.0001f)
        attackCoef = coefFor(attackMs.coerceIn(0.5f, 50f))
        releaseCoef = coefFor(releaseMs.coerceIn(1f, 200f))
    }

    /** SVF coefficient for band [b] at the current formant shift. */
    private fun fOf(b: Int): Float {
        // Cap the shifted center: keeps the Chamberlin SVF stable across the
        // full manual range (±12 st, Q 0.5–3) — verified by Jury's criteria.
        val hz = (fc[b] * formantShift).coerceAtMost(MAX_BAND_HZ)
        return (2.0 * sin(PI * hz / sampleRate)).toFloat()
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
        val gate = gateThreshold
        val atk = attackCoef
        val rel = releaseCoef
        val qBase = 1f / bandQ
        synchronized(gainLock) {
            gateOpen = if (gateOpen) level >= gate * GATE_CLOSE_RATIO else level >= gate
            for (b in 0 until bandCount) {
                var sumSq = 0f
                var low = aLow[b]
                var band = aBand[b]
                val fb = fOf(b)
                val q = qBase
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
                val coef = if (target > gains[b]) atk else rel
                gains[b] += (target - gains[b]) * coef
            }
        }
    }

    /** Scale the carrier's bands by the latest gains, in place. */
    fun process(buf: FloatArray) {
        if (scratch.size < buf.size) scratch = FloatArray(buf.size)
        buf.copyInto(scratch, 0, 0, buf.size)
        val qBase = 1f / bandQ
        synchronized(gainLock) {
            for (b in 0 until bandCount) {
                val gain = gains[b]
                var low = sLow[b]
                var band = sBand[b]
                val fb = fOf(b)
                val q = qBase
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

        /** Mic RMS gate threshold at the manual's default gate (MIDI 31). */
        const val GATE_RMS = 0.015f

        /** Hysteresis: once open, gate stays open until level drops below this ratio. */
        const val GATE_CLOSE_RATIO = 0.66f

        const val MAKEUP = 4f

        /** Manual attack default 2 ms — faster than one window, so ~instant. */
        const val ATTACK = 1f

        /** Manual release default 25 ms at the 23.2 ms window: 1 − e^(−23.2/25). */
        const val RELEASE = 0.6f

        /** Analysis window length (1024 samples @ 44.1 kHz). */
        const val WINDOW_MS = 23.22f

        /** Highest shifted band center the Chamberlin SVF stays stable at. */
        private const val MAX_BAND_HZ = 5500f

        /** Gain smoothing coefficient for a time constant in ms. */
        private fun coefFor(ms: Float): Float =
            (1f - exp(-WINDOW_MS / ms)).coerceIn(0.01f, 1f)
    }
}
