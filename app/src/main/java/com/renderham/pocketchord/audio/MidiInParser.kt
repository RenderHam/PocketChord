package com.renderham.pocketchord.audio

/**
 * Pure-MIDI note routing for the manual's MIDI In: raw bytes in (any channel,
 * running status, messages may split across feeds), callbacks out on the
 * caller's thread. Notes carry velocity; CC64 defers note-offs while the pedal
 * is down; CC120/123 panic; every other controller is ignored.
 */
class MidiInParser(
    private val onNote: (note: Int, velocity: Int) -> Unit,
    private val onNoteEnd: (note: Int) -> Unit,
    private val onPanic: () -> Unit,
) {
    /** CC64 ≥ 64 — note-offs are deferred until the pedal lifts. */
    var sustainDown = false
        private set

    private var running = 0
    private var tail = ByteArray(0)

    /** Physically held keys, and note-offs waiting for the pedal to lift. */
    private val keys = HashSet<Int>()
    private val deferred = HashSet<Int>()

    /** Feed a slice of raw MIDI bytes; an incomplete message waits for the next call. */
    fun feed(bytes: ByteArray, offset: Int = 0, count: Int = bytes.size - offset) {
        if (count <= 0) return
        val chunk =
            if (offset == 0 && count == bytes.size) bytes
            else bytes.copyOfRange(offset, offset + count)
        val input = if (tail.isEmpty()) chunk else tail + chunk
        var i = 0
        while (i < input.size) {
            val b = input[i].toInt() and 0xFF
            if (b >= 0xF8) {
                i++ // real-time (clock…) — transparent, running status survives
                continue
            }
            if (b >= 0xF0) {
                running = 0 // system common — abandon running status
                i++
                continue
            }
            val status: Int
            if (b >= 0x80) {
                status = b
                running = b
                i++
            } else {
                status = running
                if (status == 0) {
                    i++ // stray data byte before any status
                    continue
                }
            }
            val hi = status and 0xF0
            if (hi == 0xC0 || hi == 0xD0) {
                if (i >= input.size) break
                val d = input[i].toInt() and 0xFF
                if (d >= 0x80) continue // resync: that's a status byte, re-read it
                i++
                continue // program change / channel pressure — ignored
            }
            if (i + 1 >= input.size) break // two-byte message cut short
            val d1 = input[i].toInt() and 0xFF
            val d2 = input[i + 1].toInt() and 0xFF
            if (d1 >= 0x80) continue // resync: status arrived early
            if (d2 >= 0x80) {
                i++ // drop d1, reprocess d2 as a status byte
                continue
            }
            i += 2
            when (hi) {
                0x80 -> noteEnd(d1)
                0x90 -> if (d2 > 0) noteOn(d1, d2) else noteEnd(d1)
                0xB0 -> when (d1) {
                    64 -> setSustain(d2 >= 64)
                    120, 123 -> panic()
                }
            }
        }
        tail = if (i == 0) input else input.copyOfRange(i, input.size)
        if (tail.size > 2) tail = ByteArray(0) // garbage guard
    }

    /** Release only the notes this parser started (settings off, device gone). */
    fun releaseAll() {
        val notes = keys + deferred
        keys.clear()
        deferred.clear()
        sustainDown = false
        notes.forEach(onNoteEnd)
    }

    private fun noteOn(note: Int, velocity: Int) {
        keys.add(note)
        onNote(note, velocity)
    }

    private fun noteEnd(note: Int) {
        if (!keys.remove(note)) return // stray note-off for a key we don't hold
        if (sustainDown) {
            deferred.add(note)
            return
        }
        onNoteEnd(note)
    }

    private fun setSustain(down: Boolean) {
        if (sustainDown == down) return
        sustainDown = down
        if (!down) {
            val released = deferred.filterNot { it in keys }
            deferred.clear()
            released.forEach(onNoteEnd)
        }
    }

    private fun panic() {
        keys.clear()
        deferred.clear()
        sustainDown = false
        onPanic()
    }
}
