package com.renderham.pocketchord.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import android.util.Log
import com.renderham.pocketchord.PerfProbeServer
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * Streams [SynthCore] output to [AudioTrack] on a dedicated thread.
 *
 * S5 (docs/stability-plan.md F13): every UI→engine write posts an
 * [EngineCommand] — the render thread drains the queue at each buffer start
 * and is the only writer of synth/FX/sampler/drum state. Exceptions that
 * stay direct: [setVocoder]/[micCapture]/[micRelease] mic start/stop (needs
 * synchronous results; the vocoder reset itself is queued),
 * [looper] (its own lock) and [onFocusLoss] (@Volatile callback).
 */
class AudioEngine(
    val sampleRate: Int = 44_100,
    maxVoices: Int = 8,
) {
    private val synth = SynthCore(sampleRate, maxVoices)
    val fx = FxProcessor(sampleRate)
    /** Right-channel FX twin — same type/delay as [fx], fed only in stereo mode. */
    private val fxR = FxProcessor(sampleRate)
    /** Momentary performance FX envelopes (Phase 43), advanced per block. */
    private val momentary = MomentaryFx()
    private val drums = DrumSynth(sampleRate)
    val vocoder = Vocoder(sampleRate)
    val mic = MicCapture(sampleRate)
    val sampler = Sampler(sampleRate)

    // Hybrid engine (Phase 42): SynthCore.renderCore layers the sampler under
    // its voices, so the render loop must not render the sampler separately.
    // Attached before start() creates the render thread — thread start publishes it.
    init {
        synth.sampler = sampler
    }

    /** UI → render-thread commands (S5); drained at the top of each block. */
    private val commands = EngineCommandQueue()

    /** True while the Sample sound is selected: chords route to the sampler. */
    @Volatile
    private var sampleSound = false

    /** Shared bar clock (looper quantization + drum/seq phase-offset starts). */
    val clock = BarClock(sampleRate)

    /** Six-track looper summed after FX, before the scope. */
    val looper = Looper(sampleRate, clock)

    /** Click channel (blueprint track 7) — rendered after the record tap. */
    val metro = Metronome(sampleRate)
    private var track: AudioTrack? = null
    private var renderThread: Thread? = null
    @Volatile private var running = false
    @Volatile var vocoderOn = false
        private set

    /** Manual Stereo setting: detuned right channel, interleaved stereo out. */
    @Volatile
    var stereoOn = false

    /** Display oscilloscope: final-output ring, filled only while [scopeOn]. */
    val scope = ScopeBuffer()

    /** S0 latency probe: pad press → AudioTrack handoff (docs/stability-plan.md). */
    val probe = PerfProbe()
    private val lateBlocks = AtomicLong(0)

    @Volatile
    var scopeOn = false

    @Volatile private var lastVolume = 1f
    @Volatile private var lineOut = false

    /** Set from UI; invoked on audio-focus loss (stop jobs + notes). */
    @Volatile
    var onFocusLoss: (() -> Unit)? = null

    fun notifyFocusLoss() {
        onFocusLoss?.invoke()
        allNotesOff()
    }

    fun start() {
        if (running) return
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_FLOAT,
        )
        // S1 (docs/stability-plan.md F1-F4): low-latency path. 10 ms blocks and a
        // buffer of just ~3 blocks replaces the old ≥200 ms safety floor that made
        // touch→sound ~250 ms. WRITE_BLOCKING paces writes to the playhead, so the
        // queue never grows past the buffer.
        val blockFrames = sampleRate / 100 // 10 ms
        val blockBytes = blockFrames * 8 // float32 × stereo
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
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build(),
            )
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(maxOf(minBuf, blockBytes * 3))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        running = true
        applyVolume()
        t.play()
        renderThread = thread(name = "pocket-chord-audio") {
            // F4: render at urgent-audio priority so the UI/GC can't steal block time.
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val bufL = FloatArray(blockFrames) // 10 ms
            val bufR = FloatArray(bufL.size)
            val tmp = FloatArray(bufL.size) // mono sources (drums)
            val inter = FloatArray(bufL.size * 2)
            val blockSeconds = bufL.size.toFloat() / sampleRate
            // S0: a block late = wall gap > 1.5× the block's duration.
            val blockBudgetNanos = (bufL.size * 1_500_000_000L) / sampleRate
            var lastHandoff = 0L
            while (running) {
                commands.drain(::applyCommand)
                momentary.advance(blockSeconds)
                fx.lpf.momentary = momentary.lpf
                fxR.lpf.momentary = momentary.lpf
                fx.delay.momentary = momentary.delay
                fxR.delay.momentary = momentary.delay
                synth.pitchOffsetSemitones = momentary.pitchSemitones
                if (stereoOn) {
                    synth.renderStereo(bufL, bufR)
                    drums.mixInto(tmp)
                    for (i in bufL.indices) {
                        bufL[i] += tmp[i]
                        bufR[i] += tmp[i]
                    }
                    if (vocoderOn) {
                        vocoder.process(bufL)
                        bufL.copyInto(bufR) // the talk-box stays mono
                    }
                    if (!vocoderOn || fx.type !in VOCODER_BYPASS) {
                        fx.process(bufL)
                        fxR.process(bufR)
                    }
                } else {
                    synth.render(bufL)
                    drums.mixInto(bufL)
                    if (vocoderOn) {
                        vocoder.process(bufL)
                        if (fx.type !in VOCODER_BYPASS) fx.process(bufL)
                    } else {
                        fx.process(bufL)
                    }
                }
                // Looper taps the post-FX mix, sums playback in, advances the clock.
                looper.process(bufL, if (stereoOn) bufR else null)
                // Click after the record tap so takes never contain it.
                metro.render(bufL, if (stereoOn) bufR else null, clock)
                if (scopeOn) scope.write(bufL)
                var j = 0
                for (i in bufL.indices) {
                    inter[j++] = bufL[i]
                    inter[j++] = if (stereoOn) bufR[i] else bufL[i]
                }
                t.write(inter, 0, inter.size, AudioTrack.WRITE_BLOCKING)
                // S0: latency handoff stamp + late-block detection.
                val now = System.nanoTime()
                probe.onBlockHandedOff(now)
                if (lastHandoff != 0L && now - lastHandoff > blockBudgetNanos) {
                    lateBlocks.incrementAndGet()
                }
                lastHandoff = now
            }
        }
        // S0 reporter: one PerfProbe line every 5 s (tools/perf_log.py reads it).
        thread(name = "pocket-chord-probe") {
            while (running) {
                Thread.sleep(5_000)
                logProbeReport()
            }
        }
    }

    private fun logProbeReport() {
        val lat = probe.drainLatencyMs().sorted()
        fun r1(v: Double) = (v * 10).toLong() / 10.0
        val latPart = if (lat.isEmpty()) {
            "lat n=0"
        } else {
            fun pct(p: Double) = lat[minOf(lat.size - 1, (lat.size * p).toInt())]
            "lat n=${lat.size} p50=${r1(pct(0.50))} p90=${r1(pct(0.90))} max=${r1(lat.last())} ms"
        }
        val underrun = runCatching { track?.underrunCount ?: -1 }.getOrDefault(-1)
        val line = "$latPart underrun=$underrun late=${lateBlocks.getAndSet(0)}"
        Log.i("PerfProbe", line)
        PerfProbeServer.push(line)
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
            commands.offer(EngineCommand.VocoderReset)
            vocoderOn = mic.start { window, _ -> vocoder.analyze(window) }
            return vocoderOn
        }
        if (!vocoderOn && !mic.running) return true
        vocoderOn = false
        mic.stop()
        commands.offer(EngineCommand.VocoderReset)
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
        commands.offer(EngineCommand.NoteOn(frequency, velocity))
    }

    fun noteOff(frequency: Float) {
        commands.offer(EngineCommand.NoteOff(frequency))
    }

    fun allNotesOff() {
        commands.offer(EngineCommand.AllNotesOff)
    }

    fun drumHit(voice: DrumVoice, kit: DrumKit, velocity: Float = 1f) {
        commands.offer(EngineCommand.DrumHit(voice, kit, velocity))
    }

    fun setPreset(preset: Preset) {
        commands.offer(EngineCommand.SetPreset(preset))
    }

    fun setFx(type: FxType) {
        commands.offer(EngineCommand.SetFx(type))
    }

    /** Momentary performance FX on yellow pads 2/4/6 (Phase 43). */
    fun setMomentaryFx(degree: Int, held: Boolean) {
        commands.offer(EngineCommand.SetMomentaryFx(degree, held))
    }

    /** Delay time for both channels (tap tempo / BPM sync). */
    fun setDelayMs(ms: Float) {
        commands.offer(EngineCommand.SetDelayMs(ms))
    }

    /** Push the UI BPM into the shared bar clock (0 stops it). */
    fun setBpm(bpm: Int) {
        commands.offer(EngineCommand.SetBpm(bpm))
    }

    fun setEnvelope(preset: EnvelopePreset) {
        commands.offer(EngineCommand.SetEnvelope(preset))
    }

    /** Fine-tune attack/release (seconds, device +wheel); null clears back to the preset. */
    fun setEnvelopeTweak(attackSeconds: Float?, releaseSeconds: Float?) {
        commands.offer(EngineCommand.SetEnvelopeTweak(attackSeconds, releaseSeconds))
    }

    /** Voices allowed to sound (device OSC menu: 8/4/2/1). */
    fun setVoiceLimit(voices: Int) {
        commands.offer(EngineCommand.SetVoiceLimit(voices))
    }

    fun setGlide(ms: Float) {
        commands.offer(EngineCommand.SetGlide(ms))
    }

    /** Master volume 0..1 (AudioTrack gain). */
    fun setVolume(volume: Float) {
        commands.offer(EngineCommand.SetVolume(volume))
    }

    /** Manual Out Lvl: true = LINE (−10 dB), false = HOT (full scale). */
    fun setOutLevel(line: Boolean) {
        commands.offer(EngineCommand.SetOutLevel(line))
    }

    /** Manual Stereo: detuned right channel, interleaved stereo out. */
    fun setStereo(on: Boolean) {
        commands.offer(EngineCommand.SetStereo(on))
    }

    /** Display oscilloscope: final-output ring, filled only while on. */
    fun setScope(on: Boolean) {
        commands.offer(EngineCommand.SetScope(on))
    }

    /** Metronome click on/off (blueprint track 7). */
    fun setMetro(on: Boolean) {
        commands.offer(EngineCommand.SetMetro(on))
    }

    /** Metronome click level 0..1. */
    fun setMetroGain(gain: Float) {
        commands.offer(EngineCommand.SetMetroGain(gain))
    }

    /** Vocoder formant/Q/gate/noise/attack/release (settings screen). */
    fun configureVocoder(
        formantSt: Int,
        bandQ: Float,
        gate: Int,
        vocAttackMs: Float,
        vocReleaseMs: Float,
        noiseLevel: Int,
    ) {
        commands.offer(
            EngineCommand.ConfigureVocoder(formantSt, bandQ, gate, vocAttackMs, vocReleaseMs, noiseLevel),
        )
    }

    /** Swap the sampler's audio (mic take / restore) on the render thread. */
    fun loadSample(samples: FloatArray, f0: Float) {
        commands.offer(EngineCommand.LoadSample(samples, f0))
    }

    /** Drop the loaded sample (factory reset). */
    fun clearSample() {
        commands.offer(EngineCommand.ClearSample)
    }

    /** Release every sampler voice without touching the synth. */
    fun samplerAllOff() {
        commands.offer(EngineCommand.SampleAllOff)
    }

    /** Render thread only: apply one queued UI command (S5). */
    private fun applyCommand(cmd: EngineCommand) {
        when (cmd) {
            is EngineCommand.NoteOn ->
                if (sampleSound) sampler.noteOn(cmd.frequency, cmd.velocity)
                else synth.noteOn(cmd.frequency, cmd.velocity)
            is EngineCommand.NoteOff ->
                if (sampleSound) sampler.noteOff(cmd.frequency) else synth.noteOff(cmd.frequency)
            EngineCommand.AllNotesOff -> {
                synth.allNotesOff()
                sampler.noteOff()
                drums.reset()
                momentary.reset()
            }
            is EngineCommand.DrumHit -> drums.trigger(cmd.voice, cmd.kit, cmd.velocity)
            is EngineCommand.SetPreset -> {
                if (cmd.preset.isSample != sampleSound) {
                    // Instrument switch: release both engines so no chord hangs mid-switch.
                    synth.allNotesOff()
                    sampler.noteOff()
                }
                sampleSound = cmd.preset.isSample
                synth.preset = cmd.preset
                // Filter LFO (Phase 39): the preset's LFO rate/depth sweep the LPF
                // cutoff while the LPF effect runs (depth 0 = static, as before).
                val depth = (cmd.preset.lfoDepthCents / 24f).coerceIn(0f, 1f)
                fx.lpf.lfoRateHz = cmd.preset.lfoRateHz
                fx.lpf.lfoDepth = depth
                fxR.lpf.lfoRateHz = cmd.preset.lfoRateHz
                fxR.lpf.lfoDepth = depth
            }
            is EngineCommand.SetFx -> {
                fx.type = cmd.type
                fx.reset()
                fxR.type = cmd.type
                fxR.reset()
            }
            is EngineCommand.SetDelayMs -> {
                fx.delay.timeMs = cmd.ms
                fxR.delay.timeMs = cmd.ms
            }
            is EngineCommand.SetBpm -> clock.setBpm(cmd.bpm)
            is EngineCommand.SetEnvelope -> synth.envelopeOverride = cmd.preset
            is EngineCommand.SetEnvelopeTweak -> {
                synth.envAttackSeconds = cmd.attackSeconds
                synth.envReleaseSeconds = cmd.releaseSeconds
            }
            is EngineCommand.SetVoiceLimit -> synth.voiceLimit = cmd.voices
            is EngineCommand.SetGlide -> synth.glideMs = cmd.ms.coerceAtLeast(0f)
            is EngineCommand.SetVolume -> {
                lastVolume = cmd.volume.coerceIn(0f, 1f)
                applyVolume()
            }
            is EngineCommand.SetOutLevel -> {
                lineOut = cmd.line
                applyVolume()
            }
            is EngineCommand.ConfigureVocoder -> vocoder.configure(
                cmd.formantSt,
                cmd.bandQ,
                cmd.gate,
                cmd.vocAttackMs,
                cmd.vocReleaseMs,
                cmd.noiseLevel,
            )
            is EngineCommand.SetStereo -> stereoOn = cmd.on
            is EngineCommand.SetScope -> scopeOn = cmd.on
            is EngineCommand.SetMetro -> metro.on = cmd.on
            is EngineCommand.SetMetroGain -> metro.gain = cmd.gain
            is EngineCommand.LoadSample -> sampler.load(cmd.data, cmd.f0)
            EngineCommand.ClearSample -> sampler.clear()
            EngineCommand.SampleAllOff -> sampler.noteOff()
            EngineCommand.VocoderReset -> vocoder.reset()
            is EngineCommand.SetMomentaryFx -> momentary.setHeld(cmd.degree, cmd.held)
        }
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
