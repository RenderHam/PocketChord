package com.renderham.pocketchord.theory

/** A pitch class 0..11 (C=0). */
@JvmInline
value class PitchClass(val value: Int) {
    init {
        require(value in 0..11) { "PitchClass must be 0..11, was $value" }
    }
}

/** Scale degree 1..7 (Nashville number). */
@JvmInline
value class Degree(val value: Int) {
    init {
        require(value in 1..7) { "Degree must be 1..7, was $value" }
    }
}
