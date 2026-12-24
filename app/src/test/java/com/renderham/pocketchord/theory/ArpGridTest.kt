package com.renderham.pocketchord.theory

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArpGridTest {
    @Test
    fun velocityMapsRestGateAccent() {
        val grid = intArrayOf(ArpGrid.REST, ArpGrid.GATE, ArpGrid.ACCENT)
        assertNull(ArpGrid.velocity(0, grid))
        assertEquals(ArpGrid.GATE_V, ArpGrid.velocity(1, grid)!!, 0f)
        assertEquals(ArpGrid.ACCENT_V, ArpGrid.velocity(2, grid)!!, 0f)
    }

    @Test
    fun velocityWrapsStepPastGridLength() {
        val grid = intArrayOf(ArpGrid.ACCENT, ArpGrid.REST)
        assertEquals(ArpGrid.ACCENT_V, ArpGrid.velocity(16, grid)!!, 0f)
        assertNull(ArpGrid.velocity(17, grid))
    }

    @Test
    fun encodeParseRoundTrip() {
        val grid = intArrayOf(0, 2, 1, 1, 0, 2, 2, 1, 0, 1, 2, 1, 0, 1, 1, 2)
        assertArrayEquals(grid, ArpGrid.parse(ArpGrid.encode(grid)))
    }

    @Test
    fun parseFallsBackToAllGate() {
        assertArrayEquals(ArpGrid.DEFAULT, ArpGrid.parse(null))
        assertArrayEquals(ArpGrid.DEFAULT, ArpGrid.parse("1,2,0")) // wrong length
        assertArrayEquals(ArpGrid.DEFAULT, ArpGrid.parse("x,y,z,1,1,1,1,1,1,1,1,1,1,1,1,1"))
        // Bad element inside an otherwise valid grid degrades to that gate only.
        val mixed = ArpGrid.parse("9,1,1,1,1,1,1,1,1,1,1,1,1,1,1,1")
        assertEquals(ArpGrid.GATE, mixed[0])
        assertEquals(ArpGrid.STEPS, mixed.size)
    }

    @Test
    fun defaultGridIsAllGate() {
        assertArrayEquals(IntArray(ArpGrid.STEPS) { ArpGrid.GATE }, ArpGrid.DEFAULT)
        assertEquals(ArpGrid.DEFAULT_ENCODED, ArpGrid.encode(ArpGrid.DEFAULT))
    }
}
