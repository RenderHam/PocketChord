package com.renderham.pocketchord.audio

import java.util.Arrays
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 12-band vocoder: [analyze] turns a mic window into per-band gains
 * (voice gate + attack/release smoothing + an adaptive room-noise floor),
 * [process] rescales the carrier's spectrum to match and mixes in band-
 * filtered noise for consonants — the classic talk-box effect.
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

    /** Consonant-noise mix, 0..1 — the manual's Noise Level (default 100%). */
    @Volatile var noiseAmount: Float = 1f
        private set

    // State-variable filter states (low/band pairs) per band.
    private val aLow = FloatArray(bandCount)
    private val aBand = FloatArray(bandCount)
    private val sLow = FloatArray(bandCount)
    private val sBand = FloatArray(bandCount)
    private val nLow = FloatArray(bandCount)
    private val nBand = FloatArray(bandCount)

    private val gainLock = Any()
    private val gains = FloatArray(bandCount)

    @Volatile
    var gateOpen: Boolean = false
        private set

    // Learned room-noise level (analyze side, under gainLock): lets a steady
    // background open the gate at first, then gates it out once it's learned.
    private var noiseFloor = 0f
    private var rngState = 0x2545F491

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
     * [releaseMs] 1–200 (default 25), [noiseLevel] 0–100 (default 100 —
     * "starts high, for clear consonants"). Values are clamped to the manual's
     * ranges; formant/Q additionally stay inside the filter's stable region.
     */
    fun configure(
        formantSemitones: Int,
        q: Float,
        gateMidi: Int,
        attackMs: Float,
        releaseMs: Float,
        noiseLevel: Int = 100,
    ) {
        formantShift = 2f.pow(formantSemitones.coerceIn(-12, 12) / 12f)
        bandQ = q.coerceIn(0.5f, 3f)
        gateThreshold = (gateMidi.coerceIn(0, 127) * (GATE_RMS / 31f)).coerceAtLeast(0.0001f)
        attackCoef = coefFor(attackMs.coerceIn(0.5f, 50f))
        releaseCoef = coefFor(releaseMs.coerceIn(1f, 200f))
        noiseAmount = noiseLevel.coerceIn(0, 100) / 100f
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

    /** Learned room-noise RMS — copied out under a lock (tests). */
    fun noiseFloorCopy(): Float = synchronized(gainLock) { noiseFloor }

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
            // The manual's gate "adapts to room noise on its own": the setting
            // is the floor's minimum, and the learned room level rides on top
            // of it (×NOISE_MARGIN) once we've had time to listen.
            val effGate = maxOf(gate, noiseFloor * NOISE_MARGIN)
            gateOpen = if (gateOpen) level >= effGate * GATE_CLOSE_RATIO else level >= effGate
            // Floor update: falls fast when the room goes quiet, creeps up
            // while closed (learning the room), and almost never while open —
            // so a held voice can't be learned away as noise.
            noiseFloor = when {
                level < noiseFloor -> noiseFloor + (level - noiseFloor) * FLOOR_DOWN
                gateOpen -> noiseFloor + (level - noiseFloor) * FLOOR_UP_OPEN
                else -> noiseFloor + (level - noiseFloor) * FLOOR_UP_CLOSED
            }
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

    /** Scale the carrier's bands by the latest gains, in place, plus consonant noise. */
    fun process(buf: FloatArray) {
        if (scratch.size < buf.size) scratch = FloatArray(buf.size)
        buf.copyInto(scratch, 0, 0, buf.size)
        val qBase = 1f / bandQ
        val noise = noiseAmount * NOISE_SCALE
        synchronized(gainLock) {
            for (b in 0 until bandCount) {
                val gain = gains[b]
                var low = sLow[b]
                var band = sBand[b]
                var nlow = nLow[b]
                var nband = nBand[b]
                val fb = fOf(b)
                val q = qBase
                for (i in buf.indices) {
                    low += fb * band
                    val high = scratch[i] - low - q * band
                    band += fb * high
                    var hiss = 0f
                    if (noise > 0f) {
                        // Band-passed white noise rides the same gains as the
                        // carrier: sibilance only where the voice is speaking.
                        nlow += fb * nband
                        val nhigh = white() - nlow - q * nband
                        nband += fb * nhigh
                        hiss = nband * noise
                    }
                    val sig = (band + hiss) * gain
                    if (b == 0) buf[i] = sig else buf[i] += sig
                }
                sLow[b] = low
                sBand[b] = band
                nLow[b] = nlow
                nBand[b] = nband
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
            Arrays.fill(nLow, 0f)
            Arrays.fill(nBand, 0f)
            gateOpen = false
            // noiseFloor deliberately survives: it's knowledge of the room.
        }
    }

    /** Next xorshift32 sample in −1..1 — the consonant-noise source. */
    private fun white(): Float {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        return x / 2147483648f
    }

    companion object {
        /** Band Q: 1.0 = balanced tracking (manual default). */
        const val BAND_Q = 1f

        /** Mic RMS gate threshold at the manual's default gate (MIDI 31). */
        const val GATE_RMS = 0.015f

        /** Hysteresis: once open, gate stays open until level drops below this ratio. */
        const val GATE_CLOSE_RATIO = 0.66f

        /** Noise Level at 100% → band noise ~−17 dB under the carrier (calibrated). */
        const val NOISE_SCALE = 0.4f

        /** Learned room floor raises the effective gate to this multiple of itself. */
        const val NOISE_MARGIN = 2f

        /** Floor falls this fast when the room goes quieter than what we learned. */
        const val FLOOR_DOWN = 0.1f

        /** Floor learns the room this fast while the gate is closed. */
        const val FLOOR_UP_CLOSED = 0.01f

        /** Floor creep while open — slow enough that a held voice survives minutes. */
        const val FLOOR_UP_OPEN = 0.001f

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
