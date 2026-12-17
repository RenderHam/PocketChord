package com.renderham.pocketchord.audio

import kotlin.random.Random

/** Joystick zones for Auto-Drum (blueprint mode 10 — variation from stick position). */
enum class AutoZone(val label: String) {
    BASE("Base"),
    SPARSE("Sparse"),
    BUSY("Busy"),
    FILL("Fill"),
    KICK("Kick"),
    HAT("Hat"),
    PERC("Perc"),
    TOM("Tom"),
}

/**
 * Dynamic bar generator: starts from a [LoopGenre] groove and applies a
 * zone-shaped variation. Pure Kotlin — seed makes each bar differ.
 */
object AutoDrum {
    fun bar(
        genre: LoopGenre,
        zone: AutoZone,
        seed: Int,
    ): List<List<Pair<DrumVoice, Float>>> {
        val base = DrumPatterns.stepsFor(genre)
        val rnd = Random(seed)
        return when (zone) {
            AutoZone.BASE -> base
            AutoZone.SPARSE -> base.mapIndexed { i, hits ->
                if (i % 4 == 0) {
                    hits.filter { it.first == DrumVoice.KICK || it.first == DrumVoice.SNARE }
                } else {
                    emptyList()
                }
            }
            AutoZone.BUSY -> base.mapIndexed { i, hits ->
                if (i % 2 == 1) hits + (DrumVoice.HAT_CH to 0.4f) else hits
            }
            AutoZone.FILL -> base.mapIndexed { i, hits ->
                if (i >= 12) fillStep(i, rnd) else hits
            }
            AutoZone.KICK -> base.mapIndexed { i, hits ->
                if (i % 2 == 0 && rnd.nextInt(3) == 0) hits + (DrumVoice.KICK to 0.85f) else hits
            }
            AutoZone.HAT -> base.mapIndexed { i, hits ->
                if (hits.isEmpty() && i % 2 == 0) listOf(DrumVoice.HAT_CH to 0.5f) else hits
            }
            AutoZone.PERC -> base.mapIndexed { i, hits ->
                if (i % 4 == 2) hits + (DrumVoice.PERC to 0.7f) else hits
            }
            AutoZone.TOM -> base.mapIndexed { i, hits ->
                if (i >= 8 && i % 2 == 0) hits + (DrumVoice.TOM to 0.75f) else hits
            }
        }
    }

    private fun fillStep(i: Int, rnd: Random): List<Pair<DrumVoice, Float>> = when {
        i == 15 -> listOf(DrumVoice.SNARE to 1f, DrumVoice.TOM to 0.85f)
        i % 2 == 0 -> listOf(DrumVoice.SNARE to (0.7f + rnd.nextFloat() * 0.3f))
        else -> listOf(DrumVoice.TOM to (0.6f + rnd.nextFloat() * 0.4f))
    }
}
