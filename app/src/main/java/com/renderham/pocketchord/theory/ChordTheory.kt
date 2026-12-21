package com.renderham.pocketchord.theory

/** Chord quality; [DEFAULT] uses the diatonic triad for the degree. */
enum class Quality { DEFAULT, MAJOR, MINOR, DOM7, MAJ7, NINE, SUS4, SIXTH, DIM, AUG }

/** Scale / mode for degree→root mapping and diatonic triads. */
enum class Scale(val intervals: IntArray, val label: String) {
    MAJOR(intArrayOf(0, 2, 4, 5, 7, 9, 11), "Maj"),
    MINOR(intArrayOf(0, 2, 3, 5, 7, 8, 10), "Min"),
    DORIAN(intArrayOf(0, 2, 3, 5, 7, 9, 10), "Dor"),
    MIXOLYDIAN(intArrayOf(0, 2, 4, 5, 7, 9, 10), "Mix"),
    HARMONIC_MINOR(intArrayOf(0, 2, 3, 5, 7, 8, 11), "Harm"),
    MELODIC_MINOR(intArrayOf(0, 2, 3, 5, 7, 9, 11), "Mel"),
    PHRYGIAN(intArrayOf(0, 1, 3, 5, 7, 8, 10), "Phr"),
    LYDIAN(intArrayOf(0, 2, 4, 6, 7, 9, 11), "Lyd"),
    LOCRIAN(intArrayOf(0, 1, 3, 5, 6, 8, 10), "Loc"),
    MAJOR_PENTATONIC(intArrayOf(0, 2, 4, 7, 9), "MPent"),
    MINOR_PENTATONIC(intArrayOf(0, 3, 5, 7, 10), "mPent"),
    BLUES(intArrayOf(0, 3, 5, 6, 7, 10), "Blues"),
}

/**
 * Pure chord math: Nashville degrees 1–7 in a 12-key, quality → MIDI notes.
 * Octave base 3 (C3=48) keeps voicings in a comfortable mid register.
 */
object ChordTheory {
    val KEY_NAMES = arrayOf(
        "C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B",
    )

    /** @deprecated use [Scale.MAJOR.intervals]; kept as alias for older tests. */
    val MAJOR_SCALE: IntArray = Scale.MAJOR.intervals

    private fun intervalsFor(degree: Int, quality: Quality, scale: Scale): IntArray =
        when (quality) {
            Quality.DEFAULT -> diatonicTriad(scale, degree)
            Quality.MAJOR -> intArrayOf(0, 4, 7)
            Quality.MINOR -> intArrayOf(0, 3, 7)
            Quality.DOM7 -> intArrayOf(0, 4, 7, 10)
            Quality.MAJ7 -> intArrayOf(0, 4, 7, 11)
            Quality.NINE -> intArrayOf(0, 4, 7, 10, 14)
            Quality.SUS4 -> intArrayOf(0, 5, 7)
            Quality.SIXTH -> intArrayOf(0, 4, 7, 9)
            Quality.DIM -> intArrayOf(0, 3, 6)
            Quality.AUG -> intArrayOf(0, 4, 8)
        }

    /**
     * Scale degree pitch offset from key root (1-based). Cyclic over the scale's own
     * length: degrees past the end wrap up an octave (7-note scales unchanged; short
     * scales like pentatonic map degrees 6/7 back onto 1/2).
     */
    fun scaleNoteOffset(scale: Scale, degree: Int): Int {
        val n = scale.intervals.size
        val i = (degree - 1).mod(n)
        val oct = (degree - 1) / n
        return scale.intervals[i] + 12 * oct
    }

    /** Diatonic triad intervals (from degree root) for [scale] degree 1..7. */
    fun diatonicTriad(scale: Scale, degree: Int): IntArray {
        val r = scaleNoteOffset(scale, degree)
        val t = scaleNoteOffset(scale, degree + 2) - r
        val f = scaleNoteOffset(scale, degree + 4) - r
        return intArrayOf(0, t, f)
    }

    /** Root pitch class 0..11 of [degree] in [key] under [scale] (wraps past short scales). */
    fun degreeRoot(key: Int, degree: Int, scale: Scale = Scale.MAJOR): Int {
        require(key in 0..11) { "key must be 0..11" }
        require(degree in 1..7) { "degree must be 1..7" }
        return (key + scaleNoteOffset(scale, degree)) % 12
    }

    /** Rotate voicing so the bottom [inversion] notes move up an octave. 0 = root position. */
    fun invert(midis: IntArray, inversion: Int): IntArray {
        if (midis.isEmpty()) return midis
        val steps = inversion.mod(midis.size)
        if (steps == 0) return midis
        val m = midis.sorted().toMutableList()
        repeat(steps) {
            val low = m.removeAt(0)
            m.add(low + 12)
        }
        return m.toIntArray()
    }

    /** MIDI notes (ascending, root in octave 3) for a chord, optionally inverted. */
    fun chordMidis(
        key: Int,
        degree: Int,
        quality: Quality,
        baseMidi: Int = 48,
        inversion: Int = 0,
        scale: Scale = Scale.MAJOR,
    ): IntArray {
        val rootPc = degreeRoot(key, degree, scale)
        val rootMidi = baseMidi + ((rootPc - baseMidi % 12 + 12) % 12)
        val rootPos = intervalsFor(degree, quality, scale).map { rootMidi + it }.toIntArray()
        return invert(rootPos, inversion)
    }

    /**
     * Slash chord: bass = root of [bassDegree] (low octave), upper = inverted chord of [upperDegree].
     * Blueprint: hold A then press B → Chord B / Root A (e.g. 1 then 3 → Em/C).
     */
    fun slashMidis(
        key: Int,
        bassDegree: Int,
        upperDegree: Int,
        quality: Quality,
        inversion: Int = 0,
        scale: Scale = Scale.MAJOR,
    ): IntArray {
        val bassPc = degreeRoot(key, bassDegree, scale)
        var bassMidi = 36 + ((bassPc - 36 % 12 + 12) % 12) // C2–B2
        val upper = chordMidis(key, upperDegree, quality, inversion = inversion, scale = scale)
        if (upper.first() <= bassMidi) bassMidi -= 12
        return (listOf(bassMidi) + upper.toList()).distinct().sorted().toIntArray()
    }

    fun midiToFreq(midi: Int): Float =
        440f * Math.pow(2.0, (midi - 69) / 12.0).toFloat()

    fun freqToMidi(freq: Float): Int =
        Math.round(69.0 + 12.0 * Math.log(freq / 440.0) / Math.log(2.0)).toInt().coerceIn(0, 127)

    fun keyName(key: Int): String = KEY_NAMES[key.mod(12)]

    fun inversionName(inversion: Int): String = when (inversion.mod(4)) {
        0 -> "R"
        1 -> "1st"
        2 -> "2nd"
        else -> "3rd"
    }
}
