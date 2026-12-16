package com.renderham.pocketchord.audio

/** Sound preset: waveform + ADSR. Six factory voices (PLAN Phase 3). */
data class Preset(
    val name: String,
    val waveform: Waveform,
    val attack: Float,
    val decay: Float,
    val sustain: Float,
    val release: Float,
) {
    companion object {
        val FACTORY = listOf(
            Preset("Soft", Waveform.SINE, 0.02f, 0.10f, 0.75f, 0.20f),
            Preset("Organ", Waveform.TRIANGLE, 0.005f, 0.05f, 0.90f, 0.08f),
            Preset("Brass", Waveform.SAW, 0.03f, 0.12f, 0.65f, 0.18f),
            Preset("Pluck", Waveform.SQUARE, 0.002f, 0.15f, 0.15f, 0.12f),
            Preset("Pad", Waveform.SINE, 0.12f, 0.20f, 0.80f, 0.35f),
            Preset("Bass", Waveform.SAW, 0.005f, 0.20f, 0.50f, 0.10f),
        )
    }
}
