package com.renderham.pocketchord.theory

import kotlin.math.abs

object VoiceLead {
    /**
     * Pick the inversion of [candidate] (MIDI notes) whose total movement
     * from [previous] is smallest. Returns [candidate] unchanged when
     * [previous] is empty.
     */
    fun choose(candidate: IntArray, previous: IntArray): IntArray {
        if (previous.isEmpty() || candidate.isEmpty()) return candidate
        var best = candidate
        var bestCost = Int.MAX_VALUE
        for (inv in 0 until candidate.size) {
            val cand = ChordTheory.invert(candidate, inv)
            val cost = movement(previous, cand)
            if (cost < bestCost) {
                bestCost = cost
                best = cand
            }
        }
        return best
    }

    /** Sum of nearest-note distances from each note in [from] into [to]. */
    fun movement(from: IntArray, to: IntArray): Int {
        if (to.isEmpty()) return Int.MAX_VALUE
        return from.sumOf { a -> to.minOf { b -> abs(a - b) } }
    }
}
