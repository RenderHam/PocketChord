package com.renderham.pocketchord.audio

/**
 * Fixed-size ring of final output samples feeding the display oscilloscope.
 * Written on the audio thread (only while the scope is on), read on the UI
 * thread; a snapshot may tear by a sample or two, which is invisible on a
 * scope trace.
 */
class ScopeBuffer(val capacity: Int = 4096) {
    init {
        require(capacity > 0) { "capacity must be > 0" }
    }

    private val data = FloatArray(capacity)

    @Volatile
    private var writePos = 0

    /** Append the first [n] samples of [samples] (audio thread). */
    fun write(samples: FloatArray, n: Int = samples.size) {
        val count = n.coerceIn(0, samples.size)
        var w = writePos
        for (i in 0 until count) {
            data[w] = samples[i]
            w++
            if (w == capacity) w = 0
        }
        writePos = w
    }

    /**
     * Copy the newest [dst.size] samples into [dst], oldest → newest
     * (UI thread). Returns how many slots were filled ([dst.size] capped
     * at [capacity]).
     */
    fun readInto(dst: FloatArray): Int {
        val n = if (dst.size < capacity) dst.size else capacity
        var start = writePos - n
        if (start < 0) start += capacity
        var idx = start
        for (i in 0 until n) {
            dst[i] = data[idx]
            idx++
            if (idx == capacity) idx = 0
        }
        return n
    }
}
