package com.renderham.pocketchord.theory

/** One hit in a Chord Hiro song: chord degree (+ optional quality) at a beat. */
data class HiroEvent(val beat: Float, val degree: Int, val quality: Quality? = null)

/**
 * An authored Chord Hiro level — one of ten across five tiers
 * (FOLK · ROCK · MODERN · JAZZ · FUSION), two songs per tier.
 * Each level debuts one skill: vi, sus4, 2-beat pushes, borrowed iv,
 * 7ths, secondary dominants.
 */
data class HiroSong(
    val name: String,
    val tier: String,
    val key: Int,
    val bpm: Int,
    val preset: Int,
    val events: List<HiroEvent>,
) {
    /** Absolute hit times in ms from song start. */
    fun eventMs(): FloatArray =
        FloatArray(events.size) { i -> events[i].beat * 60_000f / bpm }

    companion object {
        val TIERS = listOf("FOLK", "ROCK", "MODERN", "JAZZ", "FUSION")

        val songs: List<HiroSong> = listOf(
            // 1 — whole-bar I-IV-V
            HiroSong(
                "CAMPFIRE", "FOLK", key = 0, bpm = 90, preset = 3,
                events = listOf(
                    HiroEvent(0f, 1), HiroEvent(4f, 4), HiroEvent(8f, 5),
                    HiroEvent(12f, 1), HiroEvent(16f, 4), HiroEvent(20f, 5),
                    HiroEvent(24f, 1),
                ),
            ),
            // 2 — the vi button (I-V-vi-IV)
            HiroSong(
                "CEDAR", "FOLK", key = 7, bpm = 96, preset = 1,
                events = listOf(
                    HiroEvent(0f, 1), HiroEvent(4f, 5), HiroEvent(8f, 6),
                    HiroEvent(12f, 4), HiroEvent(16f, 1), HiroEvent(20f, 5),
                    HiroEvent(24f, 6), HiroEvent(28f, 4),
                ),
            ),
            // 3 — sus4
            HiroSong(
                "SWITCHBACK", "ROCK", key = 4, bpm = 120, preset = 6,
                events = listOf(
                    HiroEvent(0f, 1), HiroEvent(4f, 1, Quality.SUS4),
                    HiroEvent(8f, 1), HiroEvent(12f, 5),
                    HiroEvent(16f, 1), HiroEvent(20f, 1, Quality.SUS4),
                    HiroEvent(24f, 5), HiroEvent(28f, 5),
                ),
            ),
            // 4 — 2-beat pushes (half-bar changes)
            HiroSong(
                "REDLINE", "ROCK", key = 9, bpm = 132, preset = 2,
                events = listOf(
                    HiroEvent(0f, 1), HiroEvent(2f, 4), HiroEvent(4f, 5),
                    HiroEvent(6f, 4), HiroEvent(8f, 1), HiroEvent(10f, 4),
                    HiroEvent(12f, 5), HiroEvent(14f, 5), HiroEvent(16f, 1),
                    HiroEvent(18f, 4), HiroEvent(20f, 5), HiroEvent(22f, 1),
                ),
            ),
            // 5 — borrowed iv (minor iv)
            HiroSong(
                "ASHFALL", "MODERN", key = 9, bpm = 100, preset = 4,
                events = listOf(
                    HiroEvent(0f, 1), HiroEvent(4f, 4, Quality.MINOR),
                    HiroEvent(8f, 1), HiroEvent(12f, 4, Quality.MINOR),
                    HiroEvent(16f, 1), HiroEvent(20f, 4, Quality.MINOR),
                    HiroEvent(24f, 5), HiroEvent(28f, 1),
                ),
            ),
            // 6 — 7ths (V7)
            HiroSong(
                "GLASSHOUSE", "MODERN", key = 0, bpm = 110, preset = 7,
                events = listOf(
                    HiroEvent(0f, 1), HiroEvent(4f, 5, Quality.DOM7),
                    HiroEvent(8f, 6), HiroEvent(12f, 4),
                    HiroEvent(16f, 1), HiroEvent(20f, 5, Quality.DOM7),
                    HiroEvent(24f, 6), HiroEvent(28f, 4),
                ),
            ),
            // 7 — secondary dominants (II7 → V7 → I)
            HiroSong(
                "NIGHTSHIFT", "JAZZ", key = 2, bpm = 116, preset = 1,
                events = listOf(
                    HiroEvent(0f, 2, Quality.DOM7), HiroEvent(4f, 5, Quality.DOM7),
                    HiroEvent(8f, 1), HiroEvent(12f, 1),
                    HiroEvent(16f, 2, Quality.DOM7), HiroEvent(20f, 5, Quality.DOM7),
                    HiroEvent(24f, 1), HiroEvent(28f, 1),
                ),
            ),
            // 8 — ii-V-I with 7ths
            HiroSong(
                "BLUE HOUR", "JAZZ", key = 5, bpm = 104, preset = 1,
                events = listOf(
                    HiroEvent(0f, 2, Quality.DOM7), HiroEvent(4f, 5, Quality.DOM7),
                    HiroEvent(8f, 1, Quality.MAJ7), HiroEvent(12f, 1, Quality.MAJ7),
                    HiroEvent(16f, 2, Quality.DOM7), HiroEvent(20f, 5, Quality.DOM7),
                    HiroEvent(24f, 1, Quality.MAJ7), HiroEvent(28f, 1, Quality.MAJ7),
                ),
            ),
            // 9 — circle of fifths
            HiroSong(
                "MERIDIAN", "FUSION", key = 4, bpm = 126, preset = 6,
                events = listOf(
                    HiroEvent(0f, 1, Quality.MAJ7), HiroEvent(4f, 4, Quality.DOM7),
                    HiroEvent(8f, 7, Quality.DOM7), HiroEvent(12f, 3, Quality.DOM7),
                    HiroEvent(16f, 6, Quality.DOM7), HiroEvent(20f, 2, Quality.DOM7),
                    HiroEvent(24f, 5, Quality.DOM7), HiroEvent(28f, 1, Quality.MAJ7),
                ),
            ),
            // 10 — circle-of-fifths finale
            HiroSong(
                "SOLSTICE", "FUSION", key = 0, bpm = 132, preset = 2,
                events = listOf(
                    HiroEvent(0f, 1), HiroEvent(2f, 5, Quality.DOM7),
                    HiroEvent(4f, 1), HiroEvent(6f, 4, Quality.MINOR),
                    HiroEvent(8f, 6), HiroEvent(10f, 2, Quality.DOM7),
                    HiroEvent(12f, 5, Quality.DOM7), HiroEvent(14f, 1),
                    HiroEvent(16f, 4), HiroEvent(18f, 1),
                    HiroEvent(20f, 5, Quality.DOM7), HiroEvent(22f, 1),
                ),
            ),
        )
    }
}
