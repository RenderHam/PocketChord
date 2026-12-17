package com.renderham.pocketchord.audio

/**
 * Curated ADSR curves (hardware envelope presets).
 * [peak] is the attack ceiling — keep it near [sustain] for non-percussive
 * voices so chord presses do not spike ~2× above the held level.
 */
enum class EnvelopePreset(
    val label: String,
    val attack: Float,
    val decay: Float,
    val sustain: Float,
    val release: Float,
    val peak: Float,
) {
    TOUCH("TOUCH", 0.008f, 0.12f, 0.55f, 0.18f, 0.65f),
    PLUCK("PLUCK", 0.004f, 0.18f, 0.12f, 0.12f, 0.85f),
    SWELL("SWELL", 0.35f, 0.20f, 0.85f, 0.40f, 0.90f),
    LONG("LONG", 0.08f, 0.30f, 0.80f, 0.80f, 0.85f),
    SHORT("SHORT", 0.005f, 0.08f, 0.55f, 0.08f, 0.70f),
    SUSTAIN("SUSTAIN", 0.02f, 0.10f, 0.95f, 0.30f, 1.00f),
}

/** Joicing banks that re-map joystick directions (hardware Default / Extended / Chromatic / Borrow / OG). */
enum class VoicingBank(val label: String) {
    DEFAULT("Def"),
    EXTENDED("Ext"),
    CHROMATIC("Chr"),
    BORROW("Bor"),
    OG("OG"),
}
