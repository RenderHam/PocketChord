package com.renderham.pocketchord

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.midi.MidiManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt
import com.renderham.pocketchord.audio.AudioEngine
import com.renderham.pocketchord.audio.DrumKit
import com.renderham.pocketchord.audio.DrumPatterns
import com.renderham.pocketchord.audio.DrumSynth
import com.renderham.pocketchord.audio.EnvelopePreset
import com.renderham.pocketchord.audio.FxType
import com.renderham.pocketchord.audio.LoopGenre
import com.renderham.pocketchord.audio.MidiOut
import com.renderham.pocketchord.audio.PitchDetector
import com.renderham.pocketchord.audio.Preset
import com.renderham.pocketchord.audio.SampleStore
import com.renderham.pocketchord.audio.TapTempo
import com.renderham.pocketchord.preset.PresetSnapshot
import com.renderham.pocketchord.theory.ArpOrder
import com.renderham.pocketchord.theory.ChordTheory
import com.renderham.pocketchord.theory.HiroEvent
import com.renderham.pocketchord.theory.HiroSong
import com.renderham.pocketchord.theory.Quality
import com.renderham.pocketchord.theory.Randomizer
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
private val JoyBg = Color(0xFFD8D4CC)

private const val LONG_PRESS_MS = 500L

/** Set once per process so activity recreation cannot stack crash handlers. */
private var crashClipboardArmed = false

/** Chord Hiro hit windows (ms of offset from the ideal beat). */
private const val HIT_PERFECT_MS = 60f
private const val HIT_GREAT_MS = 120f
private const val HIT_OK_MS = 200f

/** Chord Hiro stages: level select → playing → results. */
enum class HiroStage { SELECT, PLAY, RESULTS }

/** User setup captured when a Hiro song starts, restored when it ends. */
data class HiroSaved(val key: Int, val preset: Int, val bpm: Int, val scale: Scale, val quality: Quality)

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
    HIRO("HIRO"),
    MIC("MIC"),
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
enum class Menu { NONE, KEY, SOUND, MODE, PRESET }

/** Preset-slot confirmation step: ask first, per the manual (up = yes, down = no). */
enum class PresetConfirm { SAVE, LOAD }

/** Joystick 8-way + center. */
enum class JoyDir { NW, N, NE, W, C, E, SW, S, SE }

class MainActivity : ComponentActivity() {
    private var engine: AudioEngine? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    var onPauseHook: (() -> Unit)? = null
    var onResumeHook: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        armCrashClipboard()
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

