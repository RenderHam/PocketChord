package com.renderham.pocketchord.preset

import com.renderham.pocketchord.theory.ArpGrid

/**
 * Full user-preset snapshot (P1–P4): everything the hardware saves —
 * sound, effects, key/scale, mode, tempo, arp and sequencer setup.
 * Encode/decode is pure: one `|`-joined string per slot in SharedPreferences.
 */
data class PresetSnapshot(
    val key: Int,
    val octave: Int,
    val scale: String,
    val inversion: Int,
    val preset: Int,
    val fx: String,
    val env: String,
    /** Glide level name (GlideLevel); legacy snapshots store "true"/"false". */
    val glide: String,
    val vlead: Boolean,
    val arpRate: Int,
    val arpOrder: String,
    val repeatDiv: String,
    val bpm: Int,
    val mode: String,
    val drumKit: String,
    val loopGenre: String,
    val seq: String,
    /** Arp gate/accent grid ("0,1,2,…"); slots saved before Phase 41 omit it. */
    val arpGrid: String = ArpGrid.DEFAULT_ENCODED,
) {
    fun encode(): String = listOf(
        key, octave, scale, inversion, preset, fx, env, glide, vlead,
        arpRate, arpOrder, repeatDiv, bpm, mode, drumKit, loopGenre, seq, arpGrid,
    ).joinToString("|")

    companion object {
        private const val MIN_FIELDS = 17
        private const val MAX_FIELDS = 18

        fun decode(raw: String): PresetSnapshot? {
            val p = raw.split("|")
            if (p.size !in MIN_FIELDS..MAX_FIELDS) return null
            return runCatching {
                PresetSnapshot(
                    key = p[0].toInt(),
                    octave = p[1].toInt(),
                    scale = p[2],
                    inversion = p[3].toInt(),
                    preset = p[4].toInt(),
                    fx = p[5],
                    env = p[6],
                    glide = p[7],
                    vlead = p[8].toBoolean(),
                    arpRate = p[9].toInt(),
                    arpOrder = p[10],
                    repeatDiv = p[11],
                    bpm = p[12].toInt(),
                    mode = p[13],
                    drumKit = p[14],
                    loopGenre = p[15],
                    seq = p[16],
                    arpGrid = p.getOrNull(17) ?: ArpGrid.DEFAULT_ENCODED,
                )
            }.getOrNull()
        }
    }
}
