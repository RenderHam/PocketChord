package com.renderham.pocketchord.theory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TheorySmokeTest {
    @Test
    fun pitchClass_accepts0Through11() {
        for (i in 0..11) assertEquals(i, PitchClass(i).value)
    }

    @Test
    fun pitchClass_rejectsOutOfRange() {
        assertThrows(IllegalArgumentException::class.java) { PitchClass(12) }
        assertThrows(IllegalArgumentException::class.java) { PitchClass(-1) }
    }

    @Test
    fun degree_accepts1Through7() {
        for (i in 1..7) assertEquals(i, Degree(i).value)
    }

    @Test
    fun degree_rejectsOutOfRange() {
        assertThrows(IllegalArgumentException::class.java) { Degree(0) }
        assertThrows(IllegalArgumentException::class.java) { Degree(8) }
    }
}
