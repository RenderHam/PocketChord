package com.renderham.pocketchord.audio

/**
 * Bounded FIFO of raw MIDI messages. Producers — the UI, the clock thread,
 * MIDI-in — never block: at capacity the oldest event is dropped, because a
 * stalled cable must not turn into an ANR and clock ticks are expendable
 * (the next one arrives in ~20 ms). One sender thread drains the queue and
 * is the only place a device write happens.
 */
internal class MidiEventQueue(private val capacity: Int = 1024) {

    private val items = ArrayDeque<ByteArray>()

    /** Append [event], evicting the oldest when full. Never blocks. */
    fun offer(event: ByteArray): Unit = synchronized(this) {
        if (items.size >= capacity) items.removeFirst()
        items.addLast(event)
        notifyAll()
    }

    /** Oldest event after waiting up to [timeoutMs] (0 = don't wait); null when empty. */
    fun poll(timeoutMs: Long): ByteArray? = synchronized(this) {
        if (items.isEmpty() && timeoutMs > 0) wait(timeoutMs)
        val event = items.removeFirstOrNull()
        if (items.isEmpty()) notifyAll()
        event
    }

    /** Wait up to [timeoutMs] for the queue to drain; false on timeout. */
    fun awaitEmpty(timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        synchronized(this) {
            while (items.isNotEmpty()) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) return false
                wait(remaining)
            }
        }
        return true
    }

    fun size(): Int = synchronized(this) { items.size }
}
