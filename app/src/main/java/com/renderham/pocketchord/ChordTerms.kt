package com.renderham.pocketchord

import com.renderham.pocketchord.theory.ChordTheory
import com.renderham.pocketchord.theory.Quality
import com.renderham.pocketchord.theory.Scale

/** Top-level play modes (hardware Mode menu). */
enum class PlayMode(val label: String) {
    PLAY("Play"),
    STRUM("Strum"),
    LEAD("Lead"),
    ARP("Arp"),
    DRONE("Drone"),
    REPEAT("Repeat"),
    SEQ("Seq"),
    DRUMS("Drums"),
    LOOPS("Loops"),
    MIC("MIC"),
}

/** Clock subdivisions for Repeat mode (beats per step = quarter-note multiples). */
enum class RepeatDiv(val label: String, val beats: Float) {
    Q("1/4", 1f),
    E("1/8", 0.5f),
    S("1/16", 0.25f),
    ET("1/8T", 1f / 3f),
    ST("1/16T", 1f / 6f),
}

/** Transient menus opened by the three colored buttons; joystick then navigates. */
enum class Menu { NONE, KEY, SOUND, MODE, PRESET }

/** Preset-slot confirmation step: ask first, per the manual (up = yes, down = no). */
enum class PresetConfirm { SAVE, LOAD }

/** Joystick 8-way + center. */
enum class JoyDir { NW, N, NE, W, C, E, SW, S, SE }

/** Short chord symbol for a degree (root name + quality suffix). */
internal fun chordLabel(key: Int, degree: Int, quality: Quality, scale: Scale): String {
    val root = ChordTheory.KEY_NAMES[ChordTheory.degreeRoot(key, degree, scale)]
    val suffix = when (quality) {
        Quality.DEFAULT -> {
            val t = ChordTheory.diatonicTriad(scale, degree)
            when {
                t[1] == 3 && t[2] == 6 -> "°"
                t[1] == 4 && t[2] == 8 -> "+"
                t[1] == 3 -> "m"
                else -> ""
            }
        }
        Quality.MAJOR -> ""; Quality.MINOR -> "m"; Quality.DOM7 -> "7"
        Quality.MAJ7 -> "maj7"; Quality.NINE -> "9"; Quality.SUS4 -> "sus4"
        Quality.SIXTH -> "6"; Quality.DIM -> "°"; Quality.AUG -> "+"
    }
    return root + suffix
}
