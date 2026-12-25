package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineCommandQueueTest {

    private fun note(n: Int) = EngineCommand.NoteOn(n.toFloat(), 1f)

    @Test
    fun drainsInFifoOrder() {
        val q = EngineCommandQueue()
        q.offer(note(1))
        q.offer(note(2))
        q.offer(note(3))
        val got = mutableListOf<Int>()
        q.drain { got += (it as EngineCommand.NoteOn).frequency.toInt() }
        assertEquals(listOf(1, 2, 3), got)
    }

    @Test
    fun secondDrainOnEmptyQueueIsNoOp() {
        val q = EngineCommandQueue()
        q.offer(note(7))
        q.drain { }
        var calls = 0
        q.drain { calls++ }
        assertEquals(0, calls)
    }

    @Test
    fun dropsNewestWhenFull() {
        val q = EngineCommandQueue(capacity = 4) // usable slots = capacity - 1
        q.offer(note(1))
        q.offer(note(2))
        q.offer(note(3))
        q.offer(note(4)) // full — dropped, producers never block
        val got = mutableListOf<Int>()
        q.drain { got += (it as EngineCommand.NoteOn).frequency.toInt() }
        assertEquals(listOf(1, 2, 3), got)
    }

    @Test
    fun wrapsAroundTheRing() {
        val q = EngineCommandQueue(capacity = 4) // usable = 3
        val got = mutableListOf<Int>()
        repeat(5) { round ->
            q.offer(note(round))
            q.drain { got += (it as EngineCommand.NoteOn).frequency.toInt() }
        }
        assertEquals(listOf(0, 1, 2, 3, 4), got)
    }

    @Test
    fun refillAfterFullDrainWorks() {
        val q = EngineCommandQueue(capacity = 3)
        repeat(2) { q.offer(note(it)) }
        q.drain { }
        repeat(2) { q.offer(note(it + 10)) }
        val got = mutableListOf<Int>()
        q.drain { got += (it as EngineCommand.NoteOn).frequency.toInt() }
        assertEquals(listOf(10, 11), got)
        assertTrue(got.size == 2)
    }
}
