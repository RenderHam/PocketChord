package com.renderham.pocketchord.audio

/** Curated ADSR curves (hardware envelope presets). */
enum class EnvelopePreset(
    val label: String,
    val attack: Float,
    val decay: Float,
    val sustain: Float,
    val release: Float,
) {
    TOUCH("TOUCH", 0.005f, 0.12f, 0.40f, 0.15f),
    PLUCK("PLUCK", 0.002f, 0.18f, 0.10f, 0.12f),
    SWELL("SWELL", 0.35f, 0.20f, 0.85f, 0.40f),
    LONG("LONG", 0.08f, 0.30f, 0.80f, 0.80f),
    SHORT("SHORT", 0.002f, 0.08f, 0.50f, 0.06f),
    SUSTAIN("SUSTAIN", 0.02f, 0.10f, 1.00f, 0.30f),
}

/** Joicing banks that re-map joystick directions (hardware Default / Extended / Chromatic / Borrow / OG). */
enum class VoicingBank(val label: String) {
    DEFAULT("Def"),
    EXTENDED("Ext"),
    CHROMATIC("Chr"),
    BORROW("Bor"),
    OG("OG"),
}
