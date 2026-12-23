package com.renderham.pocketchord.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MidiEventQueueTest {

    @Test
    fun offersDrainInFifoOrder() {
        val q = MidiEventQueue()
        q.offer(byteArrayOf(1))
        q.offer(byteArrayOf(2))
        q.offer(byteArrayOf(3))
        assertArrayEquals(byteArrayOf(1), q.poll(0))
        assertArrayEquals(byteArrayOf(2), q.poll(0))
        assertArrayEquals(byteArrayOf(3), q.poll(0))
        assertNull(q.poll(0))
    }

    @Test
    fun oldestEventIsEvictedAtCapacity() {
        val q = MidiEventQueue(capacity = 2)
        q.offer(byteArrayOf(1))
        q.offer(byteArrayOf(2))
        q.offer(byteArrayOf(3)) // evicts #1 — producers never block
        assertEquals(2, q.size())
        assertArrayEquals(byteArrayOf(2), q.poll(0))
        assertArrayEquals(byteArrayOf(3), q.poll(0))
    }

    @Test
    fun pollTimesOutOnEmptyQueue() {
        val q = MidiEventQueue()
        val start = System.currentTimeMillis()
        assertNull(q.poll(10))
        assertTrue("waited ${System.currentTimeMillis() - start}ms", System.currentTimeMillis() - start >= 5)
    }

    @Test
    fun awaitEmptyFailsWhileEventsRemain() {
        val q = MidiEventQueue()
        q.offer(byteArrayOf(9))
        assertFalse(q.awaitEmpty(30))
        assertArrayEquals(byteArrayOf(9), q.poll(0))
        assertTrue(q.awaitEmpty(0))
    }
}
