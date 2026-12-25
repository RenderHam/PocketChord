package com.renderham.pocketchord.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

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

    @Test
    fun concurrentProducersLoseNothing() {
        // Main thread + sample-restore IO coroutine both post in production;
        // the producer lock must serialize them without losing commands.
        val q = EngineCommandQueue(capacity = 1024)
        val producers = (1..4).map { t ->
            thread {
                repeat(250) { q.offer(note(t)) }
            }
        }
        producers.forEach { it.join() }
        val got = mutableListOf<Int>()
        q.drain { got += (it as EngineCommand.NoteOn).frequency.toInt() }
        assertEquals(1000, got.size)
        assertEquals(setOf(1, 2, 3, 4), got.toSet())
    }
}
