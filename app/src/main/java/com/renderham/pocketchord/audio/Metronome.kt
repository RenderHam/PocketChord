package com.renderham.pocketchord.audio

import kotlin.math.PI
import kotlin.math.sin

/**
 * Blueprint §6A "track 7": the click channel. Sample-accurate against the
 * shared [BarClock] — [render] reconstructs the block-start position (the
 * looper advanced the clock sample-by-sample just before this call) so
 * clicks land exactly on the quarter-note grid, accent on the downbeat.
 *
 * Rendered *after* the looper's record tap: the click is heard in the mix
 * but never recorded into a take.
 */
class Metronome(private val sampleRate: Int) {

    /** Set from the engine command queue (S5); audio thread reads it. */
    @Volatile
    var on: Boolean = false

    /** Click level 0..1 (blueprint: track 7 has its own gain). */
    @Volatile
    var gain: Float = 0.5f

    /** Audio thread only: last quarter-step index seen (-1 = never). */
    private var lastStep = -1
    private var env = 0f
    private var phase = 0f
    private var freq = BEAT_HZ

    /** ~5 ms time constant: an audible click, gone within ~40 ms. */
    private val decay = Math.exp(-1.0 / (CLICK_MS * sampleRate / 1_000.0)).toFloat()

    /** Mix the click into [bufL]/[bufR] for this block. */
    fun render(bufL: FloatArray, bufR: FloatArray?, clock: BarClock) {
        if (!on) {
            env = 0f // switching off cuts any ringing click immediately
            return
        }
        val spb = clock.samplesPerBar
        if (!clock.running || spb <= 0f) return
        var pos = clock.pos - bufL.size
        while (pos < 0f) pos += spb
        for (i in bufL.indices) {
            pos += 1f
            if (pos >= spb) pos -= spb
            val step = ((pos / spb) * 16f).toInt()
            if (step != lastStep) {
                lastStep = step
                if (step % 4 == 0) {
                    phase = 0f
                    freq = if (step == 0) ACCENT_HZ else BEAT_HZ
                    env = if (step == 0) ACCENT_LVL else BEAT_LVL
                }
            }
            if (env > 1e-4f) {
                val s = sin(phase) * env * gain
                bufL[i] += s
                bufR?.let { it[i] += s }
                phase += (2.0 * PI * freq / sampleRate).toFloat()
                env *= decay
            }
        }
    }

    private companion object {
        const val ACCENT_HZ = 1_500f
        const val BEAT_HZ = 1_000f
        const val ACCENT_LVL = 0.5f
        const val BEAT_LVL = 0.3f
        const val CLICK_MS = 5f
    }
}
