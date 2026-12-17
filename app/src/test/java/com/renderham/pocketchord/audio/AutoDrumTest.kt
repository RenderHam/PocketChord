package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoDrumTest {

    @Test
    fun everyZoneProducesSixteenSteps() {
        for (zone in AutoZone.entries) {
            for (genre in LoopGenre.entries) {
                val bar = AutoDrum.bar(genre, zone, seed = 1)
                assertEquals("$zone/$genre", DrumPatterns.STEPS, bar.size)
            }
        }
    }

    @Test
    fun baseZoneMatchesGenrePattern() {
        val base = AutoDrum.bar(LoopGenre.ROCK, AutoZone.BASE, seed = 7)
        val direct = DrumPatterns.stepsFor(LoopGenre.ROCK)
        assertEquals(direct, base)
    }

    @Test
    fun fillZoneDiffersFromBaseInLastBeat() {
        val base = AutoDrum.bar(LoopGenre.ROCK, AutoZone.BASE, seed = 3)
        val fill = AutoDrum.bar(LoopGenre.ROCK, AutoZone.FILL, seed = 3)
        // Steps 0..11 should match base; 12..15 are fill
        for (i in 0 until 12) {
            assertEquals(base[i], fill[i])
        }
        assertNotEquals(base[12], fill[12])
        assertTrue(fill[12].isNotEmpty())
    }

    @Test
    fun sparseZoneHasFewerHitsThanBase() {
        val base = DrumPatterns.stepsFor(LoopGenre.FUNK)
        val sparse = AutoDrum.bar(LoopGenre.FUNK, AutoZone.SPARSE, seed = 1)
        val baseCount = base.sumOf { it.size }
        val sparseCount = sparse.sumOf { it.size }
        assertTrue("sparse=$sparseCount base=$baseCount", sparseCount < baseCount)
    }

    @Test
    fun busyZoneAddsHats() {
        val base = DrumPatterns.stepsFor(LoopGenre.ROCK)
        val busy = AutoDrum.bar(LoopGenre.ROCK, AutoZone.BUSY, seed = 1)
        val baseCount = base.sumOf { it.size }
        val busyCount = busy.sumOf { it.size }
        assertTrue(busyCount > baseCount)
    }

    @Test
    fun sameSeedIsDeterministic() {
        val a = AutoDrum.bar(LoopGenre.JAZZ, AutoZone.KICK, seed = 42)
        val b = AutoDrum.bar(LoopGenre.JAZZ, AutoZone.KICK, seed = 42)
        assertEquals(a, b)
    }

    @Test
    fun differentSeedsCanDifferForRandomZones() {
        // Kick zone uses RNG — over many seeds at least one pair differs
        val bars = (0 until 20).map { AutoDrum.bar(LoopGenre.ROCK, AutoZone.KICK, seed = it) }
        assertTrue(bars.distinct().size > 1)
    }

    @Test
    fun allHitsStayInValidRange() {
        for (zone in AutoZone.entries) {
            val bar = AutoDrum.bar(LoopGenre.LATIN, zone, seed = 9)
            for (step in bar) {
                for ((voice, vel) in step) {
                    assertTrue(vel in 0.01f..1f, "$zone vel=$vel")
                    assertTrue(voice.name.isNotEmpty())
                }
            }
        }
    }
}
