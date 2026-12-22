package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MidiInParserTest {
    private val notes = mutableListOf<Pair<Int, Int>>()
    private val ends = mutableListOf<Int>()
    private var panics = 0
    private val parser = MidiInParser(
        onNote = { n, v -> notes += n to v },
        onNoteEnd = { n -> ends += n },
        onPanic = { panics++ },
    )

    private fun feed(vararg bytes: Int) = parser.feed(bytes.map { it.toByte() }.toByteArray())

    @Test
    fun noteOnAndOffCarryVelocity() {
        feed(0x90, 60, 100)
        feed(0x80, 60, 0)
        assertEquals(listOf(60 to 100), notes)
        assertEquals(listOf(60), ends)
    }

    @Test
    fun velocityZeroIsNoteOff() {
        feed(0x90, 64, 100)
        feed(0x90, 64, 0)
        assertEquals(listOf(64 to 100), notes)
        assertEquals(listOf(64), ends)
    }

    @Test
    fun runningStatusOnAnyChannel() {
        feed(0x92, 60, 90, 62, 80, 0x82, 62, 0) // channel 3: two ons, one off
        assertEquals(listOf(60 to 90, 62 to 80), notes)
        assertEquals(listOf(62), ends)
    }

    @Test
    fun sustainDefersNoteOffUntilPedalLifts() {
        feed(0x90, 60, 100)
        feed(0xB0, 64, 127) // pedal down
        feed(0x80, 60, 0) // key up — held by the pedal
        assertTrue("pedal must hold the note", ends.isEmpty())
        feed(0xB0, 64, 0) // pedal up
        assertEquals(listOf(60), ends)
    }

    @Test
    fun reStruckNoteSurvivesPedalLift() {
        feed(0x90, 60, 100)
        feed(0xB0, 64, 127)
        feed(0x80, 60, 0) // key up under pedal
        feed(0x90, 60, 110) // re-strike while the pedal holds
        feed(0xB0, 64, 0) // pedal up — key still down
        assertTrue("held note must not end on pedal lift", ends.isEmpty())
        feed(0x80, 60, 0)
        assertEquals(listOf(60), ends)
    }

    @Test
    fun panicControllersAllNotesOff() {
        feed(0x90, 60, 100, 0x90, 64, 100)
        feed(0xB0, 123, 0)
        assertEquals(1, panics)
        feed(0x90, 60, 100)
        feed(0xB0, 120, 0)
        assertEquals(2, panics)
    }

    @Test
    fun otherControllersAreIgnored() {
        feed(0x90, 60, 100)
        feed(0xB0, 1, 64) // mod wheel
        feed(0xE0, 0, 80) // pitch bend
        feed(0xC0, 5) // program change
        assertEquals(listOf(60 to 100), notes)
        assertTrue(ends.isEmpty())
        assertEquals(0, panics)
    }

    @Test
    fun messagesSplitAcrossFeedsReassemble() {
        feed(0x90)
        feed(60)
        feed(100)
        assertEquals(listOf(60 to 100), notes)
        feed(0x80)
        feed(60, 0)
        assertEquals(listOf(60), ends)
    }

    @Test
    fun realtimeBytesDoNotBreakRunningStatus() {
        feed(0x90, 60, 100)
        feed(0xF8) // clock
        feed(62, 90) // still running status from 0x90
        assertEquals(listOf(60 to 100, 62 to 90), notes)
    }

    @Test
    fun strayNoteOffIsIgnored() {
        feed(0x80, 60, 0) // never sounded
        assertTrue(ends.isEmpty())
        feed(0x90, 60, 100, 0x90, 60, 90) // re-strike same key
        feed(0x80, 60, 0)
        assertEquals(listOf(60), ends)
    }

    @Test
    fun releaseAllEndsHeldAndPedalNotes() {
        feed(0x90, 60, 100, 0x90, 64, 100)
        feed(0xB0, 64, 127)
        feed(0x80, 64, 0) // 64 deferred under pedal, 60 still held
        parser.releaseAll()
        assertEquals(listOf(60, 64), ends.sorted())
        assertFalse(parser.sustainDown)
        // A second release is a no-op.
        parser.releaseAll()
        assertEquals(2, ends.size)
    }
}
