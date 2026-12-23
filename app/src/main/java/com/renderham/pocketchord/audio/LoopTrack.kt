package com.renderham.pocketchord.audio

/** Transport state of one looper track (blueprint §6A state machine + global stop). */
enum class LoopState { EMPTY, ARMED, RECORDING, CLOSING, PLAYING, OVERDUB, STOPPED }

/** Result of a looper transport request (UI feedback). */
enum class ArmResult { OK, NOT_READY, NO_MEM, BUSY }

/**
 * One loop track: transport state plus its stereo buffer. Buffers are
 * allocated on the UI thread at arm time (never on the audio thread) and
 * published to the audio thread via the volatile [state] write that follows.
 */
class LoopTrack {
    @Volatile
    var state: LoopState = LoopState.EMPTY

    /** Stereo pair, sized to [Looper.MAX_SAMPLES]; null while EMPTY. */
    var dataL: FloatArray? = null
    var dataR: FloatArray? = null

    /** Closed length in samples (one channel); 0 until PLAYING. */
    var length: Int = 0

    /** BPM the take was recorded against — varispeed base. */
    var recordedBpm: Int = 0

    /** Whole bars of the closed take (display + tests). */
    var bars: Int = 0

    /** Snapshot of the bar length at record start (REQ-2: frozen grid). */
    var snapSpb: Float = 0f

    /** Snapshot BPM frozen at record start — the take's varispeed base. */
    var snapBpm: Int = 120

    /** Largest legal close target in samples: min(8 bars, 32 s). */
    var maxLen: Int = 0

    /** Samples written so far during RECORDING/CLOSING. */
    var recPos: Int = 0

    /** Close target once closing has begun (audio thread owns it). */
    var closeTarget: Int = 0

    /** Varispeed playhead (fractional for rate ≠ 1). */
    var playhead: Float = 0f

    /** Current playback rate, smoothed toward bpmNow/recordedBpm. */
    var rate: Float = 1f

    /** Mixer gain 0..1 (blueprint: per-track level). */
    var gain: Float = 1f

    /** Audio-only mute: the playhead keeps running (D3 decision). */
    @Volatile
    var muted: Boolean = false

    /** One-level undo: pre-overdub copy of the take (null = nothing to undo). */
    var undoL: FloatArray? = null

    /** Stereo partner of [undoL]; null for mono takes. */
    var undoR: FloatArray? = null
}
