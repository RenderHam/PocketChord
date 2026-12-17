package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DrumPatternsTest {

    @Test
    fun everyGenreHasSixteenSteps() {
        for (genre in LoopGenre.entries) {
            val steps = DrumPatterns.stepsFor(genre)
            assertEquals("$genre step count", DrumPatterns.STEPS, steps.size)
        }
    }

    @Test
    fun everyGenreHasAtLeastOneHit() {
        for (genre in LoopGenre.entries) {
            val steps = DrumPatterns.stepsFor(genre)
            val total = steps.sumOf { it.size }
            assertTrue("$genre empty", total > 0)
        }
    }

    @Test
    fun allHitsAreValidVoicesWithVelocity() {
        for (genre in LoopGenre.entries) {
            for ((i, step) in DrumPatterns.stepsFor(genre).withIndex()) {
                for ((voice, vel) in step) {
                    assertTrue("$genre step $i bad vel $vel", vel in 0.01f..1f)
                    // voice is typed DrumVoice — just ensure non-null via usage
                    assertTrue(voice.name.isNotEmpty())
                }
            }
        }
    }

    @Test
    fun rockHasKickOnOneAndSnareOnTwo() {
        val steps = DrumPatterns.stepsFor(LoopGenre.ROCK)
        assertTrue(steps[0].any { it.first == DrumVoice.KICK })
        assertTrue(steps[4].any { it.first == DrumVoice.SNARE })
        assertTrue(steps[8].any { it.first == DrumVoice.KICK })
        assertTrue(steps[12].any { it.first == DrumVoice.SNARE })
    }

    @Test
    fun technoIsFourOnFloorWithClaps() {
        val steps = DrumPatterns.stepsFor(LoopGenre.TECHNO)
        for (i in listOf(0, 4, 8, 12)) {
            assertTrue("kick $i", steps[i].any { it.first == DrumVoice.KICK })
        }
        assertTrue(steps[4].any { it.first == DrumVoice.CLAP })
        assertTrue(steps[12].any { it.first == DrumVoice.CLAP })
    }

    @Test
    fun genresProduceDifferentPatterns() {
        val rock = DrumPatterns.stepsFor(LoopGenre.ROCK)
        val funk = DrumPatterns.stepsFor(LoopGenre.FUNK)
        assertTrue(rock != funk)
    }

    @Test
    fun sixteenthGridTiming() {
        assertEquals(0.25f, DrumPatterns.BEATS_PER_STEP, 0.0001f)
        // 120 BPM → quarter = 500 ms → 16th = 125 ms
        assertEquals(125, TapTempo.subdivisionMs(120, DrumPatterns.BEATS_PER_STEP))
    }
}
