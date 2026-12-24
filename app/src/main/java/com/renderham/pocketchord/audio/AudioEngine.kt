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
 * UI calls [noteOn]/[noteOff]; never touches the main thread's audio path.
 */
class AudioEngine(
    val sampleRate: Int = 44_100,
    maxVoices: Int = 8,
) {
    private val synth = SynthCore(sampleRate, maxVoices)
    val fx = FxProcessor(sampleRate)
    /** Right-channel FX twin — same type/delay as [fx], fed only in stereo mode. */
    private val fxR = FxProcessor(sampleRate)
    private val drums = DrumSynth(sampleRate)
    val vocoder = Vocoder(sampleRate)
    val mic = MicCapture(sampleRate)
    val sampler = Sampler(sampleRate)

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
            val tmp = FloatArray(bufL.size) // mono sources (sampler/drums)
            val inter = FloatArray(bufL.size * 2)
            // S0: a block late = wall gap > 1.5× the block's duration.
            val blockBudgetNanos = (bufL.size * 1_500_000_000L) / sampleRate
            var lastHandoff = 0L
            while (running) {
                if (stereoOn) {
                    synth.renderStereo(bufL, bufR)
                    sampler.render(tmp)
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
                    sampler.render(bufL)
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
        if (sampleSound) sampler.noteOn(frequency, velocity) else synth.noteOn(frequency, velocity)
    }

    fun noteOff(frequency: Float) {
        if (sampleSound) sampler.noteOff(frequency) else synth.noteOff(frequency)
    }

    fun allNotesOff() {
        synth.allNotesOff()
        sampler.noteOff()
        drums.reset()
    }

    fun drumHit(voice: DrumVoice, kit: DrumKit, velocity: Float = 1f) {
        drums.trigger(voice, kit, velocity)
    }

    fun setPreset(preset: Preset) {
        if (preset.isSample != sampleSound) {
            // Instrument switch: release both engines so no chord hangs mid-switch.
            synth.allNotesOff()
            sampler.noteOff()
        }
        sampleSound = preset.isSample
        synth.preset = preset
        // Filter LFO (Phase 39): the preset's LFO rate/depth sweep the LPF
        // cutoff while the LPF effect runs (depth 0 = static, as before).
        val depth = (preset.lfoDepthCents / 24f).coerceIn(0f, 1f)
        fx.lpf.lfoRateHz = preset.lfoRateHz
        fx.lpf.lfoDepth = depth
        fxR.lpf.lfoRateHz = preset.lfoRateHz
        fxR.lpf.lfoDepth = depth
    }

    fun setFx(type: FxType) {
        fx.type = type
        fx.reset()
        fxR.type = type
        fxR.reset()
    }

    /** Delay time for both channels (tap tempo / BPM sync). */
    fun setDelayMs(ms: Float) {
        fx.delay.timeMs = ms
        fxR.delay.timeMs = ms
    }

    /** Push the UI BPM into the shared bar clock (0 stops it). */
    fun setBpm(bpm: Int) {
        clock.setBpm(bpm)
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
