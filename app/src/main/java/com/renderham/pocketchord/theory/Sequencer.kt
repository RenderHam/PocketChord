package com.renderham.pocketchord.theory

/**
 * Step chord sequencer: one Nashville degree (1–7) or rest (0) per step,
 * clocked at BPM subdivisions. Pure logic — unit-testable.
 */
class StepSequencer(val length: Int = 8) {
    init {
        require(length > 0) { "length must be positive" }
    }

    /** Degrees per step: 0 = rest, 1..7 = scale degree. */
    val steps: IntArray = IntArray(length)

    var writePos: Int = 0
        private set
    var playPos: Int = 0
        private set
    var playing: Boolean = false
        private set

    fun clear() {
        steps.fill(0)
        writePos = 0
        playPos = 0
        playing = false
    }

    /** Write [degree] at the cursor and advance (0 = rest, 1..7 = degree). No-op if playing. */
    fun write(degree: Int): Boolean {
        if (playing) return false
        if (degree !in 0..7) return false
        steps[writePos] = degree
        writePos = (writePos + 1) % length
        return true
    }

    /** Replace all steps with [pattern] (0 = rest, 1..7 = degree). No-op if playing. */
    fun writePattern(pattern: IntArray): Boolean {
        if (playing) return false
        if (pattern.size != length) return false
        if (pattern.any { it !in 0..7 }) return false
        pattern.copyInto(steps)
        writePos = 0
        return true
    }

    /** Start/stop playback. Starting rewinds to step 0. */
    fun togglePlay(): Boolean {
        playing = !playing
        if (playing) playPos = 0
        return playing
    }

    /** Phase-aligned start: begin playback at [pos] (wraps into range). */
    fun startAt(pos: Int) {
        playing = true
        playPos = ((pos % length) + length) % length
    }

    fun stop() {
        playing = false
        playPos = 0
    }

    /**
     * Return the degree at [playPos], then advance (wrap).
     * Returns 0 for rest or when not playing.
     */
    fun advance(): Int {
        if (!playing) return 0
        val d = steps[playPos]
        playPos = (playPos + 1) % length
        return d
    }

    fun filledSteps(): Int = steps.count { it in 1..7 }

    fun isNotEmpty(): Boolean = filledSteps() > 0

    /** Compact pattern for display, e.g. `1·5·4·6···` (· = rest). */
    fun patternLabel(): String =
        steps.joinToString("") { d -> if (d == 0) "·" else d.toString() }
}
