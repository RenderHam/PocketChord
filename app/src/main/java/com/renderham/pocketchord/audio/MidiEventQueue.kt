package com.renderham.pocketchord.audio

import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/**
 * Bounded FIFO of raw MIDI messages. Producers — the UI, the clock thread,
 * MIDI-in — never block: at capacity the oldest event is dropped, because a
 * stalled cable must not turn into an ANR and clock ticks are expendable
 * (the next one arrives in ~20 ms). One sender thread drains the queue and
 * is the only place a device write happens.
 */
internal class MidiEventQueue(private val capacity: Int = 1024) {

    private val lock = ReentrantLock()
    private val itemAdded = lock.newCondition()
    private val queueEmpty = lock.newCondition()
    private val items = ArrayDeque<ByteArray>()

    /** Append [event], evicting the oldest when full. Never blocks. */
    fun offer(event: ByteArray) {
        lock.lock()
        try {
            if (items.size >= capacity) items.removeFirst()
            items.addLast(event)
            itemAdded.signalAll()
        } finally {
            lock.unlock()
        }
    }

    /** Oldest event after waiting up to [timeoutMs] (0 = don't wait); null when empty. */
    fun poll(timeoutMs: Long): ByteArray? {
        lock.lock()
        try {
            if (items.isEmpty() && timeoutMs > 0) {
                itemAdded.await(timeoutMs, TimeUnit.MILLISECONDS)
            }
            val event = items.removeFirstOrNull()
            if (items.isEmpty()) queueEmpty.signalAll()
            return event
        } finally {
            lock.unlock()
        }
    }

    /** Wait up to [timeoutMs] for the queue to drain; false on timeout. */
    fun awaitEmpty(timeoutMs: Long): Boolean {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        lock.lock()
        try {
            while (items.isNotEmpty()) {
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0) return false
                queueEmpty.awaitNanos(remaining)
            }
            return true
        } finally {
            lock.unlock()
        }
    }

    fun size(): Int {
        lock.lock()
        try {
            return items.size
        } finally {
            lock.unlock()
        }
    }
}
