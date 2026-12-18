package com.renderham.pocketchord

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt
import com.renderham.pocketchord.audio.AudioEngine
import com.renderham.pocketchord.audio.DrumKit
import com.renderham.pocketchord.audio.DrumPatterns
import com.renderham.pocketchord.audio.DrumSynth
import com.renderham.pocketchord.audio.DrumVoice
import com.renderham.pocketchord.audio.EnvelopePreset
import com.renderham.pocketchord.audio.FxType
import com.renderham.pocketchord.audio.LoopGenre
import com.renderham.pocketchord.audio.MultiLooper
import com.renderham.pocketchord.audio.PitchDetector
import com.renderham.pocketchord.audio.Preset
import com.renderham.pocketchord.audio.TapTempo
import com.renderham.pocketchord.audio.TunerInput
import com.renderham.pocketchord.theory.ChordTheory
import com.renderham.pocketchord.theory.Quality
import com.renderham.pocketchord.theory.Scale
import com.renderham.pocketchord.theory.StepSequencer
import com.renderham.pocketchord.theory.VoiceLead
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Cream = Color(0xFFF5EFE2)
private val CreamDark = Color(0xFFE4D9C3)
private val Shell = Color(0xFFECEAE6)
private val Ink = Color(0xFF1C1C1E)
private val DisplayBg = Color(0xFF1E2124)
private val DisplayFg = Color(0xFF7DFCA8)
private val GreyBtn = Color(0xFF9AA0A6)
private val YellowBtn = Color(0xFFF0B90B)
private val RedBtn = Color(0xFFE2574C)
private val LoopBtn = Color(0xFF5FBF8A)
private val TuneBtn = Color(0xFF4A90D9)
private val JoyBg = Color(0xFFD8D4CC)

/** Top-level play modes (hardware Mode menu). */
enum class PlayMode(val label: String) {
    PLAY("Play"),
    STRUM("Strum"),
    LEAD("Lead"),
    ARP("Arp"),
    DRONE("Drone"),
    REPEAT("Repeat"),
    SEQ("Seq"),
    DRUMS("Drums"),
    LOOPS("Loops"),
}

/** Clock subdivisions for Repeat mode (beats per step = quarter-note multiples). */
enum class RepeatDiv(val label: String, val beats: Float) {
    Q("1/4", 1f),
    E("1/8", 0.5f),
    S("1/16", 0.25f),
    ET("1/8T", 1f / 3f),
    ST("1/16T", 1f / 6f),
}

/** Transient menus opened by the three colored buttons; joystick then navigates. */
enum class Menu { NONE, KEY, SOUND, MODE }

/** Joystick 8-way + center. */
enum class JoyDir { NW, N, NE, W, C, E, SW, S, SE }

class MainActivity : ComponentActivity() {
    private var engine: AudioEngine? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var micResult: ((Boolean) -> Unit)? = null
    private val micLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val cb = micResult
            micResult = null
            cb?.invoke(granted)
        }
    /** Set by the screen while it is active; invoked when the app pauses. */
    var onPauseHook: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = AudioEngine().also { it.start() }
        requestAudioFocus()
        val prefs = getSharedPreferences("pocketchord", Context.MODE_PRIVATE)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HiChordScreen(engine = engine!!, prefs = prefs)
                }
            }
        }
    }

    /** Grants RECORD_AUDIO if needed, then invokes [onResult] on the main thread. */
    fun ensureMicPermission(onResult: (Boolean) -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            onResult(true)
        } else {
            micResult = onResult
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun requestAudioFocus() {
        val am = getSystemService(AudioManager::class.java) ?: return
        audioManager = am
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS,
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
                    -> engine?.notifyFocusLoss()
                    else -> Unit
                }
            }
            .build()
        focusRequest = req
        am.requestAudioFocus(req)
    }

    override fun onPause() {
        engine?.allNotesOff()
        onPauseHook?.invoke()
        super.onPause()
    }

    override fun onDestroy() {
        focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        onPauseHook = null
        engine?.stop()
        engine = null
        super.onDestroy()
    }
}

private fun chordLabel(key: Int, degree: Int, quality: Quality, scale: Scale): String {
    val root = ChordTheory.KEY_NAMES[ChordTheory.degreeRoot(key, degree, scale)]
    val suffix = when (quality) {
        Quality.DEFAULT -> {
            val t = ChordTheory.diatonicTriad(scale, degree)
            when {
                t[1] == 3 && t[2] == 6 -> "°"
                t[1] == 4 && t[2] == 8 -> "+"
                t[1] == 3 -> "m"
                else -> ""
            }
        }
        Quality.MAJOR -> ""; Quality.MINOR -> "m"; Quality.DOM7 -> "7"
        Quality.MAJ7 -> "maj7"; Quality.NINE -> "9"; Quality.SUS4 -> "sus4"
        Quality.SIXTH -> "6"; Quality.DIM -> "°"; Quality.AUG -> "+"
    }
    return root + suffix
}

/** Joystick direction → quality by voicing bank (hardware banks). */
/** Joystick direction → quality (hardware Default mapping — HiChord has no bank remap). */
private fun qualityForDir(dir: JoyDir, current: Quality): Quality = when (dir) {
    JoyDir.NW -> Quality.AUG
    JoyDir.N -> if (current == Quality.MINOR) Quality.MAJOR else Quality.MINOR
    JoyDir.NE -> Quality.DOM7
    JoyDir.E -> Quality.MAJ7
    JoyDir.SE -> Quality.NINE
    JoyDir.S -> Quality.SUS4
    JoyDir.SW -> Quality.SIXTH
    JoyDir.W -> Quality.DIM
    JoyDir.C -> Quality.DEFAULT
}

