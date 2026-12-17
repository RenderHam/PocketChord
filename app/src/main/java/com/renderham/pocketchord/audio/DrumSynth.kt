package com.renderham.pocketchord.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** One-shot percussion voices mapped to the 7 chord keys (blueprint Drums mode). */
enum class DrumVoice(val label: String) {
    KICK("Kick"),
    SNARE("Snare"),
    HAT_CH("CH"),
    HAT_OH("OH"),
    CLAP("Clap"),
    TOM("Tom"),
    PERC("Perc"),
}

/** Selectable drum kits (Mode menu ↑/↓ in Drums mode). */
enum class DrumKit(val label: String) {
    CLASSIC("Classic"),
    ELECTRO("Electro"),
    ROOM("Room"),
}

/**
 * Procedural drum hits — pure Kotlin, no samples.
 * [trigger] renders a one-shot buffer; [mixInto] sums active hits into the master bus.
 */
class DrumSynth(private val sampleRate: Int) {
    private class Active(val samples: FloatArray, var pos: Int = 0, val gain: Float)

    private val active = ArrayList<Active>(8)

    fun trigger(voice: DrumVoice, kit: DrumKit, velocity: Float = 1f) {
        val samples = renderHit(voice, kit, sampleRate)
        active.add(Active(samples, 0, velocity.coerceIn(0f, 1f)))
        // Cap polyphony so a spam-tap cannot grow unbounded
        while (active.size > 8) active.removeAt(0)
    }

    /** Add all active hits into [buffer] (same length, mono). */
    fun mixInto(buffer: FloatArray) {
        if (active.isEmpty()) return
        val it = active.iterator()
        while (it.hasNext()) {
            val a = it.next()
            var i = 0
            while (i < buffer.size && a.pos < a.samples.size) {
                buffer[i] += a.samples[a.pos] * a.gain * 0.85f
                a.pos++
                i++
            }
            if (a.pos >= a.samples.size) it.remove()
        }
    }

    fun activeCount(): Int = active.size

    fun reset() {
        active.clear()
    }

