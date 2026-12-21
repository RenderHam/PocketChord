package com.renderham.pocketchord.audio

/**
 * ADSR envelope presets with the hardware manual's A/D/S/R times, declared in the
 * device's cycle order: LONG → SHORT → SWELL → PLUCK → TOUCH → SUSTAIN → KEYS.
 * [peak] is the attack ceiling — kept near [sustain] for non-percussive voices so
 * chord presses do not spike ~2× above the held level.
 */
enum class EnvelopePreset(
    val label: String,
    val attack: Float,
    val decay: Float,
    val sustain: Float,
    val release: Float,
    val peak: Float,
) {
    LONG("LONG", 0.800f, 1.000f, 0.70f, 2.000f, 0.85f),
    SHORT("SHORT", 0.100f, 0.100f, 1.00f, 1.000f, 1.00f),
    SWELL("SWELL", 0.800f, 0.300f, 0.80f, 2.000f, 0.95f),
    PLUCK("PLUCK", 0.005f, 0.080f, 0.00f, 0.180f, 0.85f),
    TOUCH("TOUCH", 0.025f, 0.260f, 0.66f, 0.050f, 0.85f),
    SUSTAIN("SUSTAIN", 0.200f, 0.300f, 0.85f, 3.000f, 1.00f),
    KEYS("KEYS", 0.005f, 1.200f, 0.55f, 0.700f, 0.80f),
}
