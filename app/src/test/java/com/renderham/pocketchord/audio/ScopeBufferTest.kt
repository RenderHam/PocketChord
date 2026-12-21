package com.renderham.pocketchord.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ScopeBufferTest {

    @Test
    fun preservesWriteOrder() {
        val s = ScopeBuffer(capacity = 16)
        s.write(floatArrayOf(1f, 2f, 3f, 4f))
        val dst = FloatArray(4)
        assertEquals(4, s.readInto(dst))
        assertArrayEquals(floatArrayOf(1f, 2f, 3f, 4f), dst, 0f)
    }

    @Test
    fun wrapsAndKeepsNewestSamples() {
        val s = ScopeBuffer(capacity = 8)
        s.write(floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f))
        val dst = FloatArray(8)
        assertEquals(8, s.readInto(dst))
        assertArrayEquals(
            floatArrayOf(3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f),
            dst,
            0f,
        )
    }

    @Test
    fun multipleWritesAccumulateAcrossTheRing() {
        val s = ScopeBuffer(capacity = 8)
        s.write(floatArrayOf(1f, 2f, 3f, 4f, 5f))
        s.write(floatArrayOf(6f, 7f, 8f, 9f))
        val dst = FloatArray(8)
        s.readInto(dst)
        assertArrayEquals(
            floatArrayOf(2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f),
            dst,
            0f,
        )
    }

    @Test
    fun partialWindowReadsTheNewestSamples() {
        val s = ScopeBuffer(capacity = 8)
        s.write(floatArrayOf(1f, 2f, 3f, 4f, 5f))
        val dst = FloatArray(3)
        assertEquals(3, s.readInto(dst))
        assertArrayEquals(floatArrayOf(3f, 4f, 5f), dst, 0f)
    }

    @Test
    fun readBeyondCapacityIsCappedAndPadsWithZeros() {
        val s = ScopeBuffer(capacity = 4)
        s.write(floatArrayOf(1f, 2f))
        val big = FloatArray(10)
        // Count is capped at capacity; the window wraps through the
        // not-yet-written (zero) slots before reaching the two samples.
        assertEquals(4, s.readInto(big))
        assertArrayEquals(
            floatArrayOf(0f, 0f, 1f, 2f),
            big.copyOf(4),
            0f,
        )
    }

    @Test
    fun emptyBufferReadsZeros() {
        val s = ScopeBuffer(capacity = 8)
        val dst = FloatArray(8)
        assertEquals(8, s.readInto(dst))
        assertArrayEquals(FloatArray(8), dst, 0f)
    }
}
