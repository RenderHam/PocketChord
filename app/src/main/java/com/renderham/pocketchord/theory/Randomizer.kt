package com.renderham.pocketchord.theory

import com.renderham.pocketchord.audio.EnvelopePreset
import com.renderham.pocketchord.audio.FxType
import com.renderham.pocketchord.audio.Preset
import kotlin.random.Random

/**
 * Slot-machine rolls behind the menu randomizers (hold fn button + stick click):
 * Sound menu → sound, Key menu → all, Mode menu → pattern.
 */
object Randomizer {
    fun presetIndex(): Int = Random.nextInt(Preset.FACTORY.size)

    fun fx(): FxType = FxType.entries.random()

    fun envelope(): EnvelopePreset = EnvelopePreset.entries.random()

    fun key(): Int = Random.nextInt(12)

    fun scale(): Scale = Scale.entries.random()

    fun bpm(): Int = Random.nextInt(60, 181)

    fun arpRateMs(): Int = Random.nextInt(50, 201)

    fun arpOrder(): ArpOrder = ArpOrder.entries.random()

    /** Degree pattern: 0 = rest (~25% chance), else degree 1..7. */
    fun seqSteps(length: Int = 8): IntArray =
        IntArray(length) { if (Random.nextInt(4) == 0) 0 else Random.nextInt(1, 8) }

    /** 16-step arp grid: ~25% rest, ~25% accent, rest gate. */
    fun arpGrid(): IntArray =
        IntArray(ArpGrid.STEPS) {
            when (Random.nextInt(4)) {
                0 -> ArpGrid.REST
                1 -> ArpGrid.ACCENT
                else -> ArpGrid.GATE
            }
        }
}
