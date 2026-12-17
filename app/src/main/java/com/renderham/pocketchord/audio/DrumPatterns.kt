package com.renderham.pocketchord.audio

/** Pre-programmed groove genres for Drum Loops mode (blueprint mode 9). */
enum class LoopGenre(val label: String) {
    ROCK("Rock"),
    FUNK("Funk"),
    HIPHOP("HipHop"),
    TECHNO("Techno"),
    JAZZ("Jazz"),
    LATIN("Latin"),
}

/**
 * 16-step (one bar of 16ths) drum patterns — pure data, unit-testable.
 * Each step is a list of voice + velocity hits.
 */
object DrumPatterns {
    const val STEPS = 16

    /** Beats per step for a 16th-note grid. */
    const val BEATS_PER_STEP = 0.25f

    fun stepsFor(genre: LoopGenre): List<List<Pair<DrumVoice, Float>>> = when (genre) {
        LoopGenre.ROCK -> pattern(
            kicks = intArrayOf(0, 8),
            snares = intArrayOf(4, 12),
            hats = intArrayOf(0, 2, 4, 6, 8, 10, 12, 14),
        )
        LoopGenre.FUNK -> pattern(
            kicks = intArrayOf(0, 3, 6, 10),
            snares = intArrayOf(4, 12),
            hats = intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
            openOn = intArrayOf(7, 15),
        )
        LoopGenre.HIPHOP -> pattern(
            kicks = intArrayOf(0, 7, 10),
            snares = intArrayOf(4, 12),
            hats = intArrayOf(0, 2, 4, 6, 8, 10, 12, 14),
            openOn = intArrayOf(6, 14),
        )
        LoopGenre.TECHNO -> pattern(
            kicks = intArrayOf(0, 4, 8, 12),
            snares = intArrayOf(),
            hats = intArrayOf(2, 6, 10, 14),
            claps = intArrayOf(4, 12),
        )
        LoopGenre.JAZZ -> pattern(
            kicks = intArrayOf(0, 8),
            snares = intArrayOf(4, 12),
            hats = intArrayOf(0, 3, 6, 8, 11, 14),
            percOn = intArrayOf(2, 10),
            hatVel = 0.45f,
            snareVel = 0.55f,
        )
        LoopGenre.LATIN -> pattern(
            kicks = intArrayOf(0, 3, 6, 8, 11, 14),
            snares = intArrayOf(4, 12),
            hats = intArrayOf(0, 2, 4, 6, 8, 10, 12, 14),
            claps = intArrayOf(4, 12),
            percOn = intArrayOf(1, 5, 9, 13),
        )
    }

    private fun pattern(
        kicks: IntArray = intArrayOf(),
        snares: IntArray = intArrayOf(),
        hats: IntArray = intArrayOf(),
        claps: IntArray = intArrayOf(),
        percOn: IntArray = intArrayOf(),
        openOn: IntArray = intArrayOf(),
        hatVel: Float = 0.65f,
        snareVel: Float = 0.9f,
        kickVel: Float = 1f,
    ): List<List<Pair<DrumVoice, Float>>> {
        val steps = ArrayList<List<Pair<DrumVoice, Float>>>(STEPS)
        for (i in 0 until STEPS) {
            val hits = ArrayList<Pair<DrumVoice, Float>>(4)
            if (i in kicks) hits.add(DrumVoice.KICK to kickVel)
            if (i in snares) hits.add(DrumVoice.SNARE to snareVel)
            if (i in claps) hits.add(DrumVoice.CLAP to 0.8f)
            if (i in percOn) hits.add(DrumVoice.PERC to 0.7f)
            when {
                i in openOn -> hits.add(DrumVoice.HAT_OH to hatVel)
                i in hats -> hits.add(DrumVoice.HAT_CH to hatVel)
            }
            steps.add(hits)
        }
        return steps
    }

    private operator fun IntArray.contains(index: Int): Boolean {
        for (v in this) if (v == index) return true
        return false
    }
}