    companion object {
        /**
         * Render one hit. Lengths and curves differ per kit for a little variety.
         * Output roughly -1..1 before master soft-clip.
         */
        fun renderHit(voice: DrumVoice, kit: DrumKit, sampleRate: Int): FloatArray {
            val sr = sampleRate.toFloat()
            return when (voice) {
                DrumVoice.KICK -> {
                    val seconds = when (kit) {
                        DrumKit.CLASSIC -> 0.35f
                        DrumKit.ELECTRO -> 0.40f
                        DrumKit.ROOM -> 0.30f
                    }
                    val n = (seconds * sr).toInt()
                    val buf = FloatArray(n)
                    val startHz = when (kit) {
                        DrumKit.CLASSIC -> 150f
                        DrumKit.ELECTRO -> 180f
                        DrumKit.ROOM -> 120f
                    }
                    val endHz = when (kit) {
                        DrumKit.CLASSIC -> 42f
                        DrumKit.ELECTRO -> 38f
                        DrumKit.ROOM -> 48f
                    }
                    val decay = when (kit) {
                        DrumKit.CLASSIC -> 11f
                        DrumKit.ELECTRO -> 9f
                        DrumKit.ROOM -> 14f
                    }
                    var phase = 0.0
                    for (i in 0 until n) {
                        val t = i / sr
                        // Exponential pitch drop
                        val hz = endHz + (startHz - endHz) * exp(-t * 28f)
                        phase += 2.0 * PI * hz / sr
                        val env = exp(-t * decay)
                        // Tiny click transient for attack
                        val click = if (i < sr * 0.002f) (1f - i / (sr * 0.002f)) * 0.35f else 0f
                        buf[i] = (sin(phase) * env + click).toFloat().coerceIn(-1f, 1f)
                    }
                    buf
                }
                DrumVoice.SNARE -> {
                    val seconds = when (kit) {
                        DrumKit.CLASSIC -> 0.22f
                        DrumKit.ELECTRO -> 0.18f
                        DrumKit.ROOM -> 0.28f
                    }
                    val n = (seconds * sr).toInt()
                    val buf = FloatArray(n)
                    val toneHz = when (kit) {
                        DrumKit.CLASSIC -> 185f
                        DrumKit.ELECTRO -> 220f
                        DrumKit.ROOM -> 165f
                    }
                    val decay = when (kit) {
                        DrumKit.CLASSIC -> 18f
                        DrumKit.ELECTRO -> 24f
                        DrumKit.ROOM -> 12f
                    }
                    var phase = 0.0
                    var noiseState = 0x12345678
                    for (i in 0 until n) {
                        val t = i / sr
                        phase += 2.0 * PI * toneHz / sr
                        val tone = sin(phase) * 0.45f
                        // xorshift noise
                        noiseState = noiseState xor (noiseState shl 13)
                        noiseState = noiseState xor (noiseState ushr 17)
                        noiseState = noiseState xor (noiseState shl 5)
                        val noise = ((noiseState and 0xFFFF) / 32768f - 1f)
                        val env = exp(-t * decay)
                        buf[i] = ((tone + noise * 0.7f) * env).coerceIn(-1f, 1f)
                    }
                    buf
                }
                DrumVoice.HAT_CH -> hat(sampleRate, 0.05f, kit, open = false)
                DrumVoice.HAT_OH -> hat(sampleRate, 0.28f, kit, open = true)
                DrumVoice.CLAP -> {
                    val seconds = 0.20f
                    val n = (seconds * sr).toInt()
                    val buf = FloatArray(n)
                    var noiseState = 0x55AA33CC
                    // Three short bursts then a body
                    fun noise(): Float {
                        noiseState = noiseState xor (noiseState shl 13)
                        noiseState = noiseState xor (noiseState ushr 17)
                        noiseState = noiseState xor (noiseState shl 5)
                        return (noiseState and 0xFFFF) / 32768f - 1f
                    }
                    for (i in 0 until n) {
                        val t = i / sr
                        val burst =
                            if (t < 0.01f) 1f
                            else if (t < 0.02f) 0.3f
                            else if (t < 0.03f) 0.85f
                            else if (t < 0.04f) 0.25f
                            else 0f
                        val body = if (t >= 0.03f) exp(-(t - 0.03f) * 22f) else 0f
                        val amp = (burst + body * 0.65f).coerceAtMost(1f)
                        buf[i] = (noise() * amp).coerceIn(-1f, 1f)
                    }
                    buf
                }
                DrumVoice.TOM -> {
                    val seconds = 0.30f
                    val n = (seconds * sr).toInt()
                    val buf = FloatArray(n)
                    val startHz = when (kit) {
                        DrumKit.CLASSIC -> 200f
                        DrumKit.ELECTRO -> 240f
                        DrumKit.ROOM -> 170f
                    }
                    val endHz = when (kit) {
                        DrumKit.CLASSIC -> 90f
                        DrumKit.ELECTRO -> 80f
                        DrumKit.ROOM -> 70f
                    }
                    var phase = 0.0
                    for (i in 0 until n) {
                        val t = i / sr
                        val hz = endHz + (startHz - endHz) * exp(-t * 18f)
                        phase += 2.0 * PI * hz / sr
                        val env = exp(-t * 10f)
                        buf[i] = (sin(phase) * env).coerceIn(-1f, 1f)
                    }
                    buf
                }
                DrumVoice.PERC -> {
                    val seconds = 0.12f
                    val n = (seconds * sr).toInt()
                    val buf = FloatArray(n)
                    val hz = when (kit) {
                        DrumKit.CLASSIC -> 620f
                        DrumKit.ELECTRO -> 880f
                        DrumKit.ROOM -> 480f
                    }
                    var phase = 0.0
                    var noiseState = 0x0F1E2D3C
                    for (i in 0 until n) {
                        val t = i / sr
                        phase += 2.0 * PI * hz / sr
                        noiseState = noiseState xor (noiseState shl 13)
                        noiseState = noiseState xor (noiseState ushr 17)
                        noiseState = noiseState xor (noiseState shl 5)
                        val noise = (noiseState and 0xFFFF) / 32768f - 1f
                        val env = exp(-t * 35f)
                        // FM-ish blip
                        val mod = sin(phase * 2.5) * 1.5f
                        buf[i] = ((sin(phase + mod) * 0.7f + noise * 0.3f) * env)
                            .coerceIn(-1f, 1f)
                    }
                    buf
                }
            }
        }

        private fun hat(sampleRate: Int, seconds: Float, kit: DrumKit, open: Boolean): FloatArray {
            val sr = sampleRate.toFloat()
            val n = (seconds * sr).toInt()
            val buf = FloatArray(n)
            val decay = when {
                open && kit == DrumKit.ELECTRO -> 8f
                open && kit == DrumKit.ROOM -> 5f
                open -> 7f
                kit == DrumKit.CLASSIC -> 55f
                kit == DrumKit.ELECTRO -> 70f
                else -> 40f
            }
            // Simple one-pole highpass-ish: difference of noise
            var prev = 0f
            var noiseState = if (kit == DrumKit.ELECTRO) 0xA5A5A5A5.toInt() else 0x2B7E1516
            for (i in 0 until n) {
                val t = i / sr
                noiseState = noiseState xor (noiseState shl 13)
                noiseState = noiseState xor (noiseState ushr 17)
                noiseState = noiseState xor (noiseState shl 5)
                val white = (noiseState and 0xFFFF) / 32768f - 1f
                val hp = white - prev
                prev = white
                val env = exp(-t * decay)
                buf[i] = (hp * env).coerceIn(-1f, 1f)
            }
            buf
        }

        /** Pad degree 1..7 → voice (blueprint order). */
        fun voiceForDegree(degree: Int): DrumVoice = when (degree) {
            1 -> DrumVoice.KICK
            2 -> DrumVoice.SNARE
            3 -> DrumVoice.HAT_CH
            4 -> DrumVoice.HAT_OH
            5 -> DrumVoice.CLAP
            6 -> DrumVoice.TOM
            else -> DrumVoice.PERC
        }
    }
}