@Composable
fun HiChordScreen(engine: AudioEngine, prefs: android.content.SharedPreferences) {
    var keyIndex by remember { mutableIntStateOf(prefs.getInt("key", 0)) }
    var octave by remember { mutableIntStateOf(prefs.getInt("octave", 0).coerceIn(-1, 1)) }
    var quality by remember {
        mutableStateOf(
            runCatching { Quality.valueOf(prefs.getString("quality", "DEFAULT")!!) }
                .getOrDefault(Quality.DEFAULT),
        )
    }
    var presetIndex by remember {
        mutableIntStateOf(prefs.getInt("preset", 0).coerceIn(0, Preset.FACTORY.lastIndex))
    }
    var mode by remember {
        mutableStateOf(
            runCatching { PlayMode.valueOf(prefs.getString("mode", "PLAY")!!) }
                .getOrDefault(PlayMode.PLAY),
        )
    }
    var menu by remember { mutableStateOf(Menu.NONE) }
    var scale by remember {
        mutableStateOf(
            runCatching { Scale.valueOf(prefs.getString("scale", "MAJOR")!!) }
                .getOrDefault(Scale.MAJOR),
        )
    }
    var inversion by remember { mutableIntStateOf(0) }
    var heldDegrees by remember { mutableStateOf(listOf<Int>()) }
    var heldFreqs by remember { mutableStateOf(FloatArray(0)) }
    var droneFreqs by remember { mutableStateOf(FloatArray(0)) }
    var lastMidis by remember { mutableStateOf(IntArray(0)) }
    var volume by remember { mutableFloatStateOf(prefs.getFloat("volume", 0.8f)) }
    var fxType by remember {
        mutableStateOf(
            runCatching { FxType.valueOf(prefs.getString("fx", "OFF")!!) }
                .getOrDefault(FxType.OFF),
        )
    }
    var voiceLead by remember { mutableStateOf(prefs.getBoolean("vlead", true)) }
    var envPreset by remember {
        mutableStateOf(
            runCatching { EnvelopePreset.valueOf(prefs.getString("env", "TOUCH")!!) }
                .getOrDefault(EnvelopePreset.TOUCH),
        )
    }
    var glideOn by remember { mutableStateOf(prefs.getBoolean("glide", false)) }
    var drumKit by remember {
        mutableStateOf(
            runCatching { DrumKit.valueOf(prefs.getString("drumKit", "CLASSIC")!!) }
                .getOrDefault(DrumKit.CLASSIC),
        )
    }
    var loopGenre by remember {
        mutableStateOf(
            runCatching { LoopGenre.valueOf(prefs.getString("loopGenre", "ROCK")!!) }
                .getOrDefault(LoopGenre.ROCK),
        )
    }
    // Global recorder/looper — lives on the engine, runs across all modes.
    val looper = engine.looper
    var looperTick by remember { mutableIntStateOf(0) }
    looper.metronomeMuted = prefs.getBoolean("metMute", false)
    /** Green Loop button: expanded recording-progress screen (pads stay live). */
    var looperScreen by remember { mutableStateOf(false) }
    var loopProgress by remember { mutableFloatStateOf(0f) }
    var loopPosMs by remember { mutableLongStateOf(0L) }
    /** Blue Tune button: chromatic tuner panel over the OLED (mic input). */
    var tunerScreen by remember { mutableStateOf(false) }
    val tuner = remember { TunerInput() }
    var tunerNote by remember { mutableStateOf("—") }
    var tunerCents by remember { mutableFloatStateOf(0f) }
    var tunerHz by remember { mutableFloatStateOf(0f) }
    var tunerSignal by remember { mutableStateOf(false) }
    val activity = LocalContext.current as MainActivity
    var arpRateMs by remember {
        mutableIntStateOf(prefs.getInt("arpRate", 140).coerceIn(50, 500))
    }
    var repeatDiv by remember {
        mutableStateOf(
            runCatching { RepeatDiv.valueOf(prefs.getString("repeatDiv", "E")!!) }
                .getOrDefault(RepeatDiv.E),
        )
    }
    var bpm by remember { mutableIntStateOf(prefs.getInt("bpm", 0)) }
    var tapStamps by remember { mutableStateOf(listOf<Long>()) }
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var strumJob by remember { mutableStateOf<Job?>(null) }
    var arpJob by remember { mutableStateOf<Job?>(null) }
    var repeatJob by remember { mutableStateOf<Job?>(null) }
    var seqJob by remember { mutableStateOf<Job?>(null) }
    val sequencer = remember { StepSequencer(length = 8) }
    var seqTick by remember { mutableIntStateOf(0) } // UI refresh counter while playing
    /** Frequencies the seq player currently holds — released on any stop/mode change. */
    var seqSounding by remember { mutableStateOf(FloatArray(0)) }
    val preset = Preset.FACTORY[presetIndex]

    fun haptic() {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun persist() {
        prefs.edit()
            .putInt("key", keyIndex)
            .putInt("octave", octave)
            .putString("quality", quality.name)
            .putInt("preset", presetIndex)
            .putString("mode", mode.name)
            .putString("scale", scale.name)
            .putFloat("volume", volume)
            .putString("fx", fxType.name)
            .putBoolean("vlead", voiceLead)
            .putString("env", envPreset.name)
            .putBoolean("glide", glideOn)
            .putInt("arpRate", arpRateMs)
            .putString("repeatDiv", repeatDiv.name)
            .putInt("bpm", bpm)
            .putString("drumKit", drumKit.name)
            .putString("loopGenre", loopGenre.name)
            .putBoolean("metMute", looper.metronomeMuted)
            .apply()
    }

    fun applyKey(next: Int) {
        keyIndex = next
    }

    fun onTapTempo() {
        haptic()
        val now = System.currentTimeMillis()
        tapStamps = TapTempo.recent(tapStamps + now, now)
        val b = TapTempo.bpm(tapStamps)
        if (b != null) {
            bpm = b
            engine.fx.delay.timeMs = TapTempo.quarterNoteMs(b)
            persist()
        }
    }

    fun stopArp() {
        arpJob?.cancel()
        arpJob = null
    }

    fun stopRepeat() {
        repeatJob?.cancel()
        repeatJob = null
    }

    fun releaseSeqNotes() {
        seqSounding.forEach { engine.noteOff(it) }
        seqSounding = FloatArray(0)
    }

    fun stopSeq() {
        seqJob?.cancel()
        seqJob = null
        sequencer.stop()
        releaseSeqNotes()
    }

    fun seqStepMs(): Int {
        val clockBpm = if (bpm > 0) bpm else 120
        return TapTempo.subdivisionMs(clockBpm, 0.5f) // eighth notes
    }

    fun freqsForDegree(degree: Int): FloatArray {
        val base = 48 + octave * 12
        val midis = ChordTheory.chordMidis(
            keyIndex, degree, quality,
            baseMidi = base, inversion = inversion, scale = scale,
        )
        return midis.map { ChordTheory.midiToFreq(it) }.toFloatArray()
    }

    fun startSeqPlayback() {
        stopSeq()
        if (!sequencer.togglePlay()) {
            seqTick++
            return
        }
        if (!sequencer.isNotEmpty()) {
            sequencer.stop()
            seqTick++
            return
        }
        seqTick++
        heldFreqs.forEach { engine.noteOff(it) }
        heldFreqs = FloatArray(0)
        val stepMs = seqStepMs().toLong()
        seqJob = scope.launch {
            try {
                while (true) {
                    val degree = sequencer.advance()
                    seqTick++
                    releaseSeqNotes()
                    if (degree in 1..7) {
                        val chord = freqsForDegree(degree)
                        chord.forEach { engine.noteOn(it) }
                        seqSounding = chord
                        delay(stepMs)
                    } else {
                        delay(stepMs)
                    }
                }
            } finally {
                // Mode switch / cancel must not leave the chord hanging.
                releaseSeqNotes()
            }
        }
    }

    fun stopSeqPlayback() {
        stopSeq()
        seqTick++
    }

    fun startArp(notes: FloatArray) {
        stopArp()
        if (notes.isEmpty()) return
        val seq = notes.sorted()
        var step = 0
        val rate = arpRateMs
        arpJob = scope.launch {
            while (true) {
                val f = seq[step % seq.size]
                engine.noteOn(f)
                delay(rate.toLong())
                engine.noteOff(f)
                step++
            }
        }
    }

    fun repeatStepMs(): Int {
        val clockBpm = if (bpm > 0) bpm else 120
        return TapTempo.subdivisionMs(clockBpm, repeatDiv.beats)
    }

    fun startRepeat(notes: FloatArray) {
        stopRepeat()
        if (notes.isEmpty()) return
        val step = repeatStepMs()
        val gate = TapTempo.gateMs(step)
        val rest = (step - gate).coerceAtLeast(10)
        val chord = notes.copyOf()
        repeatJob = scope.launch {
            while (true) {
                chord.forEach { engine.noteOn(it) }
                delay(gate.toLong())
                chord.forEach { engine.noteOff(it) }
                delay(rest.toLong())
            }
        }
    }

    fun stopAllAudio() {
        strumJob?.cancel()
        strumJob = null
        stopArp()
        stopRepeat()
        stopSeqPlayback()
        heldFreqs.forEach { engine.noteOff(it) }
        droneFreqs.forEach { engine.noteOff(it) }
        heldFreqs = FloatArray(0)
        droneFreqs = FloatArray(0)
        heldDegrees = listOf<Int>()
        lastMidis = IntArray(0)
    }

    fun toggleLooperScreen() {
        haptic()
        menu = Menu.NONE
        if (!looperScreen && tunerScreen) {
            tunerScreen = false
            tuner.stop()
        }
        looperScreen = !looperScreen
    }

    fun toggleTuner() {
        haptic()
        menu = Menu.NONE
        if (tunerScreen) {
            tunerScreen = false
            tuner.stop()
            return
        }
        looperScreen = false
        activity.ensureMicPermission { granted ->
            if (granted) {
                tunerScreen = true
                tuner.start()
            } else {
                Toast.makeText(
                    activity,
                    "Microphone permission is required for the tuner",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    fun buildTarget(): FloatArray {
        val base = 48 + octave * 12
        var midis = when {
            heldDegrees.isEmpty() -> return FloatArray(0)
            mode == PlayMode.LEAD -> {
                // Monophonic: root of the (last) pressed degree
                val d = heldDegrees.last()
                intArrayOf(
                    ChordTheory.chordMidis(
                        keyIndex, d, quality,
                        baseMidi = base, inversion = 0, scale = scale,
                    ).first(),
                )
            }
            heldDegrees.size == 1 -> {
                ChordTheory.chordMidis(
                    keyIndex, heldDegrees.first(), quality,
                    baseMidi = base, inversion = inversion, scale = scale,
                )
            }
            else -> ChordTheory.slashMidis(
                key = keyIndex,
                bassDegree = heldDegrees.first(),
                upperDegree = heldDegrees.last(),
                quality = quality,
                inversion = inversion,
                scale = scale,
            ).map { it + (base - 48) }.toIntArray()
        }
        if (voiceLead && mode != PlayMode.LEAD) {
            midis = VoiceLead.choose(midis, lastMidis)
        }
        lastMidis = midis
        return midis.map { ChordTheory.midiToFreq(it) }.toFloatArray()
    }

    fun refreshVoicing() {
        strumJob?.cancel()
        strumJob = null

        if (mode == PlayMode.ARP) {
            stopArp()
            stopRepeat()
            stopSeq()
            heldFreqs.forEach { engine.noteOff(it) }
            heldFreqs = FloatArray(0)
            val target = buildTarget()
            if (target.isEmpty()) return
            heldFreqs = target
            startArp(target)
            return
        }

        if (mode == PlayMode.REPEAT) {
            stopRepeat()
            stopArp()
            stopSeq()
            heldFreqs.forEach { engine.noteOff(it) }
            heldFreqs = FloatArray(0)
            val target = buildTarget()
            if (target.isEmpty()) return
            heldFreqs = target
            startRepeat(target)
            return
        }

        if (mode == PlayMode.SEQ) {
            // Playback owns the audio clock; live pads only preview when stopped.
            stopArp()
            stopRepeat()
            if (sequencer.playing) return
            val target = buildTarget()
            val toStop = heldFreqs.filter { f -> target.none { it == f } }
            val toStart = target.filter { f -> heldFreqs.none { it == f } }
            toStop.forEach { engine.noteOff(it) }
            heldFreqs = target
            toStart.forEach { engine.noteOn(it) }
            return
        }

        if (mode == PlayMode.DRONE) {
            // Latch: new chord replaces drone; release does not stop audio.
            val target = buildTarget()
            if (target.isEmpty()) return
            droneFreqs.forEach { engine.noteOff(it) }
            heldFreqs.forEach { engine.noteOff(it) }
            target.forEach { engine.noteOn(it) }
            droneFreqs = target
            heldFreqs = target
            return
        }

        val target = buildTarget()
        val toStop = heldFreqs.filter { f -> target.none { it == f } }
        val toStart = target.filter { f -> heldFreqs.none { it == f } }
        toStop.forEach { engine.noteOff(it) }
        heldFreqs = target

        when {
            toStart.isEmpty() -> Unit
            mode == PlayMode.STRUM && toStart.size > 1 -> {
                // Ascending roll — audible guitar-style strum
                val sorted = toStart.sorted()
                strumJob = scope.launch {
                    for (f in sorted) {
                        engine.noteOn(f)
                        delay(45)
                    }
                }
            }
            else -> toStart.forEach { engine.noteOn(it) }
        }
    }

    fun pressDegree(degree: Int) {
        if (mode == PlayMode.DRUMS || mode == PlayMode.LOOPS) {
            haptic()
            if (menu != Menu.NONE) menu = Menu.NONE
            engine.drumHit(DrumSynth.voiceForDegree(degree), drumKit)
            return
        }
        if (degree in heldDegrees) return
        haptic()
        if (menu != Menu.NONE) menu = Menu.NONE
        val firstPad = heldDegrees.isEmpty()
        heldDegrees = heldDegrees + degree
        if (mode == PlayMode.SEQ && firstPad && !sequencer.playing) {
            sequencer.write(degree)
            seqTick++
        }
        refreshVoicing()
    }

    fun releaseDegree(degree: Int) {
        if (mode == PlayMode.DRUMS || mode == PlayMode.LOOPS) return // one-shot hits
        if (degree !in heldDegrees) return
        heldDegrees = heldDegrees - degree
        if (mode == PlayMode.DRONE) {
            // keep latched sound; only rebuild if other pads still held
            if (heldDegrees.isNotEmpty()) refreshVoicing()
            return
        }
        refreshVoicing()
    }

    fun onJoy(dir: JoyDir) {
        haptic()
        when (menu) {
            Menu.KEY -> when (dir) {
                JoyDir.W -> applyKey((keyIndex + 11) % 12)
                JoyDir.E -> applyKey((keyIndex + 1) % 12)
                JoyDir.N -> octave = (octave + 1).coerceAtMost(1)
                JoyDir.S -> octave = (octave - 1).coerceAtLeast(-1)
                JoyDir.C -> menu = Menu.NONE
                else -> Unit
            }
            Menu.SOUND -> when (dir) {
                JoyDir.W -> {
                    presetIndex = (presetIndex + Preset.FACTORY.size - 1) % Preset.FACTORY.size
                    persist()
                }
                JoyDir.E -> {
                    presetIndex = (presetIndex + 1) % Preset.FACTORY.size
                    persist()
                }
                JoyDir.N -> {
                    val vals = FxType.entries
                    fxType = vals[(fxType.ordinal + 1) % vals.size]
                    persist()
                }
                JoyDir.S -> {
                    val vals = EnvelopePreset.entries
                    envPreset = vals[(envPreset.ordinal + 1) % vals.size]
                    persist()
                }
                JoyDir.C -> menu = Menu.NONE
                else -> Unit
            }
            Menu.MODE -> when (dir) {
                JoyDir.W -> {
                    val vals = PlayMode.entries
                    mode = vals[(mode.ordinal + vals.size - 1) % vals.size]
                    stopAllAudio()
                    persist()
                }
                JoyDir.E -> {
                    val vals = PlayMode.entries
                    mode = vals[(mode.ordinal + 1) % vals.size]
                    stopAllAudio()
                    persist()
                }
                JoyDir.N -> {
                    when (mode) {
                        PlayMode.ARP -> {
                            arpRateMs = (arpRateMs - 20).coerceAtLeast(50)
                            persist()
                            if (heldDegrees.isNotEmpty()) refreshVoicing()
                        }
                        PlayMode.REPEAT -> {
                            val vals = RepeatDiv.entries
                            repeatDiv = vals[(repeatDiv.ordinal + vals.size - 1) % vals.size]
                            persist()
                            if (heldDegrees.isNotEmpty()) refreshVoicing()
                        }
                        PlayMode.SEQ -> {
                            if (sequencer.playing) stopSeqPlayback() else startSeqPlayback()
                        }
                        PlayMode.DRUMS -> {
                            val vals = DrumKit.entries
                            drumKit = vals[(drumKit.ordinal + vals.size - 1) % vals.size]
                            persist()
                        }
                        PlayMode.LOOPS -> {
                            val vals = LoopGenre.entries
                            loopGenre = vals[(loopGenre.ordinal + vals.size - 1) % vals.size]
                            persist()
                        }
                        else -> Unit
                    }
                }
                JoyDir.S -> {
                    when (mode) {
                        PlayMode.ARP -> {
                            arpRateMs = (arpRateMs + 20).coerceAtMost(500)
                            persist()
                            if (heldDegrees.isNotEmpty()) refreshVoicing()
                        }
                        PlayMode.REPEAT -> {
                            val vals = RepeatDiv.entries
                            repeatDiv = vals[(repeatDiv.ordinal + 1) % vals.size]
                            persist()
                            if (heldDegrees.isNotEmpty()) refreshVoicing()
                        }
                        PlayMode.SEQ -> {
                            stopSeqPlayback()
                            sequencer.clear()
                            seqTick++
                        }
                        PlayMode.DRUMS -> {
                            val vals = DrumKit.entries
                            drumKit = vals[(drumKit.ordinal + 1) % vals.size]
                            persist()
                        }
                        PlayMode.LOOPS -> {
                            val vals = LoopGenre.entries
                            loopGenre = vals[(loopGenre.ordinal + 1) % vals.size]
                            persist()
                        }
                        else -> Unit
                    }
                }
                JoyDir.C -> menu = Menu.NONE
                else -> Unit
            }
            Menu.NONE -> {
                if (looperScreen && dir == JoyDir.C) {
                    if (looper.selectedTrack >= looper.trackCount) {
                        // MET selected: knob tap toggles the metronome click
                        looper.metronomeMuted = !looper.metronomeMuted
                        persist()
                    } else {
                        looper.transport(if (bpm > 0) bpm else 120)
                    }
                    looperTick++
                    return
                }
                quality = qualityForDir(dir, quality)
                persist()
                if (heldDegrees.isNotEmpty() && mode != PlayMode.DRONE) refreshVoicing()
                if (mode == PlayMode.DRONE && droneFreqs.isNotEmpty()) refreshVoicing()
            }
        }
    }

    fun toggleMenu(m: Menu) {
        haptic()
        menu = if (menu == m) Menu.NONE else m
        if (menu != Menu.NONE) {
            // opening a menu stops drone latch so navigation is predictable
            if (mode == PlayMode.DRONE) stopAllAudio()
        }
    }

    LaunchedEffect(presetIndex, volume, fxType, bpm, envPreset, glideOn) {
        engine.setPreset(preset)
        engine.setVolume(volume)
        engine.setFx(fxType)
        engine.setEnvelope(envPreset)
        engine.setGlide(if (glideOn) 80f else 0f)
        if (bpm > 0) {
            engine.fx.delay.timeMs = TapTempo.quarterNoteMs(bpm)
        }
    }

    // Re-gate Repeat when the clock or subdivision changes while a chord is held.
    LaunchedEffect(bpm, repeatDiv) {
        if (mode == PlayMode.REPEAT && heldDegrees.isNotEmpty()) refreshVoicing()
    }

    // Restart sequencer on the new clock without losing the pattern.
    LaunchedEffect(bpm) {
        if (mode == PlayMode.SEQ && sequencer.playing) {
            startSeqPlayback()
        }
    }

    // Drum Loops: bar of 16ths at TAP BPM while mode is active.
    LaunchedEffect(mode, loopGenre, bpm) {
        if (mode != PlayMode.LOOPS) return@LaunchedEffect
        val steps = DrumPatterns.stepsFor(loopGenre)
        val stepMs = TapTempo.subdivisionMs(bpm, DrumPatterns.BEATS_PER_STEP).toLong()
        while (true) {
            for (step in steps) {
                for ((voice, vel) in step) {
                    engine.drumHit(voice, drumKit, vel)
                }
                delay(stepMs)
            }
        }
    }

    // Looper: metronome clicks + panel progress, driven by the recorder's sample clock.
    LaunchedEffect(looperTick) {
        val effBpm0 = if (bpm > 0) bpm else 120
        val q0 = MultiLooper.quarterSamples(looper.sampleRate, effBpm0)
        var lastBeat = if (looper.clockRunning && q0 > 0) looper.uiPositionSamples / q0 else -1L
        var n = 0
        while (true) {
            delay(10)
            val effBpm = if (bpm > 0) bpm else 120
            val quarter = MultiLooper.quarterSamples(looper.sampleRate, effBpm)
            val pos = looper.uiPositionSamples
            if (looper.clockRunning && !looper.metronomeMuted && quarter > 0) {
                val beat = pos / quarter
                if (beat != lastBeat) {
                    engine.drumHit(DrumVoice.HAT_CH, drumKit, if (beat % 4 == 0L) 0.9f else 0.4f)
                    lastBeat = beat
                }
            } else if (!looper.clockRunning) {
                lastBeat = -1L
            }
            n++
            if (n % 5 == 0) {
                val len = looper.sessionLengthSamples
                loopPosMs = pos * 1000 / looper.sampleRate
                loopProgress = when {
                    len > 0 -> pos.toFloat() / len
                    looper.clockRunning && quarter > 0 ->
                        (pos % MultiLooper.barSamples(looper.sampleRate, effBpm)).toFloat() /
                            MultiLooper.barSamples(looper.sampleRate, effBpm)
                    else -> 0f
                }
            }
        }
    }

    // Mode change (or leaving the screen) always stops Seq and releases its notes.
    DisposableEffect(mode) {
        onDispose { stopSeqPlayback() }
    }

    // Tuner: poll the mic reader's detected pitch into UI state ~15x/s.
    LaunchedEffect(tunerScreen) {
        if (!tunerScreen) return@LaunchedEffect
        while (true) {
            delay(66)
            val reading = PitchDetector.reading(tuner.frequency)
            tunerSignal = reading != null
            tunerNote = reading?.note ?: "—"
            tunerCents = reading?.cents ?: 0f
            tunerHz = tuner.frequency
        }
    }

    DisposableEffect(tuner) {
        activity.onPauseHook = {
            tunerScreen = false
            tuner.stop()
        }
        onDispose {
            activity.onPauseHook = null
            tuner.stop()
        }
    }

    DisposableEffect(engine) {
        engine.onFocusLoss = { stopAllAudio() }
        onDispose { engine.onFocusLoss = null }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Shell)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // —— Header: logo + speaker ——
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "HiChord",
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.SansSerif,
                color = Ink,
            )
            SpeakerGrill(modifier = Modifier.size(44.dp))
        }

        Spacer(modifier = Modifier.height(6.dp))

        // —— OLED / tuner / looper progress panel ——
        if (tunerScreen && menu == Menu.NONE) {
            TunerPanel(
                note = tunerNote,
                cents = tunerCents,
                hz = tunerHz,
                signal = tunerSignal,
                modifier = Modifier.fillMaxWidth(),
            )
        } else if (looperScreen && menu == Menu.NONE) {
            @Suppress("UNUSED_EXPRESSION") looperTick
            LooperPanel(
                looper = looper,
                progress = loopProgress,
                posMs = loopPosMs,
                onSelectTrack = { i ->
                    haptic()
                    looper.selectTrack(i)
                    looperTick++
                },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .background(DisplayBg, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            haptic()
                            inversion = (inversion + 1) % 4
                            persist()
                            if (heldDegrees.isNotEmpty() && mode != PlayMode.DRONE) refreshVoicing()
                        },
                        onLongPress = {
                            haptic()
                            inversion = 0
                            persist()
                            if (heldDegrees.isNotEmpty() && mode != PlayMode.DRONE) refreshVoicing()
                        },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    when (menu) {
                        Menu.KEY -> {
                            Text(
                                text = "KEY ${ChordTheory.keyName(keyIndex)}",
                                color = DisplayFg,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = "L/R key · U/D oct ${if (octave >= 0) "+" else ""}$octave",
                                color = DisplayFg.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Menu.SOUND -> {
                            Text(
                                text = preset.name.uppercase(),
                                color = DisplayFg,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = "L/R sound · U fx (${fxType.label}) · D env · C exit",
                                color = DisplayFg.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Menu.MODE -> {
                            Text(
                                text = buildString {
                                    append(mode.label.uppercase())
                                    when (mode) {
                                        PlayMode.ARP -> {
                                            append(" ")
                                            append(arpRateMs)
                                            append("ms")
                                        }
                                        PlayMode.REPEAT -> {
                                            append(" ")
                                            append(repeatDiv.label)
                                        }
                                        PlayMode.SEQ -> {
                                            @Suppress("UNUSED_EXPRESSION") seqTick
                                            append(" ")
                                            if (sequencer.playing) append("▶ ")
                                            append(sequencer.patternLabel())
                                        }
                                        PlayMode.DRUMS -> {
                                            append(" ")
                                            append(drumKit.label)
                                        }
                                        PlayMode.LOOPS -> {
                                            append(" ")
                                            append(loopGenre.label)
                                        }
                                        else -> Unit
                                    }
                                },
                                color = DisplayFg,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = when (mode) {
                                    PlayMode.ARP -> "L/R mode · U/D rate · C exit"
                                    PlayMode.REPEAT -> "L/R mode · U/D div · C exit"
                                    PlayMode.SEQ -> "L/R mode · U play · D clear · C exit"
                                    PlayMode.DRUMS -> "L/R mode · U/D kit · C exit"
                                    PlayMode.LOOPS -> "L/R mode · U/D genre · C exit"
                                    else -> "L/R mode · C exit"
                                },
                                color = DisplayFg.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Menu.NONE -> {
                            Text(
                                text = ChordTheory.keyName(keyIndex),
                                color = DisplayFg,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = when {
                                    heldDegrees.size >= 2 -> {
                                        val bass = chordLabel(keyIndex, heldDegrees.first(), Quality.DEFAULT, scale)
                                        val upper = chordLabel(keyIndex, heldDegrees.last(), quality, scale)
                                        "$upper/$bass"
                                    }
                                    heldDegrees.size == 1 -> {
                                        val d = heldDegrees.first()
                                        chordLabel(keyIndex, d, quality, scale)
                                    }
                                    else -> "press a chord"
                                },
                                color = DisplayFg.copy(alpha = 0.75f),
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (menu == Menu.NONE) {
                        Text(
                            text = "${quality.name} · ${scale.label}",
                            color = DisplayFg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            text = buildString {
                                append(mode.label)
                                when (mode) {
                                    PlayMode.ARP -> {
                                        append(" ")
                                        append(arpRateMs)
                                        append("ms")
                                    }
                                    PlayMode.REPEAT -> {
                                        append(" ")
                                        append(repeatDiv.label)
                                    }
                                    PlayMode.SEQ -> {
                                        @Suppress("UNUSED_EXPRESSION") seqTick
                                        append(" ")
                                        if (sequencer.playing) append("▶")
                                        append(sequencer.patternLabel())
                                    }
                                    PlayMode.DRUMS -> {
                                        append(" ")
                                        append(drumKit.label)
                                    }
                                    PlayMode.LOOPS -> {
                                        append(" ")
                                        append(loopGenre.label)
                                    }
                                    else -> Unit
                                }
                                append(" · ")
                                append(ChordTheory.inversionName(inversion))
                                if (fxType != FxType.OFF) {
                                    append(" · ")
                                    append(fxType.label)
                                }
                                if (bpm > 0) {
                                    append(" · ")
                                    append(bpm)
                                    append("bpm")
                                }
                            },
                            color = DisplayFg.copy(alpha = 0.75f),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    } else {
                        Text(
                            text = scale.label,
                            color = DisplayFg.copy(alpha = 0.6f),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // —— Hardware menu buttons: Key · Sound · Mode · Loop · Tune ——
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FnKey(
                label = "Key",
                value = ChordTheory.keyName(keyIndex),
                color = GreyBtn,
                textColor = Ink,
                active = menu == Menu.KEY,
                modifier = Modifier.weight(1f),
                onTap = {
                    haptic()
                    menu = Menu.NONE
                    applyKey((keyIndex + 1) % 12)
                    persist()
                    if (heldDegrees.isNotEmpty() && mode != PlayMode.DRONE) refreshVoicing()
                },
                onLongPress = { toggleMenu(Menu.KEY) },
            )
            FnKey(
                label = "Sound",
                value = preset.name,
                color = YellowBtn,
                textColor = Ink,
                active = menu == Menu.SOUND,
                modifier = Modifier.weight(1f),
                onTap = {
                    haptic()
                    menu = Menu.NONE
                    presetIndex = (presetIndex + 1) % Preset.FACTORY.size
                    persist()
                },
                onLongPress = { toggleMenu(Menu.SOUND) },
            )
            FnKey(
                label = "Mode",
                value = mode.label,
                color = RedBtn,
                textColor = Color.White,
                active = menu == Menu.MODE,
                modifier = Modifier.weight(1f),
                onTap = {
                    haptic()
                    menu = Menu.NONE
                    stopAllAudio()
                    val vals = PlayMode.entries
                    mode = vals[(mode.ordinal + 1) % vals.size]
                    persist()
                },
                onLongPress = { toggleMenu(Menu.MODE) },
            )
            FnKey(
                label = "Loop",
                value = if (looperScreen) "Open" else "Closed",
                color = LoopBtn,
                textColor = Ink,
                active = looperScreen,
                modifier = Modifier.weight(1f),
                onTap = { toggleLooperScreen() },
                onLongPress = { toggleLooperScreen() },
            )
            FnKey(
                label = "Tune",
                value = if (tunerScreen) "Open" else "Closed",
                color = TuneBtn,
                textColor = Color.White,
                active = tunerScreen,
                modifier = Modifier.weight(1f),
                onTap = { toggleTuner() },
                onLongPress = { toggleTuner() },
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // —— Scale chips (scroll) + V.LEAD + Bank + Glide ——
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Scale.entries.forEach { s ->
                val selected = scale == s
                Box(
                    modifier = Modifier
                        .width(52.dp)
                        .height(30.dp)
                        .background(
                            color = if (selected) Ink else Cream,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .pointerInput(s) {
                            detectTapGestures(onTap = {
                                haptic()
                                stopAllAudio()
                                scale = s
                                persist()
                            })
                        }
                        .semantics { contentDescription = "Scale ${s.label}" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = s.label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Color.White else Ink,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .width(64.dp)
                    .height(30.dp)
                    .background(
                        color = if (voiceLead) Ink else Cream,
                        shape = RoundedCornerShape(8.dp),
                    )
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {
                            haptic()
                            voiceLead = !voiceLead
                            persist()
                        })
                    }
                    .semantics { contentDescription = "Voice leading toggle" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "V.Lead",
                    fontSize = 12.sp,
                    fontWeight = if (voiceLead) FontWeight.Bold else FontWeight.Medium,
                    color = if (voiceLead) Color.White else Ink,
                )
            }
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(30.dp)
                    .background(
                        color = if (glideOn) Ink else Cream,
                        shape = RoundedCornerShape(8.dp),
                    )
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {
                            haptic()
                            glideOn = !glideOn
                            persist()
                        })
                    }
                    .semantics { contentDescription = "Glide toggle" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Glide",
                    fontSize = 12.sp,
                    fontWeight = if (glideOn) FontWeight.Bold else FontWeight.Medium,
                    color = if (glideOn) Color.White else Ink,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = when (menu) {
                Menu.NONE -> when {
                    tunerScreen -> "play a single note into the mic · tap Tune to close"
                    looperScreen -> "knob tap = rec/play · knob hold = clear · pad hold = mute"
                    else -> "drag stick = quality · knob tap = reset"
                }
                Menu.KEY -> "stick ←/→ key · ↑/↓ octave · tap Key to close"
                Menu.SOUND -> "stick ←/→ sound · ↑ fx · ↓ env · tap Sound to close"
                Menu.MODE -> when (mode) {
                    PlayMode.ARP -> "stick ←/→ mode · ↑/↓ rate · tap Mode to close"
                    PlayMode.REPEAT -> "stick ←/→ mode · ↑/↓ div · tap Mode to close"
                    PlayMode.SEQ -> "stick ←/→ mode · ↑ play · ↓ clear · tap Mode to close"
                    PlayMode.DRUMS -> "stick ←/→ mode · ↑/↓ kit · tap Mode to close"
                    PlayMode.LOOPS -> "stick ←/→ mode · ↑/↓ genre · tap Mode to close"
                    else -> "stick ←/→ mode · tap Mode to close"
                }
            },
            fontSize = 11.sp,
            color = Ink.copy(alpha = 0.5f),
        )

        Spacer(modifier = Modifier.height(4.dp))

        // —— Real drag joystick ——
        Joystick(
            onDir = { onJoy(it) },
            onKnobLongPress = {
                if (looperScreen) {
                    haptic()
                    looper.clearSelected()
                    looperTick++
                }
            },
            highlight = when (menu) {
                Menu.NONE -> when (quality) {
                    Quality.DEFAULT -> null
                    Quality.MAJOR, Quality.MINOR -> JoyDir.N
                    Quality.DOM7 -> JoyDir.NE
                    Quality.MAJ7 -> JoyDir.E
                    Quality.NINE -> JoyDir.SE
                    Quality.SUS4 -> JoyDir.S
                    Quality.SIXTH -> JoyDir.SW
                    Quality.DIM -> JoyDir.W
                    Quality.AUG -> JoyDir.NW
                }
                else -> null
            },
        )

        Spacer(modifier = Modifier.height(6.dp))

        // —— Pads: hardware order 2·4·6 / 1·3·5·7 ——
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (d in listOf(2, 4, 6)) {
                    PadButton(
                        degree = d,
                        chord = if (mode == PlayMode.DRUMS || mode == PlayMode.LOOPS) {
                            DrumSynth.voiceForDegree(d).label
                        } else {
                            chordLabel(keyIndex, d, quality, scale)
                        },
                        held = d in heldDegrees,
                        modifier = Modifier.weight(1f),
                        onPress = { pressDegree(d) },
                        onRelease = { releaseDegree(d) },
                        onLongPress = {
                            if (looperScreen) {
                                haptic()
                                looper.toggleMute(d - 1)
                                persist()
                                looperTick++
                            }
                        },
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.25f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (d in listOf(1, 3, 5, 7)) {
                    PadButton(
                        degree = d,
                        chord = if (mode == PlayMode.DRUMS || mode == PlayMode.LOOPS) {
                            DrumSynth.voiceForDegree(d).label
                        } else {
                            chordLabel(keyIndex, d, quality, scale)
                        },
                        held = d in heldDegrees,
                        modifier = Modifier.weight(1f),
                        onPress = { pressDegree(d) },
                        onRelease = { releaseDegree(d) },
                        onLongPress = {
                            if (looperScreen) {
                                haptic()
                                looper.toggleMute(d - 1)
                                persist()
                                looperTick++
                            }
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // —— Volume + tap tempo ——
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Vol",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                modifier = Modifier.semantics { contentDescription = "Volume" },
            )
            Slider(
                value = volume,
                onValueChange = { v ->
                    volume = v
                    engine.setVolume(v)
                },
                onValueChangeFinished = { persist() },
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = "Volume slider" },
            )
            Text(
                text = "${(volume * 100).toInt()}%",
                fontSize = 13.sp,
                color = Ink,
                modifier = Modifier.width(44.dp),
                textAlign = TextAlign.End,
            )
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .background(
                        color = if (bpm > 0) Ink else Cream,
                        shape = RoundedCornerShape(8.dp),
                    )
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { onTapTempo() })
                    }
                    .semantics { contentDescription = "Tap tempo" }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (bpm > 0) "TAP $bpm" else "TAP",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (bpm > 0) Color.White else Ink,
                )
            }
        }
    }
}

/** Direction from a drag offset (x right, y down). */
private fun dirFromOffset(dx: Float, dy: Float): JoyDir? {
    val dist = sqrt(dx * dx + dy * dy)
    if (dist < 18f) return JoyDir.C
    val angle = Math.toDegrees(atan2(-dy.toDouble(), dx.toDouble())) // 0° = right, CCW
    return when {
        angle >= -22.5 && angle < 22.5 -> JoyDir.E
        angle >= 22.5 && angle < 67.5 -> JoyDir.NE
        angle >= 67.5 && angle < 112.5 -> JoyDir.N
        angle >= 112.5 && angle < 157.5 -> JoyDir.NW
        angle >= 157.5 || angle < -157.5 -> JoyDir.W
        angle >= -157.5 && angle < -112.5 -> JoyDir.SW
        angle >= -112.5 && angle < -67.5 -> JoyDir.S
        else -> JoyDir.SE
    }
}

@Composable
private fun Joystick(
    onDir: (JoyDir) -> Unit,
    highlight: JoyDir?,
    onKnobLongPress: () -> Unit = {},
) {
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }
    val cell = 120.dp
    val maxPull = 36.dp

    Box(
        modifier = Modifier
            .size(cell)
            .background(JoyBg, RoundedCornerShape(50))
            .pointerInput(Unit) {
                val maxPx = maxPull.toPx()
                val threshold = 16.dp.toPx()
                var totalX = 0f
                var totalY = 0f
                detectDragGestures(
                    onDragStart = {
                        totalX = 0f
                        totalY = 0f
                    },
                    onDrag = { change, amount ->
                        totalX += amount.x
                        totalY += amount.y
                        val len = sqrt(totalX * totalX + totalY * totalY)
                        if (len > maxPx) {
                            totalX = totalX * maxPx / len
                            totalY = totalY * maxPx / len
                        }
                        knobX = totalX
                        knobY = totalY
                        change.consume()
                    },
                    onDragEnd = {
                        val len = sqrt(totalX * totalX + totalY * totalY)
                        val dir = dirFromOffset(totalX, totalY)
                        knobX = 0f
                        knobY = 0f
                        if (dir != null && len >= threshold) {
                            onDir(dir)
                        }
                    },
                    onDragCancel = {
                        knobX = 0f
                        knobY = 0f
                    },
                )
            }
            .semantics { contentDescription = "Joystick — drag for direction, tap knob to reset" },
        contentAlignment = Alignment.Center,
    ) {
        // direction ticks
        val tickColor = Ink.copy(alpha = 0.35f)
        listOf(
            Offset(0f, -44f) to "↑",
            Offset(44f, 0f) to "→",
            Offset(0f, 44f) to "↓",
            Offset(-44f, 0f) to "←",
        ).forEach { (off, label) ->
            Text(
                text = label,
                fontSize = 12.sp,
                color = tickColor,
                modifier = Modifier.offset { IntOffset(off.x.roundToInt(), off.y.roundToInt()) },
            )
        }
        // highlight flash for current quality direction
        if (highlight != null && highlight != JoyDir.C) {
            val hx = when (highlight) {
                JoyDir.NE, JoyDir.E, JoyDir.SE -> 34f
                JoyDir.NW, JoyDir.W, JoyDir.SW -> -34f
                else -> 0f
            }
            val hy = when (highlight) {
                JoyDir.NW, JoyDir.N, JoyDir.NE -> -34f
                JoyDir.SW, JoyDir.S, JoyDir.SE -> 34f
                else -> 0f
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .offset { IntOffset(hx.dp.toPx().roundToInt(), hy.dp.toPx().roundToInt()) }
                    .background(Color(0xFF5B7CFA), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "•",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        // knob
        Box(
            modifier = Modifier
                .offset { IntOffset(knobX.roundToInt(), knobY.roundToInt()) }
                .size(48.dp)
                .background(Color(0xFF3A3A3A), CircleShape)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onDir(JoyDir.C) },
                        onLongPress = { onKnobLongPress() },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .background(Cream, CircleShape),
            )
        }
    }
}

@Composable
private fun FnKey(
    label: String,
    value: String,
    color: Color,
    textColor: Color,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    Column(
        modifier = modifier
            .height(54.dp)
            .background(color, RoundedCornerShape(10.dp))
            .pointerInput(label) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() },
                )
            }
            .semantics { contentDescription = "$label $value. Tap to change, hold for menu." }
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor.copy(alpha = 0.85f),
            maxLines = 1,
        )
        Text(
            text = if (active) "▾ $value" else value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PadButton(
    degree: Int,
    chord: String,
    held: Boolean,
    modifier: Modifier = Modifier,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    onLongPress: () -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(
                color = if (held) Color(0xFFB8E0B8) else Cream,
                shape = RoundedCornerShape(12.dp),
            )
            .pointerInput(degree) {
                detectTapGestures(
                    onPress = {
                        onPress()
                        try {
                            tryAwaitRelease()
                        } finally {
                            onRelease()
                        }
                    },
                    onLongPress = { onLongPress() },
                )
            }
            .semantics { contentDescription = "Chord degree $degree, $chord" },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 24.dp)
                    .background(CreamDark, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = degree.toString(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Ink,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = chord,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = Ink,
            )
        }
    }
}

/** Expanded looper dashboard in the OLED slot: transport state, loop progress, track chips. */
@Composable
private fun LooperPanel(
    looper: MultiLooper,
    progress: Float,
    posMs: Long,
    onSelectTrack: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sel = looper.selectedTrack
    val selTrack = if (sel < looper.trackCount) looper.tracks[sel] else null
    val lenSamples = looper.sessionLengthSamples
    val timeText = when {
        lenSamples > 0 -> "%.1f / %.1f s".format(posMs / 1000f, lenSamples.toFloat() / looper.sampleRate)
        looper.clockRunning -> "%.1f s · bar".format(posMs / 1000f)
        else -> "— s"
    }
    val stateText = if (selTrack == null) {
        "METRO ${if (looper.metronomeMuted) "OFF" else "ON"}"
    } else {
        "T${sel + 1} ${selTrack.state.icon(selTrack.muted)} ${selTrack.state.shortName(selTrack.muted)}"
    }
    Column(
        modifier = modifier
            .background(DisplayBg, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "LOOPER",
                color = DisplayFg,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = stateText,
                color = DisplayFg.copy(alpha = 0.85f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = timeText,
                color = DisplayFg.copy(alpha = 0.75f),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp),
        ) {
            val r = 4.dp.toPx()
            drawRoundRect(color = Color(0xFF3A4046), cornerRadius = CornerRadius(r, r))
            val w = size.width * progress.coerceIn(0f, 1f)
            if (w > 0f) {
                drawRoundRect(
                    color = DisplayFg,
                    size = Size(w, size.height),
                    cornerRadius = CornerRadius(r, r),
                )
            }
            for (q in 1..3) { // quarter-note ticks
                val x = size.width * q / 4f
                drawRect(
                    color = Color(0xFF1E2124),
                    topLeft = Offset(x - 1.dp.toPx(), 0f),
                    size = Size(2.dp.toPx(), size.height),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (i in 0..looper.trackCount) {
                val track = if (i < looper.trackCount) looper.tracks[i] else null
                TrackChip(
                    label = if (track == null) "MET" else "${i + 1}",
                    icon = if (track == null) {
                        if (looper.metronomeMuted) 'x' else '♪'
                    } else {
                        track.state.icon(track.muted)
                    },
                    selected = i == sel,
                    onClick = { onSelectTrack(i) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "tap chip = select · knob tap = rec/play · MET + knob = click · hold pad = mute · hold knob = clear",
            color = DisplayFg.copy(alpha = 0.55f),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun TrackChip(
    label: String,
    icon: Char,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .background(
                color = if (selected) DisplayFg.copy(alpha = 0.22f) else Color(0xFF2A2F33),
                shape = RoundedCornerShape(6.dp),
            )
            .pointerInput(Unit) { detectTapGestures(onTap = { onClick() }) }
            .semantics { contentDescription = "Loop track $label" },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                fontSize = 9.sp,
                color = DisplayFg.copy(alpha = 0.65f),
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = icon.toString(),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = DisplayFg,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun TunerPanel(
    note: String,
    cents: Float,
    hz: Float,
    signal: Boolean,
    modifier: Modifier = Modifier,
) {
    val inTune = signal && abs(cents) <= 5f
    Column(
        modifier = modifier
            .background(DisplayBg, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "TUNER",
                color = DisplayFg,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = if (signal) "%.0f Hz".format(hz) else "— Hz",
                color = DisplayFg.copy(alpha = 0.75f),
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = if (signal) "%+.0f¢".format(cents) else "—",
                color = when {
                    !signal -> DisplayFg.copy(alpha = 0.4f)
                    inTune -> Color(0xFF7DFCA8)
                    else -> Color(0xFFF0B90B)
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = note,
            fontSize = 34.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            color = when {
                inTune -> Color(0xFF7DFCA8)
                signal -> Color.White
                else -> DisplayFg.copy(alpha = 0.45f)
            },
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
        ) {
            val r = 5.dp.toPx()
            drawRoundRect(color = Color(0xFF3A4046), cornerRadius = CornerRadius(r, r))
            // Center (in-tune) tick.
            drawRect(
                color = DisplayFg.copy(alpha = 0.55f),
                topLeft = Offset(size.width / 2 - 1.dp.toPx(), 4.dp.toPx()),
                size = Size(2.dp.toPx(), size.height - 8.dp.toPx()),
            )
            // Edge ticks at ±50 cents.
            for (x in listOf(8.dp.toPx(), size.width - 8.dp.toPx())) {
                drawRect(
                    color = DisplayFg.copy(alpha = 0.3f),
                    topLeft = Offset(x - 1.dp.toPx(), 7.dp.toPx()),
                    size = Size(2.dp.toPx(), size.height - 14.dp.toPx()),
                )
            }
            val margin = 12.dp.toPx()
            val x = size.width / 2 +
                (cents.coerceIn(-50f, 50f) / 50f) * (size.width / 2 - margin)
            if (signal) {
                val color = when {
                    abs(cents) <= 5f -> Color(0xFF7DFCA8)
                    abs(cents) <= 15f -> Color(0xFFF0B90B)
                    else -> Color(0xFFE2574C)
                }
                drawCircle(color = color, radius = 8.dp.toPx(), center = Offset(x, size.height / 2))
            } else {
                drawCircle(
                    color = DisplayFg.copy(alpha = 0.35f),
                    radius = 6.dp.toPx(),
                    center = Offset(size.width / 2, size.height / 2),
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "play a single note into the mic",
            color = DisplayFg.copy(alpha = 0.55f),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun SpeakerGrill(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val rows = 7
        val cols = 7
        val dotR = 2.5.dp.toPx()
        val gapX = size.width / cols
        val gapY = size.height / rows
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val dx = c - (cols - 1) / 2f
                val dy = r - (rows - 1) / 2f
                if (dx * dx + dy * dy > 9f) continue
                drawCircle(
                    color = Color(0xFF3A3A3A),
                    radius = dotR,
                    center = Offset(gapX / 2 + c * gapX, gapY / 2 + r * gapY),
                )
            }
        }
    }
}
