package com.renderham.pocketchord.audio

/**
 * UI → audio-thread command channel (S5, docs/stability-plan.md F13).
 *
 * One consumer (render thread), drained lock-free at the top of each 10 ms
 * buffer before rendering, so commands land in the same block a direct call
 * would have hit: no added latency. Producers (main thread, plus the
 * sample-restore IO coroutine) are serialized with a short lock — the
 * consumer never takes it — and never block when full: at capacity the
 * newest command is dropped, because a stalled UI must not turn into an
 * ANR. Generalizes the old `MidiEventQueue` pattern.
 */
internal class EngineCommandQueue(private val capacity: Int = 512) {

    private val items = arrayOfNulls<EngineCommand>(capacity)

    /** Producer-owned; written after [items][w] is filled. */
    @Volatile
    private var writeIdx = 0

    /** Consumer-owned; written after [items][r] is taken. */
    @Volatile
    private var readIdx = 0

    /** Serializes producers; the consumer ([drain]) never takes it. */
    private val offerLock = Any()

    /** Append [cmd]; drops it when full. Never blocks the audio thread. */
    fun offer(cmd: EngineCommand) {
        synchronized(offerLock) {
            val w = writeIdx
            val next = if (w + 1 == capacity) 0 else w + 1
            if (next == readIdx) return // full — drop the newest, keep state coherent
            items[w] = cmd
            writeIdx = next
        }
    }

    /** Apply every pending command in arrival order. Render thread only. */
    fun drain(apply: (EngineCommand) -> Unit) {
        while (true) {
            val r = readIdx
            if (r == writeIdx) return
            val cmd = items[r]
            items[r] = null
            readIdx = if (r + 1 == capacity) 0 else r + 1
            if (cmd != null) apply(cmd)
        }
    }
}

/** What the UI may ask the render thread to do; applied at the next buffer start. */
internal sealed interface EngineCommand {
    data class NoteOn(val frequency: Float, val velocity: Float) : EngineCommand
    data class NoteOff(val frequency: Float) : EngineCommand
    data object AllNotesOff : EngineCommand
    data class SetPreset(val preset: Preset) : EngineCommand
    data class SetFx(val type: FxType) : EngineCommand
    data class SetDelayMs(val ms: Float) : EngineCommand
    data class SetBpm(val bpm: Int) : EngineCommand
    data class SetEnvelope(val preset: EnvelopePreset) : EngineCommand
    data class SetEnvelopeTweak(val attackSeconds: Float?, val releaseSeconds: Float?) : EngineCommand
    data class SetVoiceLimit(val voices: Int) : EngineCommand
    data class SetGlide(val ms: Float) : EngineCommand
    data class SetVolume(val volume: Float) : EngineCommand
    data class SetOutLevel(val line: Boolean) : EngineCommand
    data class ConfigureVocoder(
        val formantSt: Int,
        val bandQ: Float,
        val gate: Int,
        val vocAttackMs: Float,
        val vocReleaseMs: Float,
        val noiseLevel: Int,
    ) : EngineCommand
    data class SetStereo(val on: Boolean) : EngineCommand
    data class SetScope(val on: Boolean) : EngineCommand
    data class SetMetro(val on: Boolean) : EngineCommand
    data class SetMetroGain(val gain: Float) : EngineCommand
    data class LoadSample(val data: FloatArray, val f0: Float) : EngineCommand
    data object ClearSample : EngineCommand
    data object SampleAllOff : EngineCommand
    data object VocoderReset : EngineCommand
    data class DrumHit(val voice: DrumVoice, val kit: DrumKit, val velocity: Float) : EngineCommand
    data class SetMomentaryFx(val degree: Int, val held: Boolean) : EngineCommand
}
