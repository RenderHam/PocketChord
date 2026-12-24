package com.renderham.pocketchord.theory

/**
 * 16-step arp gate/accent mask (blueprint §5): each arp step is a rest,
 * a plain gate or an accent. Companion-app grid editing builds on this.
 */
object ArpGrid {
    const val REST = 0
    const val GATE = 1
    const val ACCENT = 2
    const val STEPS = 16
    const val GATE_V = 0.75f
    const val ACCENT_V = 1f

    val DEFAULT: IntArray = IntArray(STEPS) { GATE }
    const val DEFAULT_ENCODED = "1,1,1,1,1,1,1,1,1,1,1,1,1,1,1,1"

    /** Playback velocity for [step], or null when the step rests. */
    fun velocity(step: Int, grid: IntArray): Float? {
        if (grid.isEmpty()) return GATE_V
        return when (grid[step.mod(grid.size)]) {
            REST -> null
            ACCENT -> ACCENT_V
            else -> GATE_V
        }
    }

    fun encode(grid: IntArray): String = grid.joinToString(",")

    /** Parse a stored grid; wrong length or bad elements fall back to all-gate. */
    fun parse(raw: String?): IntArray {
        if (raw == null) return DEFAULT.copyOf()
        val parts = raw.split(",")
        if (parts.size != STEPS) return DEFAULT.copyOf()
        return IntArray(STEPS) { i ->
            when (parts[i].trim().toIntOrNull()) {
                REST -> REST
                ACCENT -> ACCENT
                else -> GATE
            }
        }
    }
}
