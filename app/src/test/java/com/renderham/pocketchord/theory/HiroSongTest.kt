package com.renderham.pocketchord.theory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HiroSongTest {
    @Test
    fun tenSongsAcrossFiveTiers() {
        assertEquals(10, HiroSong.songs.size)
        for (tier in HiroSong.TIERS) {
            assertEquals("tier $tier", 2, HiroSong.songs.count { it.tier == tier })
        }
        assertEquals(HiroSong.songs.map { it.name }.distinct().size, HiroSong.songs.size)
    }

    @Test
    fun songsArePlayable() {
        for (song in HiroSong.songs) {
            assertTrue("${song.name} bpm", song.bpm in 60..200)
            assertTrue("${song.name} key", song.key in 0..11)
            assertTrue("${song.name} preset", song.preset in 0..7)
            assertTrue("${song.name} events", song.events.size >= 4)
            var lastBeat = -1f
            for (ev in song.events) {
                assertTrue("${song.name} beat order", ev.beat > lastBeat)
                lastBeat = ev.beat
                assertTrue("${song.name} degree", ev.degree in 1..7)
            }
        }
    }

    @Test
    fun eventTimesAreMonotonicAndScaledByBpm() {
        val song = HiroSong.songs.first { it.name == "CAMPFIRE" }
        val ms = song.eventMs()
        assertEquals(song.events.size, ms.size)
        // beat 4 at 90 bpm = 4 * 60000 / 90 = 2666.7 ms
        assertEquals(4f * 60_000f / 90f, ms[1], 0.01f)
        for (i in 1 until ms.size) assertTrue(ms[i] > ms[i - 1])
    }

    @Test
    fun skillsAppearInManualOrder() {
        // Level 2 introduces vi (degree 6), 3 sus4, 5 borrowed iv, 6/7ths, 7 secondary dominants
        assertTrue(HiroSong.songs[1].events.any { it.degree == 6 })
        assertTrue(HiroSong.songs[2].events.any { it.quality == Quality.SUS4 })
        assertTrue(HiroSong.songs[4].events.any { it.quality == Quality.MINOR })
        assertTrue(HiroSong.songs[5].events.any { it.quality == Quality.DOM7 })
        assertTrue(HiroSong.songs[6].events.any { it.quality == Quality.DOM7 && it.degree == 2 })
    }
}