    /**
     * Diagnostic: any uncaught crash copies its full stack trace to the clipboard
     * (and logcat) so it can be pasted out — the log buffer rotates too fast to
     * retrieve it otherwise. Chains to the system handler so normal crash
     * behaviour (dialog + process death) is unchanged.
     */
    private fun armCrashClipboard() {
        if (crashClipboardArmed) return
        crashClipboardArmed = true
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                Log.e("PocketChord", "uncaught crash", error)
                getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("PocketChord crash", Log.getStackTraceString(error)))
            }
            prev?.uncaughtException(thread, error)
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
        onPauseHook?.invoke()
        engine?.allNotesOff()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        onResumeHook?.invoke()
    }

    override fun onDestroy() {
        focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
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
    var vocoderOn by remember { mutableStateOf(prefs.getBoolean("voc", false)) }
    /** MIDI out: chip state, flash status, and whether the user wanted it at boot. */
    var midiOn by remember { mutableStateOf(false) }
    var midiStatus by remember { mutableStateOf<String?>(null) }
    val midiWanted = remember { prefs.getBoolean("midi", false) }
    /** Mic Sample recording state (MIC mode, hold pad 1). */
    var recording by remember { mutableStateOf(false) }
    var recTick by remember { mutableIntStateOf(0) }
    var micStatus by remember { mutableStateOf<String?>(null) }
    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val recData = remember { java.util.Collections.synchronizedList(mutableListOf<Float>()) }
    var recJob by remember { mutableStateOf<Job?>(null) }
    /** Chord Hiro game state. */
    var hiroStage by remember { mutableStateOf(HiroStage.SELECT) }
    var hiroLevel by remember { mutableIntStateOf(0) }
    var hiroPractice by remember { mutableStateOf(false) }
    var hiroSpeed by remember { mutableFloatStateOf(100f) }
    var hiroIndex by remember { mutableIntStateOf(0) }
    var hiroStreak by remember { mutableIntStateOf(0) }
    var hiroBest by remember { mutableIntStateOf(0) }
    var hiroScore by remember { mutableStateOf(IntArray(4)) } // P, G, O, M
    var hiroSongTime by remember { mutableFloatStateOf(0f) }
    var hiroFeedback by remember { mutableStateOf<String?>(null) }
    var hiroEvents by remember { mutableStateOf<List<HiroEvent>>(emptyList()) }
    var hiroEventMs by remember { mutableStateOf(FloatArray(0)) }
    var hiroSaved by remember { mutableStateOf<HiroSaved?>(null) }
    var hiroExitProgress by remember { mutableFloatStateOf(0f) }
    var hiroExitJob by remember { mutableStateOf<Job?>(null) }
    var arpOrder by remember {
        mutableStateOf(
            ArpOrder.entries[prefs.getInt("arpOrder", 0).coerceIn(0, ArpOrder.entries.size - 1)],
        )
    }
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
    /** Transient dice-splash text after a menu hold+click randomizer roll. */
    var randomFlash by remember { mutableStateOf<String?>(null) }
    /** Fn-button press tracking (menu open + button held + stick click = randomize). */
    var keyHeld by remember { mutableStateOf(false) }
    var soundHeld by remember { mutableStateOf(false) }
    var modeHeld by remember { mutableStateOf(false) }
    /** Sound+Mode pressed together opened P1–P4; swallows that gesture's own taps. */
    var comboGuard by remember { mutableStateOf(false) }
    var presetSel by remember { mutableIntStateOf(0) }
    var presetConfirm by remember { mutableStateOf<PresetConfirm?>(null) }
    var presetStatus by remember { mutableStateOf<String?>(null) }
    var slotData by remember {
        mutableStateOf(List(4) { i -> prefs.getString("userPreset${i + 1}", null) })
    }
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
            .putBoolean("voc", vocoderOn)
            .putBoolean("midi", midiOn)
            .putInt("arpRate", arpRateMs)
            .putInt("arpOrder", arpOrder.ordinal)
            .putString("repeatDiv", repeatDiv.name)
            .putInt("bpm", bpm)
            .putString("drumKit", drumKit.name)
            .putString("loopGenre", loopGenre.name)
            .apply()
    }

    val activity = LocalContext.current as MainActivity
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pendingMicAction
        pendingMicAction = null
        if (granted) {
            action?.invoke()
        } else {
            Toast.makeText(activity, "Microphone permission is required", Toast.LENGTH_SHORT).show()
        }
    }

    fun withMicPermission(action: () -> Unit) {
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            action()
        } else {
            pendingMicAction = action
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun toggleVocoder() {
        haptic()
        if (vocoderOn) {
            vocoderOn = false
            engine.setVocoder(false)
            persist()
        } else {
            withMicPermission {
                vocoderOn = true
                engine.setVocoder(true)
                persist()
            }
        }
    }

    val midiOut = remember {
        MidiOut(activity.getSystemService(Context.MIDI_SERVICE) as? MidiManager)
    }

    fun toggleMidi() {
        haptic()
        if (midiOn) {
            midiOn = false
            midiOut.panic()
            midiOut.close()
            midiStatus = "MIDI OFF"
            persist()
        } else {
            midiOut.open { ok ->
                if (ok) {
                    midiOn = true
                    midiStatus = "MIDI ON"
                    persist()
                } else {
                    midiStatus = "NO MIDI"
                }
            }
        }
    }

    // —— Mic Sample: hold pad 1 in MIC mode, ≤3 s, auto-tune to C → Lead ——

    fun stopMicRecording(commit: Boolean) {
        if (!recording) return
        recording = false
        recJob?.cancel()
        recJob = null
        engine.micRelease()
        if (!commit) {
            recData.clear()
            return
        }
        val raw = FloatArray(recData.size)
        for (i in recData.indices) raw[i] = recData[i]
        recData.clear()
        val data = SampleStore.trim(raw, engine.sampleRate)
        val f0 = if (data.isEmpty()) null else PitchDetector.detect(data, engine.sampleRate)
        if (f0 == null) {
            micStatus = "NO PITCH"
            return
        }
        engine.sampler.load(data, f0)
        SampleStore.save(activity.filesDir, data, f0)
        micStatus = "SAVED"
        mode = PlayMode.LEAD
        persist()
    }

    fun startMicRecording() {
        if (recording) return
        withMicPermission {
            recData.clear()
            micStatus = null
            val started = engine.micCapture { window, n ->
                for (i in 0 until n) recData.add(window[i])
            }
            if (!started) {
                micStatus = "NO MIC"
                return@withMicPermission
            }
            recording = true
            recTick = 0
            recJob = scope.launch {
                delay(3_000)
                if (recording) stopMicRecording(commit = true)
            }
        }
    }

    // —— Chord Hiro: rhythm game over authored progressions ——

    fun hiroRestore() {
        val s = hiroSaved ?: return
        hiroSaved = null
        keyIndex = s.key
        presetIndex = s.preset
        bpm = s.bpm
        scale = s.scale
        quality = s.quality
        persist()
    }

    fun hiroExitCancel() {
        hiroExitJob?.cancel()
        hiroExitJob = null
        hiroExitProgress = 0f
    }

    fun hiroToSelect() {
        hiroExitCancel()
        hiroStage = HiroStage.SELECT
        hiroRestore()
    }

    fun hiroStart(level: Int) {
        val idx = level.coerceIn(0, HiroSong.songs.size - 1)
        val song = HiroSong.songs[idx]
        if (hiroSaved == null) {
            hiroSaved = HiroSaved(keyIndex, presetIndex, bpm, scale, quality)
        }
        hiroLevel = idx
        keyIndex = song.key
        presetIndex = song.preset
        bpm = song.bpm
        scale = Scale.MAJOR
        quality = Quality.DEFAULT
        hiroEvents = song.events
        hiroEventMs = song.eventMs()
        hiroIndex = 0
        hiroStreak = 0
        hiroScore = IntArray(4)
        hiroFeedback = null
        hiroSongTime = 0f
        hiroSpeed = if (hiroPractice) 75f else 100f
        hiroExitCancel()
        hiroStage = HiroStage.PLAY
        persist()
    }

    fun hiroCommit(label: String, bucket: Int) {
        val s = hiroScore.copyOf()
        s[bucket]++
        hiroScore = s
        if (bucket < 3) {
            hiroStreak++
            if (hiroStreak > hiroBest) hiroBest = hiroStreak
        } else {
            hiroStreak = 0
        }
        hiroFeedback = label
        hiroIndex++
        if (hiroIndex >= hiroEventMs.size) {
            scope.launch {
                delay(800)
                if (hiroStage == HiroStage.PLAY) hiroStage = HiroStage.RESULTS
            }
        }
    }

    fun hiroJudge(degree: Int) {
        if (hiroStage != HiroStage.PLAY) return
        val idx = hiroIndex
        if (idx >= hiroEventMs.size) return
        val offset = hiroSongTime - hiroEventMs[idx]
        if (offset < -HIT_OK_MS) return // too early — wait for the hit line
        val ev = hiroEvents[idx]
        val right = degree == ev.degree && (ev.quality == null || quality == ev.quality)
        if (!right) {
            hiroCommit("MISS", 3)
        } else {
            val a = abs(offset)
            when {
                a <= HIT_PERFECT_MS -> hiroCommit("PERFECT", 0)
                a <= HIT_GREAT_MS -> hiroCommit("GREAT", 1)
                else -> hiroCommit("OK", 2)
            }
        }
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
        val order = arpOrder
        var step = 0
        val rate = arpRateMs
        arpJob = scope.launch {
            while (true) {
                val f = seq[order.noteAt(step, seq.size)]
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
        if (recording) stopMicRecording(commit = false)
        if (hiroStage != HiroStage.SELECT) hiroToSelect()
        engine.sampler.noteOff()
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
        val useSample = mode == PlayMode.LEAD && engine.sampler.loaded
        toStop.forEach { f ->
            if (useSample) engine.sampler.noteOff() else engine.noteOff(f)
        }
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
            useSample -> toStart.forEach { engine.sampler.noteOn(it) }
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
        if (mode == PlayMode.MIC) {
            haptic()
            if (menu != Menu.NONE) {
                menu = Menu.NONE
                return
            }
            if (degree == 1) startMicRecording()
            return
        }
        if (mode == PlayMode.HIRO) {
            if (menu != Menu.NONE) {
                haptic()
                menu = Menu.NONE
                return
            }
            if (hiroStage == HiroStage.PLAY && degree !in heldDegrees) hiroJudge(degree)
            // fall through — the pads still play the chord you hit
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
        if (mode == PlayMode.MIC) {
            if (degree == 1) stopMicRecording(commit = true)
            return
        }
        if (degree !in heldDegrees) return
        heldDegrees = heldDegrees - degree
        if (mode == PlayMode.DRONE) {
            // keep latched sound; only rebuild if other pads still held
            if (heldDegrees.isNotEmpty()) refreshVoicing()
            return
        }
        refreshVoicing()
    }

    fun hiroJoy(dir: JoyDir) {
        when (hiroStage) {
            HiroStage.SELECT -> when (dir) {
                JoyDir.W -> hiroLevel = (hiroLevel + HiroSong.songs.size - 1) % HiroSong.songs.size
                JoyDir.E -> hiroLevel = (hiroLevel + 1) % HiroSong.songs.size
                JoyDir.S -> hiroPractice = !hiroPractice
                JoyDir.C -> hiroStart(hiroLevel)
                else -> Unit
            }
            HiroStage.PLAY -> when (dir) {
                JoyDir.C -> Unit
                JoyDir.N, JoyDir.S -> {
                    // Speed belongs to practice — but a quality hit needs the stick.
                    val needsQuality = hiroEvents.getOrNull(hiroIndex)?.quality != null
                    if (hiroPractice && !needsQuality) {
                        hiroSpeed = (hiroSpeed + if (dir == JoyDir.N) 5f else -5f)
                            .coerceIn(50f, 100f)
                    } else {
                        quality = qualityForDir(dir, quality)
                        persist()
                        if (heldDegrees.isNotEmpty()) refreshVoicing()
                    }
                }
                else -> {
                    quality = qualityForDir(dir, quality)
                    persist()
                    if (heldDegrees.isNotEmpty()) refreshVoicing()
                }
            }
            HiroStage.RESULTS -> if (dir == JoyDir.C) hiroStart((hiroLevel + 1) % HiroSong.songs.size)
        }
    }

    fun hiroHoldStart() {
        if (hiroStage == HiroStage.SELECT || hiroExitJob?.isActive == true) return
        hiroExitProgress = 0f
        hiroExitJob = scope.launch {
            for (i in 1..20) {
                delay(15) // ~0.3 s after the 0.5 s long-press → ~0.8 s total
                hiroExitProgress = i / 20f
            }
            hiroExitJob = null
            hiroExitProgress = 0f
            hiroStage = HiroStage.SELECT
            hiroRestore()
        }
    }

    fun hiroHoldRelease() {
        if (hiroExitJob?.isActive != true) return
        hiroExitJob?.cancel()
        hiroExitJob = null
        hiroExitProgress = 0f
    }

    fun refreshHeldChord() {
        if (heldDegrees.isNotEmpty() && mode != PlayMode.DRONE) refreshVoicing()
    }

    fun rollSound() {
        presetIndex = Randomizer.presetIndex()
        fxType = Randomizer.fx()
        envPreset = Randomizer.envelope()
    }

    fun showRandomFlash(text: String) {
        menu = Menu.NONE
        randomFlash = text
        persist()
    }

    /** Sound menu hold+click: new waveform/env/effects — key, tempo, rate stay. */
    fun randomSound() {
        rollSound()
        refreshHeldChord()
        showRandomFlash("RANDOMIZED SOUND")
    }

    /** Mode menu hold+click: new seq pattern, arp order and arp rate — sound stays. */
    fun randomPattern() {
        if (sequencer.playing) stopSeqPlayback()
        sequencer.writePattern(Randomizer.seqSteps())
        arpOrder = Randomizer.arpOrder()
        arpRateMs = Randomizer.arpRateMs()
        seqTick++
        refreshHeldChord()
        showRandomFlash("RANDOMIZED PATTERN")
    }

    /** Key menu hold+click: the full slot-machine — sound, key, scale, tempo, patterns. */
    fun randomAll() {
        rollSound()
        applyKey(Randomizer.key())
        scale = Randomizer.scale()
        bpm = Randomizer.bpm()
        if (sequencer.playing) stopSeqPlayback()
        sequencer.writePattern(Randomizer.seqSteps())
        arpOrder = Randomizer.arpOrder()
        arpRateMs = Randomizer.arpRateMs()
        seqTick++
        refreshHeldChord()
        showRandomFlash("RANDOMIZED ALL")
    }

    fun captureSnapshot(): PresetSnapshot = PresetSnapshot(
        key = keyIndex,
        octave = octave,
        scale = scale.name,
        inversion = inversion,
        preset = presetIndex,
        fx = fxType.name,
        env = envPreset.name,
        glide = glideOn,
        vlead = voiceLead,
        arpRate = arpRateMs,
        arpOrder = arpOrder.name,
        repeatDiv = repeatDiv.name,
        bpm = bpm,
        mode = mode.name,
        drumKit = drumKit.name,
        loopGenre = loopGenre.name,
        seq = sequencer.steps.joinToString(","),
    )

    fun applySnapshot(s: PresetSnapshot) {
        stopAllAudio()
        keyIndex = s.key.coerceIn(0, 11)
        octave = s.octave.coerceIn(-1, 1)
        runCatching { scale = Scale.valueOf(s.scale) }
        inversion = s.inversion.coerceIn(0, 3)
        presetIndex = s.preset.coerceIn(0, Preset.FACTORY.size - 1)
        runCatching { fxType = FxType.valueOf(s.fx) }
        runCatching { envPreset = EnvelopePreset.valueOf(s.env) }
        glideOn = s.glide
        voiceLead = s.vlead
        arpRateMs = s.arpRate.coerceIn(50, 500)
        runCatching { arpOrder = ArpOrder.valueOf(s.arpOrder) }
        runCatching { repeatDiv = RepeatDiv.valueOf(s.repeatDiv) }
        bpm = s.bpm
        runCatching { mode = PlayMode.valueOf(s.mode) }
        runCatching { drumKit = DrumKit.valueOf(s.drumKit) }
        runCatching { loopGenre = LoopGenre.valueOf(s.loopGenre) }
        runCatching {
            val steps = s.seq.split(",").map { it.toInt() }
            if (steps.size == sequencer.length) sequencer.writePattern(steps.toIntArray())
        }
        persist()
        refreshHeldChord()
    }

    fun openPresetMenu() {
        haptic()
        comboGuard = true
        presetConfirm = null
        presetStatus = null
        menu = Menu.PRESET
        if (mode == PlayMode.DRONE) stopAllAudio()
    }

    fun savePresetSlot() {
        val encoded = captureSnapshot().encode()
        slotData = slotData.toMutableList().also { it[presetSel] = encoded }
        prefs.edit().putString("userPreset${presetSel + 1}", encoded).apply()
        presetStatus = "SAVED"
    }

    fun loadPresetSlot() {
        val snap = slotData[presetSel]?.let { PresetSnapshot.decode(it) }
        if (snap == null) {
            presetStatus = "EMPTY"
            return
        }
        applySnapshot(snap)
        presetStatus = "LOADED"
    }

    fun onJoy(dir: JoyDir) {
        haptic()
        if (menu == Menu.NONE && mode == PlayMode.HIRO) {
            hiroJoy(dir)
            return
        }
        when (menu) {
            Menu.KEY -> when (dir) {
                JoyDir.W -> applyKey((keyIndex + 11) % 12)
                JoyDir.E -> applyKey((keyIndex + 1) % 12)
                JoyDir.N -> octave = (octave + 1).coerceAtMost(1)
                JoyDir.S -> octave = (octave - 1).coerceAtLeast(-1)
                JoyDir.C -> if (keyHeld) randomAll() else menu = Menu.NONE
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
                JoyDir.C -> if (soundHeld) randomSound() else menu = Menu.NONE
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
                JoyDir.C -> if (modeHeld) randomPattern() else menu = Menu.NONE
                else -> Unit
            }
            Menu.PRESET -> when (dir) {
                JoyDir.W -> {
                    presetSel = (presetSel + 3) % 4
                    presetConfirm = null
                    presetStatus = null
                }
                JoyDir.E -> {
                    presetSel = (presetSel + 1) % 4
                    presetConfirm = null
                    presetStatus = null
                }
                JoyDir.N -> when (presetConfirm) {
                    null -> presetConfirm = PresetConfirm.SAVE
                    PresetConfirm.SAVE -> {
                        savePresetSlot()
                        presetConfirm = null
                    }
                    PresetConfirm.LOAD -> {
                        loadPresetSlot()
                        presetConfirm = null
                    }
                }
                JoyDir.S -> when (presetConfirm) {
                    null -> {
                        if (slotData[presetSel] != null) {
                            presetConfirm = PresetConfirm.LOAD
                        } else {
                            presetStatus = "EMPTY"
                        }
                    }
                    else -> presetConfirm = null
                }
                JoyDir.C -> menu = Menu.NONE
                else -> Unit
            }
            Menu.NONE -> {
                quality = qualityForDir(dir, quality)
                persist()
                if (heldDegrees.isNotEmpty() && mode != PlayMode.DRONE) refreshVoicing()
                if (mode == PlayMode.DRONE && droneFreqs.isNotEmpty()) refreshVoicing()
            }
        }
    }

    fun toggleMenu(m: Menu) {
        if (comboGuard) return
        haptic()
        menu = if (menu == m) Menu.NONE else m
        if (menu != Menu.NONE) {
            // opening a menu stops drone latch so navigation is predictable
            if (mode == PlayMode.DRONE) stopAllAudio()
            if (recording) stopMicRecording(commit = false)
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

    // Mode change (or leaving the screen) always stops Seq and releases its notes.
    DisposableEffect(mode) {
        onDispose { stopSeqPlayback() }
    }

    // Dice splash clears itself after a beat ("wait for it to clear before you play").
    LaunchedEffect(randomFlash) {
        if (randomFlash != null) {
            delay(1_400)
            randomFlash = null
        }
    }

    // The Sound+Mode combo's own tap/long-press events must not fire after it
    // opens the preset menu; re-arm once both fingers are up and events settle.
    LaunchedEffect(soundHeld, modeHeld) {
        if (comboGuard && !soundHeld && !modeHeld) {
            delay(150)
            if (!soundHeld && !modeHeld) comboGuard = false
        }
    }

    // Preset confirmations (SAVED / LOADED / EMPTY) flash for a beat.
    LaunchedEffect(presetStatus) {
        if (presetStatus != null) {
            delay(1_500)
            presetStatus = null
        }
    }

    // The preset menu closes itself after 5s without input (per the manual).
    LaunchedEffect(menu, presetSel, presetConfirm) {
        if (menu == Menu.PRESET) {
            delay(5_000)
            if (menu == Menu.PRESET) menu = Menu.NONE
        }
    }

    // Restore the vocoder mic if it was on when the app was closed.
    LaunchedEffect(Unit) {
        if (vocoderOn) {
            val granted = ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) engine.setVocoder(true) else {
                vocoderOn = false
                persist()
            }
        }
    }

    // Restore the last mic take (survives power-off).
    LaunchedEffect(Unit) {
        val saved = SampleStore.load(activity.filesDir)
        if (saved != null) engine.sampler.load(saved.first, saved.second)
        if (midiWanted) toggleMidi()
    }

    // REC timer while pad 1 is held; mic status flashes for 2 s.
    LaunchedEffect(recording) {
        while (recording) {
            delay(100)
            recTick++
        }
    }
    LaunchedEffect(micStatus) {
        val status = micStatus ?: return@LaunchedEffect
        delay(2_000)
        if (micStatus == status) micStatus = null
    }
    LaunchedEffect(midiStatus) {
        val status = midiStatus ?: return@LaunchedEffect
        delay(2_000)
        if (midiStatus == status) midiStatus = null
    }

    // Chord Hiro clock: song time advances at the practice speed; auto-miss past the hit window.
    LaunchedEffect(hiroStage, hiroLevel) {
        if (hiroStage != HiroStage.PLAY) return@LaunchedEffect
        var last = SystemClock.uptimeMillis()
        while (true) {
            delay(16)
            val now = SystemClock.uptimeMillis()
            if (menu == Menu.NONE) {
                // clamp so a backgrounded/paused stretch can't fast-forward the song
                hiroSongTime += (now - last).coerceAtMost(100L) * (hiroSpeed / 100f)
                val idx = hiroIndex
                if (idx < hiroEventMs.size && hiroSongTime > hiroEventMs[idx] + HIT_OK_MS) {
                    hiroCommit("MISS", 3)
                }
            }
            last = now
        }
    }
    // PERFECT/GREAT/OK/MISS flash clears after 600 ms.
    LaunchedEffect(hiroFeedback) {
        if (hiroFeedback == null) return@LaunchedEffect
        delay(600)
        if (hiroFeedback != null) hiroFeedback = null
    }

    DisposableEffect(engine) {
        engine.onFocusLoss = { stopAllAudio() }
        engine.noteMirror = { f, on -> if (midiOn) midiOut.send(f, on) }
        midiOut.onDeviceLost = {
            midiOn = false
            midiStatus = "MIDI LOST"
            persist()
        }
        activity.onPauseHook = {
            if (recording) stopMicRecording(commit = false)
            if (hiroStage != HiroStage.SELECT) hiroToSelect()
            engine.setVocoder(false)
        }
        activity.onResumeHook = { if (vocoderOn) engine.setVocoder(true) }
        onDispose {
            engine.onFocusLoss = null
            engine.noteMirror = null
            midiOut.onDeviceLost = null
            midiOut.close()
            activity.onPauseHook = null
            activity.onResumeHook = null
        }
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

        // —— OLED ——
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
                    val flash = randomFlash
                    if (flash != null) {
                        Text(
                            text = flash,
                            color = DisplayFg,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            text = "hold menu + click stick = roll again",
                            color = DisplayFg.copy(alpha = 0.75f),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    } else when (menu) {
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
                                            append(arpOrder.label)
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
                        Menu.PRESET -> {
                            Text(
                                text = (0..3).joinToString("  ") { i ->
                                    (if (i == presetSel) ">" else "") +
                                        "P${i + 1}" +
                                        (if (slotData[i] != null) "*" else "")
                                },
                                color = DisplayFg,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = when {
                                    presetConfirm == PresetConfirm.SAVE ->
                                        "SAVE P${presetSel + 1}? · up = yes · down = no"
                                    presetConfirm == PresetConfirm.LOAD ->
                                        "LOAD P${presetSel + 1}? · up = yes · down = no"
                                    else ->
                                        presetStatus ?: "L/R slot · up save · down load"
                                },
                                color = DisplayFg.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Menu.NONE -> if (mode == PlayMode.HIRO) {
                            when (hiroStage) {
                                HiroStage.SELECT -> Text(
                                    text = HiroSong.songs[hiroLevel].name,
                                    color = DisplayFg,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                )
                                HiroStage.PLAY -> Text(
                                    text = hiroEvents.getOrNull(hiroIndex)?.let {
                                        chordLabel(keyIndex, it.degree, it.quality ?: Quality.DEFAULT, scale)
                                    } ?: "—",
                                    color = DisplayFg,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                )
                                HiroStage.RESULTS -> Text(
                                    text = "RESULTS",
                                    color = DisplayFg,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            Text(
                                text = when (hiroStage) {
                                    HiroStage.SELECT -> buildString {
                                        append("L")
                                        append(hiroLevel + 1)
                                        append("/")
                                        append(HiroSong.songs.size)
                                        append(" ")
                                        append(HiroSong.songs[hiroLevel].tier)
                                        if (hiroPractice) append(" · P")
                                    }
                                    HiroStage.PLAY -> hiroFeedback ?: hiroEvents
                                        .getOrNull(hiroIndex + 1)
                                        ?.let { "→ " + chordLabel(keyIndex, it.degree, it.quality ?: Quality.DEFAULT, scale) }
                                        ?: "—"
                                    HiroStage.RESULTS -> "best streak $hiroBest"
                                },
                                color = DisplayFg.copy(alpha = 0.75f),
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        } else {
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
                            text = if (mode == PlayMode.HIRO && hiroStage == HiroStage.PLAY) {
                                buildString {
                                    append("L")
                                    append(hiroLevel + 1)
                                    append(" ")
                                    append(HiroSong.songs[hiroLevel].tier)
                                    append(" ")
                                    append(hiroSpeed.toInt())
                                    append("%")
                                    if (hiroPractice) append(" P")
                                }
                            } else "${quality.name} · ${scale.label}",
                            color = DisplayFg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            text = buildString {
                                if (mode == PlayMode.HIRO && hiroExitProgress > 0f) {
                                    append("EXIT GAME [")
                                    val n = (hiroExitProgress * 10).toInt().coerceIn(0, 10)
                                    repeat(10) { i -> append(if (i < n) "#" else "-") }
                                    append("]")
                                    return@buildString
                                }
                                append(mode.label)
                                when (mode) {
                                    PlayMode.ARP -> {
                                        append(" ")
                                        append(arpOrder.label)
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
                                    PlayMode.MIC -> {
                                        append(" ")
                                        if (recording) {
                                            append("REC ")
                                            append(recTick / 10)
                                            append(".")
                                            append(recTick % 10)
                                        } else {
                                            append("hold1 rec")
                                        }
                                    }
                                    PlayMode.HIRO -> when (hiroStage) {
                                        HiroStage.SELECT -> append(" · L/R level · click = play")
                                        HiroStage.PLAY -> {
                                            append(" stk ")
                                            append(hiroStreak)
                                            append(" best ")
                                            append(hiroBest)
                                        }
                                        HiroStage.RESULTS -> {
                                            append(" P")
                                            append(hiroScore[0])
                                            append(" G")
                                            append(hiroScore[1])
                                            append(" O")
                                            append(hiroScore[2])
                                            append(" M")
                                            append(hiroScore[3])
                                            append(" · click = next")
                                        }
                                    }
                                    else -> Unit
                                }
                                if (micStatus != null) {
                                    append(" ")
                                    append(micStatus)
                                }
                                if (midiStatus != null) {
                                    append(" ")
                                    append(midiStatus)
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
                                if (vocoderOn) {
                                    append(" · VOC")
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

        Spacer(modifier = Modifier.height(8.dp))

        // —— 3 hardware menu buttons: Key · Sound · Mode ——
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
                onDown = { keyHeld = true },
                onUp = { keyHeld = false },
            )
            FnKey(
                label = "Sound",
                value = preset.name,
                color = YellowBtn,
                textColor = Ink,
                active = menu == Menu.SOUND,
                modifier = Modifier.weight(1f),
                onTap = {
                    if (!comboGuard) {
                        haptic()
                        menu = Menu.NONE
                        presetIndex = (presetIndex + 1) % Preset.FACTORY.size
                        persist()
                    }
                },
                onLongPress = { toggleMenu(Menu.SOUND) },
                onDown = {
                    soundHeld = true
                    if (modeHeld) openPresetMenu()
                },
                onUp = { soundHeld = false },
            )
            FnKey(
                label = "Mode",
                value = mode.label,
                color = RedBtn,
                textColor = Color.White,
                active = menu == Menu.MODE,
                modifier = Modifier.weight(1f),
                onTap = {
                    if (!comboGuard) {
                        haptic()
                        menu = Menu.NONE
                        stopAllAudio()
                        val vals = PlayMode.entries
                        mode = vals[(mode.ordinal + 1) % vals.size]
                        persist()
                    }
                },
                onLongPress = { toggleMenu(Menu.MODE) },
                onDown = {
                    modeHeld = true
                    if (soundHeld) openPresetMenu()
                },
                onUp = { modeHeld = false },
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
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .height(30.dp)
                    .background(
                        color = if (vocoderOn) Ink else Cream,
                        shape = RoundedCornerShape(8.dp),
                    )
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { toggleVocoder() })
                    }
                    .semantics { contentDescription = "Vocoder toggle" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "VOC",
                    fontSize = 12.sp,
                    fontWeight = if (vocoderOn) FontWeight.Bold else FontWeight.Medium,
                    color = if (vocoderOn) Color.White else Ink,
                )
            }
            Box(
                modifier = Modifier
                    .width(52.dp)
                    .height(30.dp)
                    .background(
                        color = if (midiOn) Ink else Cream,
                        shape = RoundedCornerShape(8.dp),
                    )
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { toggleMidi() })
                    }
                    .semantics { contentDescription = "MIDI output toggle" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "MIDI",
                    fontSize = 12.sp,
                    fontWeight = if (midiOn) FontWeight.Bold else FontWeight.Medium,
                    color = if (midiOn) Color.White else Ink,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = when (menu) {
                Menu.NONE ->
                    when {
                        mode == PlayMode.HIRO && hiroStage == HiroStage.PLAY ->
                            "pads in time · U/D speed (P) · hold stick = exit"
                        mode == PlayMode.HIRO ->
                            "L/R level · click = play · down = practice"
                        mode == PlayMode.MIC -> "hold pad 1 = record (≤3s) · auto-tunes to C"
                        mode == PlayMode.ARP -> "drag stick = quality · tap knob = reset · hold knob = arp order"
                        else -> "drag stick = quality · knob tap = reset"
                    }
                Menu.KEY -> "stick ←/→ key · ↑/↓ oct · hold Key+click = random all"
                Menu.SOUND -> "stick ←/→ sound · ↑ fx · ↓ env · hold Sound+click = rand sound"
                Menu.MODE -> when (mode) {
                    PlayMode.ARP -> "stick ←/→ mode · ↑/↓ rate · hold Mode+click = rand pattern"
                    PlayMode.REPEAT -> "stick ←/→ mode · ↑/↓ div · hold Mode+click = rand pattern"
                    PlayMode.SEQ -> "stick ←/→ mode · ↑ play · ↓ clear · hold Mode+click = rand"
                    PlayMode.DRUMS -> "stick ←/→ mode · ↑/↓ kit · hold Mode+click = rand pattern"
                    PlayMode.LOOPS -> "stick ←/→ mode · ↑/↓ genre · hold Mode+click = rand"
                    else -> "stick ←/→ mode · hold Mode+click = rand pattern"
                }
                Menu.PRESET -> "stick ←/→ slot · ↑ save · ↓ load · click = close"
            },
            fontSize = 11.sp,
            color = Ink.copy(alpha = 0.5f),
        )

        Spacer(modifier = Modifier.height(4.dp))

        // —— Real drag joystick ——
        Joystick(
            onDir = { onJoy(it) },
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
            onKnobHold = {
                if (menu == Menu.NONE && mode == PlayMode.ARP) {
                    haptic()
                    val vals = ArpOrder.entries
                    arpOrder = vals[(arpOrder.ordinal + 1) % vals.size]
                    persist()
                    refreshHeldChord()
                }
                if (menu == Menu.NONE && mode == PlayMode.HIRO) {
                    haptic()
                    hiroHoldStart()
                }
            },
            onKnobRelease = {
                if (menu == Menu.NONE && mode == PlayMode.HIRO) hiroHoldRelease()
            },
        )

        Spacer(modifier = Modifier.height(6.dp))

        // —— Pads: hardware order 2·4·6 / 1·3·5·7 ——
        val padLabel: (Int) -> String = { d ->
            when {
                mode == PlayMode.DRUMS || mode == PlayMode.LOOPS -> DrumSynth.voiceForDegree(d).label
                mode == PlayMode.MIC && d == 1 -> if (recording) "STOP" else "REC"
                else -> chordLabel(keyIndex, d, quality, scale)
            }
        }
        val padHeld: (Int) -> Boolean = { d ->
            if (mode == PlayMode.MIC) recording && d == 1 else d in heldDegrees
        }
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
                        chord = padLabel(d),
                        held = padHeld(d),
                        modifier = Modifier.weight(1f),
                        onPress = { pressDegree(d) },
                        onRelease = { releaseDegree(d) },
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
                        chord = padLabel(d),
                        held = padHeld(d),
                        modifier = Modifier.weight(1f),
                        onPress = { pressDegree(d) },
                        onRelease = { releaseDegree(d) },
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
    onKnobHold: () -> Unit = {},
    onKnobRelease: () -> Unit = {},
) {
    var knobX by remember { mutableFloatStateOf(0f) }
    var knobY by remember { mutableFloatStateOf(0f) }
    val touchSlop = LocalViewConfiguration.current.touchSlop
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
        // knob — tap = click, hold ≥500 ms = hold (release cancels)
        Box(
            modifier = Modifier
                .offset { IntOffset(knobX.roundToInt(), knobY.roundToInt()) }
                .size(48.dp)
                .background(Color(0xFF3A3A3A), CircleShape)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downPos = down.position
                        var held = false
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                if (!cancelled) {
                                    if (held) onKnobRelease() else onDir(JoyDir.C)
                                }
                                break
                            }
                            val dist = (change.position - downPos).getDistance()
                            if (dist > touchSlop && !held) {
                                cancelled = true // drag territory — outer gesture owns it
                                break
                            }
                            if (!held && change.uptimeMillis - down.uptimeMillis >= LONG_PRESS_MS) {
                                held = true
                                onKnobHold()
                            }
                        }
                    }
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
    onDown: () -> Unit = {},
    onUp: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .height(54.dp)
            .background(color, RoundedCornerShape(10.dp))
            .pointerInput(label) {
                detectTapGestures(
                    onPress = {
                        onDown()
                        try {
                            tryAwaitRelease()
                        } finally {
                            onUp()
                        }
                    },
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
