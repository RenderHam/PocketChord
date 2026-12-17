package com.renderham.pocketchord.audio

/**
 * Linear ADSR envelope. Stages: IDLE → ATTACK → DECAY → SUSTAIN → (noteOff) RELEASE → IDLE.
 * All times are seconds. Sample-rate fixed at construction.
 *
 * [peak] is the attack ceiling (usually 1.0). Keep peak close to [sustain]
 * for pad-like curves — a full-scale peak into low sustain is an audible burst.
 */
class AdsrEnvelope(
    private val sampleRate: Int,
    var attack: Float = 0.01f,
    var decay: Float = 0.08f,
    var sustain: Float = 0.7f,
    var release: Float = 0.15f,
    var peak: Float = 1f,
) {
    enum class Stage { IDLE, ATTACK, DECAY, SUSTAIN, RELEASE }

    /** Floor on attack so a near-zero attack cannot step to full level in one sample. */
    private val minAttackSec = 0.004f

    var stage: Stage = Stage.IDLE
        private set

    var level: Float = 0f
        private set

    private val attackTarget get() = peak.coerceIn(sustain, 1f)
    private val attackStep
        get() = attackTarget / (attack.coerceAtLeast(minAttackSec) * sampleRate).coerceAtLeast(1f)
    private val decayStep
        get() = (attackTarget - sustain).coerceAtLeast(0f) /
            (decay * sampleRate).coerceAtLeast(1f)
    private val releaseStep
        get() = sustain / (release * sampleRate).coerceAtLeast(1f)

    fun noteOn() {
        stage = Stage.ATTACK
        // Keep current level (no jump to 0) — a sudden zero is an audible click.
    }

    /** Hard retrigger from silence (voice steal / new note on a quiet voice). */
    fun noteOnFromZero() {
        level = 0f
        stage = Stage.ATTACK
    }

    fun noteOff() {
        if (stage != Stage.IDLE) stage = Stage.RELEASE
    }

    fun isIdle(): Boolean = stage == Stage.IDLE

    /** Advances one sample; returns level 0..1. */
    fun next(): Float {
        val target = attackTarget
        when (stage) {
            Stage.IDLE -> level = 0f
            Stage.ATTACK -> {
                level += attackStep
                if (level >= target) {
                    level = target
                    stage = Stage.DECAY
                }
            }
            Stage.DECAY -> {
                level -= decayStep
                if (level <= sustain) {
                    level = sustain
                    stage = Stage.SUSTAIN
                }
            }
            Stage.SUSTAIN -> level = sustain
            Stage.RELEASE -> {
                level -= releaseStep
                if (level <= 0f) {
                    level = 0f
                    stage = Stage.IDLE
                }
            }
        }
        return level
    }
}
