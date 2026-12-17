package com.renderham.pocketchord.theory

/** Chord quality; [DEFAULT] uses the diatonic triad for the degree. */
enum class Quality { DEFAULT, MAJOR, MINOR, DOM7, MAJ7, NINE, SUS4, SIXTH, DIM, AUG }

/**
 * Pure chord math: Nashville degrees 1–7 in a 12-key, quality → MIDI notes.
 * Octave base 3 (C3=48) keeps voicings in a comfortable mid register.
 */
object ChordTheory {
    /** Major scale semitone offsets for degrees 1..7. */
    val MAJOR_SCALE = intArrayOf(0, 2, 4, 5, 7, 9, 11)

    val KEY_NAMES = arrayOf(
        "C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B",
    )

    private fun intervalsFor(degree: Int, quality: Quality): IntArray = when (quality) {
        Quality.DEFAULT -> when (degree) {
            1, 4, 5 -> intArrayOf(0, 4, 7)
            2, 3, 6 -> intArrayOf(0, 3, 7)
            else -> intArrayOf(0, 3, 6) // vii°
        }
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

    /** Root pitch class 0..11 of [degree] in [key]. */
    fun degreeRoot(key: Int, degree: Int): Int {
        require(key in 0..11) { "key must be 0..11" }
        require(degree in 1..7) { "degree must be 1..7" }
        return (key + MAJOR_SCALE[degree - 1]) % 12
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
    ): IntArray {
        val rootPc = degreeRoot(key, degree)
        val rootMidi = baseMidi + ((rootPc - baseMidi % 12 + 12) % 12)
        val rootPos = intervalsFor(degree, quality).map { rootMidi + it }.toIntArray()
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
    ): IntArray {
        val bassPc = degreeRoot(key, bassDegree)
        var bassMidi = 36 + ((bassPc - 36 % 12 + 12) % 12) // C2–B2
        val upper = chordMidis(key, upperDegree, quality, inversion = inversion)
        if (upper.first() <= bassMidi) bassMidi -= 12
        return (listOf(bassMidi) + upper.toList()).distinct().sorted().toIntArray()
    }

    fun midiToFreq(midi: Int): Float =
        440f * Math.pow(2.0, (midi - 69) / 12.0).toFloat()

    fun keyName(key: Int): String = KEY_NAMES[key.mod(12)]

    fun inversionName(inversion: Int): String = when (inversion.mod(4)) {
        0 -> "R"
        1 -> "1st"
        2 -> "2nd"
        else -> "3rd"
    }
}
