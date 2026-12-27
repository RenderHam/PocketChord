package com.renderham.pocketchord

import com.renderham.pocketchord.theory.ChordTheory
import com.renderham.pocketchord.theory.Quality
import com.renderham.pocketchord.theory.Scale

/**
 * Pure chord-voicing math (S7h): scale-degree → frequencies, extracted
 * verbatim from the composition's local funs. All inputs are explicit
 * params (screen state snapshot at call time) — no Compose, no engine,
 * unit-testable in isolation.
 */
object ChordVoicing {

    /** Which chord tone the SLASH bass plays (manual: fifth, third on minor). */
    fun slashBassInterval(degree: Int, quality: Quality, scale: Scale): Int {
        val intervals = when (quality) {
            Quality.DEFAULT -> ChordTheory.diatonicTriad(scale, degree)
            Quality.MINOR -> intArrayOf(0, 3, 7)
            Quality.SUS4 -> intArrayOf(0, 5, 7)
            Quality.DIM -> intArrayOf(0, 3, 6)
            Quality.AUG -> intArrayOf(0, 4, 8)
            else -> intArrayOf(0, 4, 7) // major-family: fifth
        }
        return when {
            quality == Quality.SUS4 -> 5
            intervals[1] == 3 -> 3 // minor chord → its third (e.g. Amin/C)
            else -> intervals[2] // the chord's fifth (6 dim, 8 aug)
        }
    }

    /**
     * Manual BASS setting: note under the chord. ROOT = chord root −2 octaves;
     * SLASH = the chord's fifth (third on minor, suspended note on sus), −2 oct.
     */
    fun withBass(
        midis: IntArray,
        degree: Int,
        octave: Int,
        keyIndex: Int,
        scale: Scale,
        bass: BassMode,
        quality: Quality,
    ): IntArray {
        val base = 48 + octave * 12
        val rootPc = ChordTheory.degreeRoot(keyIndex, degree, scale)
        val rootMidi = base + ((rootPc - base % 12 + 12) % 12)
        val interval = when (bass) {
            BassMode.ROOT -> 0
            BassMode.SLASH -> slashBassInterval(degree, quality, scale)
            BassMode.OFF -> return midis
        }
        val bassNote = rootMidi - 24 + interval
        return (midis.toList() + bassNote).distinct().sorted().toIntArray()
    }

    fun freqsForDegree(
        degree: Int,
        octave: Int,
        keyIndex: Int,
        quality: Quality,
        inversion: Int,
        scale: Scale,
        bass: BassMode,
    ): FloatArray {
        val base = 48 + octave * 12
        var midis = ChordTheory.chordMidis(
            keyIndex, degree, quality,
            baseMidi = base, inversion = inversion, scale = scale,
        )
        if (bass != BassMode.OFF) {
            midis = withBass(midis, degree, octave, keyIndex, scale, bass, quality)
        }
        return midis.map { ChordTheory.midiToFreq(it) }.toFloatArray()
    }
}
