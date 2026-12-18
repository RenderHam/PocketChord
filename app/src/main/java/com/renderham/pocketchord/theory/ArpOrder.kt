package com.renderham.pocketchord.theory

import kotlin.random.Random

/** Note order for the arpeggiator: how sorted chord tones are traversed. */
enum class ArpOrder(val label: String) {
    UP("UP"),
    DOWN("DOWN"),
    UPDOWN("UPDN"),
    RANDOM("RAND");

    /** Index into a sorted note list of [size] for step [step] (wraps). */
    fun noteAt(step: Int, size: Int): Int {
        if (size <= 1) return 0
        return when (this) {
            UP -> step % size
            DOWN -> size - 1 - (step % size)
            UPDOWN -> {
                val len = (size - 1) * 2
                val p = step % len
                if (p < size) p else len - p
            }
            RANDOM -> Random.nextInt(size)
        }
    }
}
