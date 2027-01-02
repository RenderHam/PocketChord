package com.renderham.pocketchord.audio

/**
 * Sound preset: waveform + ADSR + dual-osc / LFO / 2-op FM options.
 * [osc2Mix] 0 = single osc; >0 blends a detuned second oscillator.
 * [fmIndex] > 0 switches the oscillator to 2-op FM at [fmRatio].
 */
data class Preset(
    val name: String,
    val waveform: Waveform,
    val attack: Float,
    val decay: Float,
    val sustain: Float,
    val release: Float,
    val osc2Mix: Float = 0f,
    val osc2DetuneCents: Float = 7f,
    val lfoRateHz: Float = 5.5f,
    val lfoDepthCents: Float = 0f,
    /** True for the sentinel "Sample" sound — played by the Sampler, not the synth. */
    val isSample: Boolean = false,
    /** FM modulator:carrier frequency ratio (musical ratios, e.g. 1 or 2). */
    val fmRatio: Float = 1f,
    /** FM modulation index in cycles; 0 = plain [waveform]. */
    val fmIndex: Float = 0f,
) {
    companion object {
        val FACTORY = listOf(
            Preset("Soft", Waveform.SINE, 0.02f, 0.10f, 0.75f, 0.20f),
            Preset("Organ", Waveform.TRIANGLE, 0.005f, 0.05f, 0.90f, 0.08f, osc2Mix = 0.35f, osc2DetuneCents = 5f),
            Preset("Brass", Waveform.SAW, 0.03f, 0.12f, 0.65f, 0.18f, osc2Mix = 0.55f, osc2DetuneCents = 12f),
            Preset("Pluck", Waveform.SQUARE, 0.002f, 0.15f, 0.15f, 0.12f),
            Preset("Pad", Waveform.SINE, 0.12f, 0.20f, 0.80f, 0.35f, osc2Mix = 0.5f, osc2DetuneCents = 8f, lfoDepthCents = 4f, lfoRateHz = 3.5f),
            Preset("Bass", Waveform.SAW, 0.005f, 0.20f, 0.50f, 0.10f, osc2Mix = 0.4f, osc2DetuneCents = -12f),
            Preset("Saw2", Waveform.SAW, 0.02f, 0.15f, 0.70f, 0.20f, osc2Mix = 0.7f, osc2DetuneCents = 14f),
            Preset("Vibra", Waveform.SINE, 0.03f, 0.10f, 0.75f, 0.25f, osc2Mix = 0.25f, osc2DetuneCents = 3f, lfoDepthCents = 18f, lfoRateHz = 5.5f),
            // Appended at the end so persisted factory indices keep their sounds.
            Preset("WURLI", Waveform.SINE, 0.004f, 0.35f, 0.45f, 0.22f, fmRatio = 1f, fmIndex = 0.65f),
            Preset("PIANO", Waveform.SINE, 0.002f, 0.55f, 0.30f, 0.30f, fmRatio = 2f, fmIndex = 1.1f),
        )

        /** Sound-menu entry for the mic take; ADSR/waveform unused (the Sampler plays it). */
        val SAMPLE = Preset("Sample", Waveform.SINE, 0.02f, 0.10f, 0.75f, 0.20f, isSample = true)
    }
}
