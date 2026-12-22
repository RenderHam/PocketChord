package com.renderham.pocketchord.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread

/**
 * Streams [SynthCore] output to [AudioTrack] on a dedicated thread.
 * UI calls [noteOn]/[noteOff]; never touches the main thread's audio path.
 */
class AudioEngine(
    val sampleRate: Int = 44_100,
    maxVoices: Int = 8,
) {
    private val synth = SynthCore(sampleRate, maxVoices)
    val fx = FxProcessor(sampleRate)
    private val drums = DrumSynth(sampleRate)
    val vocoder = Vocoder(sampleRate)
    val mic = MicCapture(sampleRate)
    val sampler = Sampler(sampleRate)
    private var track: AudioTrack? = null
    private var renderThread: Thread? = null
    @Volatile private var running = false
    @Volatile var vocoderOn = false
        private set

    /** Display oscilloscope: final-output ring, filled only while [scopeOn]. */
    val scope = ScopeBuffer()

    @Volatile
    var scopeOn = false

    @Volatile private var lastVolume = 1f
    @Volatile private var lineOut = false

    /** Set from UI; invoked on audio-focus loss (stop jobs + notes). */
    @Volatile
    var onFocusLoss: (() -> Unit)? = null

    /** Optional mirror of synth note events (MIDI out); `0f` + off = all notes off. */
    @Volatile
    var noteMirror: ((Float, Boolean) -> Unit)? = null

    fun notifyFocusLoss() {
        onFocusLoss?.invoke()
        allNotesOff()
    }

    fun start() {
        if (running) return
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT,
        )
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes((minBuf * 2).coerceAtLeast(sampleRate / 5 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        running = true
        applyVolume()
        t.play()
        renderThread = thread(name = "pocket-chord-audio") {
            val buf = FloatArray(sampleRate / 20) // 50 ms
            while (running) {
                synth.render(buf)
                sampler.render(buf)
                drums.mixInto(buf)
                if (vocoderOn) {
                    vocoder.process(buf)
                    if (fx.type !in VOCODER_BYPASS) fx.process(buf)
                } else {
                    fx.process(buf)
                }
                if (scopeOn) scope.write(buf)
                t.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING)
            }
        }
    }

    fun stop() {
        running = false
        renderThread?.join(500)
        renderThread = null
        mic.stop()
        track?.run {
            stop()
            release()
        }
        track = null
    }

    /**
     * Enable/disable the vocoder mic analyzer. Returns false (and leaves
     * the vocoder off) if the mic can't start — audio stays normal.
     */
    fun setVocoder(on: Boolean): Boolean {
        if (on) {
            if (vocoderOn && mic.running) return true
            mic.stop()
            vocoder.reset()
            vocoderOn = mic.start { window, _ -> vocoder.analyze(window) }
            return vocoderOn
        }
        if (!vocoderOn && !mic.running) return true
        vocoderOn = false
        mic.stop()
        vocoder.reset()
        return true
    }

    /** Mic capture for the sampler; restores the vocoder analyzer afterwards. */
    fun micCapture(onWindow: (FloatArray, Int) -> Unit): Boolean {
        mic.stop()
        return mic.start(onWindow)
    }

    fun micRelease() {
        mic.stop()
        if (vocoderOn) mic.start { window, _ -> vocoder.analyze(window) }
    }

    fun noteOn(frequency: Float, velocity: Float = 1f) {
        synth.noteOn(frequency, velocity)
        noteMirror?.invoke(frequency, true)
    }

    fun noteOff(frequency: Float) {
        synth.noteOff(frequency)
        noteMirror?.invoke(frequency, false)
    }

    fun allNotesOff() {
        synth.allNotesOff()
        drums.reset()
        noteMirror?.invoke(0f, false)
    }

    fun drumHit(voice: DrumVoice, kit: DrumKit, velocity: Float = 1f) {
        drums.trigger(voice, kit, velocity)
    }

    fun setPreset(preset: Preset) {
        synth.preset = preset
    }

    fun setFx(type: FxType) {
        fx.type = type
        fx.reset()
    }

    fun setEnvelope(preset: EnvelopePreset) {
        synth.envelopeOverride = preset
    }

    /** Fine-tune attack/release (seconds, device +wheel); null clears back to the preset. */
    fun setEnvelopeTweak(attackSeconds: Float?, releaseSeconds: Float?) {
        synth.envAttackSeconds = attackSeconds
        synth.envReleaseSeconds = releaseSeconds
    }

    /** Voices allowed to sound (device OSC menu: 8/4/2/1). */
    fun setVoiceLimit(voices: Int) {
        synth.voiceLimit = voices
    }

    fun setGlide(ms: Float) {
        synth.glideMs = ms.coerceAtLeast(0f)
    }

    /** Master volume 0..1 (AudioTrack gain). */
    fun setVolume(volume: Float) {
        lastVolume = volume.coerceIn(0f, 1f)
        applyVolume()
    }

    /** Manual Out Lvl: true = LINE (−10 dB), false = HOT (full scale). */
    fun setOutLevel(line: Boolean) {
        lineOut = line
        applyVolume()
    }

    private fun applyVolume() {
        val trim = if (lineOut) LINE_TRIM else 1f
        track?.setVolume(lastVolume * trim)
    }

    companion object {
        const val A4 = 440f

        /** Manual: LINE output sits −10 dB under HOT (10^(-10/20)). */
        private const val LINE_TRIM = 0.3162f

        /** Manual: vocoder on switches chorus, flanger, delay and the LPF off. */
        val VOCODER_BYPASS = setOf(
            FxType.DELAY,
            FxType.CHORUS,
            FxType.LPF,
            FxType.BOTH,
            FxType.FLANGER,
        )
    }
}
