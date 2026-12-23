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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renderham.pocketchord.audio.ArmResult
import com.renderham.pocketchord.audio.AudioEngine
import com.renderham.pocketchord.audio.DrumKit
import com.renderham.pocketchord.audio.DrumPatterns
import com.renderham.pocketchord.audio.DrumSynth
import com.renderham.pocketchord.audio.DrumVoice
import com.renderham.pocketchord.audio.EnvelopePreset
import com.renderham.pocketchord.audio.FxType
import com.renderham.pocketchord.audio.LoopGenre
import com.renderham.pocketchord.audio.LoopState
import com.renderham.pocketchord.audio.LoopStore
import com.renderham.pocketchord.audio.MidiIn
import com.renderham.pocketchord.audio.MidiInParser
import com.renderham.pocketchord.audio.MidiOut
import com.renderham.pocketchord.audio.PitchDetector
import com.renderham.pocketchord.audio.Preset
import com.renderham.pocketchord.audio.SampleStore
import com.renderham.pocketchord.audio.TapTempo
import com.renderham.pocketchord.preset.PresetSnapshot
import com.renderham.pocketchord.theory.ArpOrder
import com.renderham.pocketchord.theory.ChordTheory
import com.renderham.pocketchord.theory.Quality
import com.renderham.pocketchord.theory.Randomizer
import com.renderham.pocketchord.theory.Scale
import com.renderham.pocketchord.theory.StepSequencer
import com.renderham.pocketchord.theory.VoiceLead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Set once per process so activity recreation cannot stack crash handlers. */
private var crashClipboardArmed = false

/** Points drawn by the display oscilloscope (~17 ms of output at 44.1 kHz). */
private const val SCOPE_POINTS = 768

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

    /** True between onResume and onPause — gates background MIDI note-ons. */
    @Volatile
    var isForeground = false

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

    /** Settings STATUS BAR row: hide/show the system status bar (top edge). */
    fun applyStatusBar(hide: Boolean) {
        val ctrl = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        if (hide) {
            ctrl.systemBarsBehavior =
                androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctrl.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        } else {
            ctrl.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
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
        isForeground = false
        onPauseHook?.invoke()
        engine?.allNotesOff()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        isForeground = true
        onResumeHook?.invoke()
    }

    override fun onDestroy() {
        focusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        engine?.stop()
        engine = null
        super.onDestroy()
    }
}

/** Manual's MIDI-in drum map: note → hit (36 kick · 38 snare · 42 CH · 46 OH · 56 bell). */
private fun drumVoiceForMidiNote(note: Int): DrumVoice? = when (note) {
    36 -> DrumVoice.KICK
    38 -> DrumVoice.SNARE
    42 -> DrumVoice.HAT_CH
    46 -> DrumVoice.HAT_OH
    56 -> DrumVoice.PERC
    else -> null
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
    /** App configuration (corner gear): voice pool, glide, bass, strum, fine-tune, vocoder. */
    var settings by remember { mutableStateOf(AppSettings.load(prefs)) }
    var settingsOpen by remember { mutableStateOf(false) }
    var vocoderOn by remember { mutableStateOf(prefs.getBoolean("voc", false)) }
    /** MIDI out: chip state, flash status, and whether the user wanted it at boot. */
    var midiOn by remember { mutableStateOf(false) }
    var midiStatus by remember { mutableStateOf<String?>(null) }
    /** OSC view: live output scope on the OLED (chip toggle + ring buffer). */
    var oscView by remember { mutableStateOf(prefs.getBoolean("osc", false)) }
    val scopeSamples = remember { FloatArray(SCOPE_POINTS) }
    var scopeTick by remember { mutableIntStateOf(0) }
    var fxStatus by remember { mutableStateOf<String?>(null) }
    val midiWanted = remember { prefs.getBoolean("midi", false) }
    /** Mic Sample recording state (MIC mode, hold pad 1). */
    var recording by remember { mutableStateOf(false) }
    var recTick by remember { mutableIntStateOf(0) }
    var micStatus by remember { mutableStateOf<String?>(null) }
    var pendingMicAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val recData = remember { java.util.Collections.synchronizedList(mutableListOf<Float>()) }
    var recJob by remember { mutableStateOf<Job?>(null) }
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
    /** Looper: 10 Hz state poll + transient status flash (LOADING/MEM). */
    var loopTick by remember { mutableIntStateOf(0) }
    var loopStatus by remember { mutableStateOf<String?>(null) }
    /** Metronome (blueprint track 7): click on the shared bar clock. */
    var metroOn by remember { mutableStateOf(prefs.getBoolean("metro", false)) }
    /** Mixer overlay: hold LOOP to open; stick picks T1–T6/MET (34b). */
    var mixerOpen by remember { mutableStateOf(false) }
    var mixerSel by remember { mutableIntStateOf(0) } // 0..5 = tracks, 6 = MET
    var loopTrack by remember { mutableIntStateOf(0) } // LOOP transport target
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
            .putBoolean("voc", vocoderOn)
            .putBoolean("osc", oscView)
            .putBoolean("midi", midiOn)
            .putInt("arpRate", arpRateMs)
            .putInt("arpOrder", arpOrder.ordinal)
            .putString("repeatDiv", repeatDiv.name)
            .putInt("bpm", bpm)
            .putBoolean("metro", metroOn)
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

    fun applyVocoderFxPolicy() {
        if (fxType in AudioEngine.VOCODER_BYPASS) {
            fxType = FxType.OFF
            fxStatus = "FX LIMIT"
            persist()
        }
    }

    fun setFxLimited(type: FxType, flash: Boolean = true): Boolean {
        if (vocoderOn && type in AudioEngine.VOCODER_BYPASS) {
            if (flash) fxStatus = "FX LIMIT"
            return false
        }
        fxType = type
        persist()
        return true
    }

    fun toggleVocoder() {
        haptic()
        if (vocoderOn) {
            vocoderOn = false
            engine.setVocoder(false)
            persist()
        } else {
            withMicPermission {
                vocoderOn = engine.setVocoder(true)
                if (vocoderOn) applyVocoderFxPolicy()
                persist()
            }
        }
    }

    val midiOut = remember {
        MidiOut(activity.getSystemService(Context.MIDI_SERVICE) as? MidiManager)
    }

    // MIDI In (settings gate): notes play the current sound with velocity;
    // Drums mode uses the manual's note map. Callbacks run on the main thread.
    val midiInParser = remember {
        MidiInParser(
            onNote = { note, vel ->
                // Ignore keys pressed while backgrounded (notes stop on pause).
                if (activity.isForeground) {
                    if (mode == PlayMode.DRUMS) {
                        drumVoiceForMidiNote(note)?.let { engine.drumHit(it, drumKit, vel / 127f) }
                    } else {
                        engine.noteOn(ChordTheory.midiToFreq(note), vel / 127f)
                    }
                }
            },
            onNoteEnd = { note -> engine.noteOff(ChordTheory.midiToFreq(note)) },
            onPanic = { engine.allNotesOff() },
        )
    }
    val midiIn = remember {
        MidiIn(activity.getSystemService(Context.MIDI_SERVICE) as? MidiManager, midiInParser).also {
            it.onDeviceLost = { midiStatus = "MIDI IN LOST" }
        }
    }
    DisposableEffect(settings.midiIn) {
        if (settings.midiIn) {
            midiIn.open { ok -> midiStatus = if (ok) "MIDI IN ON" else "NO MIDI IN" }
        } else {
            midiIn.close()
        }
        onDispose { midiIn.close() }
    }

    fun toggleMidi() {
        haptic()
        if (midiOn) {
            midiOn = false
            midiOut.stopClock()
            midiOut.panic()
            midiOut.close()
            midiStatus = "MIDI OFF"
            persist()
        } else {
            midiOut.open { ok ->
                if (ok) {
                    midiOn = true
                    midiStatus = "MIDI ON"
                    midiOut.startClock()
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
            engine.setDelayMs(TapTempo.quarterNoteMs(b))
            persist()
        }
    }

    /** LOOP chip tap: EMPTY→ARM·RECORDING→close·PLAYING⇄OVERDUB (blueprint §6A). */
    fun onLoopTap() {
        haptic()
        val looper = engine.looper
        when (looper.stateOf(loopTrack)) {
            LoopState.EMPTY -> {
                if (!looper.storeReady) {
                    loopStatus = "LOADING"
                    return
                }
                // B1: arming with no tempo sets 120 so the grid exists from bar one.
                if (bpm <= 0) {
                    bpm = 120
                    engine.setBpm(120)
                    persist()
                }
                when (looper.requestArm(loopTrack)) {
                    ArmResult.OK -> Unit
                    ArmResult.NO_MEM -> loopStatus = "MEM FULL"
                    ArmResult.NOT_READY -> loopStatus = "LOADING"
                    ArmResult.BUSY -> Unit
                }
            }
            LoopState.ARMED -> looper.cancelArm(loopTrack)
            LoopState.RECORDING -> looper.requestClose(loopTrack)
            LoopState.CLOSING -> Unit // close is quantized; taps land on the next take
            LoopState.PLAYING -> looper.setOverdub(loopTrack, true)
            LoopState.OVERDUB -> looper.setOverdub(loopTrack, false)
            LoopState.STOPPED -> looper.startTrack(loopTrack)
        }
    }

    /** LOOP hold: open/close the mixer overlay; clears live on the cells. */
    fun onLoopHold() {
        haptic()
        mixerOpen = !mixerOpen
        mixerSel = loopTrack
    }

    /** Compact transport glyph for the status line and mixer cells. */
    fun loopStateLabel(track: Int): String = when (engine.looper.stateOf(track)) {
        LoopState.ARMED -> "○ARM"
        LoopState.RECORDING -> "●REC"
        LoopState.CLOSING -> "●CLO"
        LoopState.PLAYING -> "▶"
        LoopState.OVERDUB -> "OD"
        LoopState.STOPPED -> "■"
        LoopState.EMPTY -> "·"
    }

    /** Stick ↑/↓ in the overlay: selected track level (or click level on MET). */
    fun nudgeMixerGain(dir: Int) {
        if (mixerSel == 6) {
            engine.metro.gain = (engine.metro.gain + dir * 0.1f).coerceIn(0f, 1f)
        } else {
            val tr = engine.looper.tracks[mixerSel]
            tr.gain = (tr.gain + dir * 0.1f).coerceIn(0f, 1f)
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

    /** Which chord tone the SLASH bass plays (manual: fifth, third on minor). */
    fun slashBassInterval(degree: Int): Int {
        val intervals = when (quality) {
            Quality.DEFAULT -> ChordTheory.diatonicTriad(scale, degree)
            Quality.MINOR -> intArrayOf(0, 3, 7)
            Quality.SUS4 -> intArrayOf(0, 5, 7)
            Quality.DIM -> intArrayOf(0, 3, 6)
            Quality.AUG -> intArrayOf(0, 4, 8)
            else -> intArrayOf(0, 4, 7) // major-family: fifth
        }
        return when {
            quality == Quality.SUS4 -> 5
            intervals[1] == 3 -> 3 // minor chord → its third (e.g. Amin/C)
            else -> intervals[2] // the chord's fifth (6 dim, 8 aug)
        }
    }

    /**
     * Manual BASS setting: note under the chord. ROOT = chord root −2 octaves;
     * SLASH = the chord's fifth (third on minor, suspended note on sus), −2 oct.
     */
    fun withBass(midis: IntArray, degree: Int): IntArray {
        val base = 48 + octave * 12
        val rootPc = ChordTheory.degreeRoot(keyIndex, degree, scale)
        val rootMidi = base + ((rootPc - base % 12 + 12) % 12)
        val interval = when (settings.bass) {
            BassMode.ROOT -> 0
            BassMode.SLASH -> slashBassInterval(degree)
            BassMode.OFF -> return midis
        }
        val bass = rootMidi - 24 + interval
        return (midis.toList() + bass).distinct().sorted().toIntArray()
    }

    fun freqsForDegree(degree: Int): FloatArray {
        val base = 48 + octave * 12
        var midis = ChordTheory.chordMidis(
            keyIndex, degree, quality,
            baseMidi = base, inversion = inversion, scale = scale,
        )
        if (settings.bass != BassMode.OFF) {
            midis = withBass(midis, degree)
        }
        return midis.map { ChordTheory.midiToFreq(it) }.toFloatArray()
    }

    fun startSeqPlayback() {
        stopSeq()
        if (!sequencer.isNotEmpty()) {
            seqTick++
            return
        }
        seqTick++
        heldFreqs.forEach { engine.noteOff(it) }
        heldFreqs = FloatArray(0)
        val stepMs = seqStepMs().toLong()
        // Phase-offset entry: join the eighth-note grid where it already is.
        var waitMs = 0L
        if (engine.clock.running) {
            val entry = engine.clock.patternEntry(sequencer.length)
            sequencer.startAt(entry.index)
            waitMs = (entry.waitFraction * stepMs).toLong()
        } else {
            sequencer.startAt(0)
        }
        seqJob = scope.launch {
            try {
                if (waitMs > 0) delay(waitMs)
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
        // Manual BASS setting: low note under single-degree chords (a two-button
        // slash chord already carries its own bass from the held button).
        if (settings.bass != BassMode.OFF && heldDegrees.size == 1 && mode != PlayMode.LEAD) {
            midis = withBass(midis, heldDegrees.first())
        }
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
                        delay(settings.strumMs.toLong())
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

    fun refreshHeldChord() {
        if (heldDegrees.isNotEmpty() && mode != PlayMode.DRONE) refreshVoicing()
    }

    fun rollSound() {
        presetIndex = Randomizer.presetIndex()
        setFxLimited(Randomizer.fx(), flash = false)
        envPreset = Randomizer.envelope()
        // A named shape clears the envelope fine-tune (manual).
        settings = settings.copy(envAttackMs = null, envReleaseMs = null)
        settings.save(prefs)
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
        glide = settings.glide.name,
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
        runCatching { setFxLimited(FxType.valueOf(s.fx), flash = false) }
        runCatching { envPreset = EnvelopePreset.valueOf(s.env) }
        // Named ADSR shape from the preset: clears the fine-tune (manual).
        settings = settings.copy(
            glide = GlideLevel.fromStored(s.glide),
            envAttackMs = null,
            envReleaseMs = null,
        )
        settings.save(prefs)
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
        // Mixer overlay owns the stick while open (chords still play — D4).
        if (mixerOpen && menu == Menu.NONE) {
            when (dir) {
                JoyDir.W, JoyDir.NW, JoyDir.SW -> {
                    mixerSel = if (mixerSel == 0) 6 else mixerSel - 1
                    if (mixerSel < 6) loopTrack = mixerSel
                }
                JoyDir.E, JoyDir.NE, JoyDir.SE -> {
                    mixerSel = (mixerSel + 1) % 7
                    if (mixerSel < 6) loopTrack = mixerSel
                }
                JoyDir.N -> nudgeMixerGain(+1)
                JoyDir.S -> nudgeMixerGain(-1)
                JoyDir.C -> {
                    mixerOpen = false
                    mixerSel = loopTrack
                }
            }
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
                    val start = fxType.ordinal
                    var i = start
                    var skipped = false
                    while (true) {
                        i = (i + 1) % vals.size
                        val t = vals[i]
                        if (vocoderOn && t in AudioEngine.VOCODER_BYPASS) {
                            skipped = true
                        } else {
                            fxType = t
                            persist()
                            break
                        }
                        if (i == start) break
                    }
                    if (skipped) fxStatus = "FX LIMIT"
                }
                JoyDir.S -> {
                    val vals = EnvelopePreset.entries
                    envPreset = vals[(envPreset.ordinal + 1) % vals.size]
                    // Named shape clears the envelope fine-tune (manual).
                    settings = settings.copy(envAttackMs = null, envReleaseMs = null)
                    settings.save(prefs)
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
                        PlayMode.STRUM -> {
                            settings = settings.copy(strumMs = (settings.strumMs - 15).coerceAtLeast(15))
                            settings.save(prefs)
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
                        PlayMode.STRUM -> {
                            settings = settings.copy(strumMs = (settings.strumMs + 15).coerceAtMost(150))
                            settings.save(prefs)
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
            mixerOpen = false // menus take the stick back
            // opening a menu stops drone latch so navigation is predictable
            if (mode == PlayMode.DRONE) stopAllAudio()
            if (recording) stopMicRecording(commit = false)
        }
    }

    LaunchedEffect(presetIndex, volume, fxType, bpm, envPreset, settings) {
        engine.setPreset(preset)
        engine.setVolume(volume)
        engine.setFx(fxType)
        engine.setEnvelope(envPreset)
        engine.setGlide(settings.glide.ms)
        engine.setVoiceLimit(settings.voice)
        engine.setOutLevel(settings.outLine)
        engine.setEnvelopeTweak(
            settings.envAttackMs?.let { it / 1000f },
            settings.envReleaseMs?.let { it / 1000f },
        )
        engine.stereoOn = settings.stereo
        engine.vocoder.configure(
            settings.formantSt,
            settings.bandQ,
            settings.gate,
            settings.vocAttackMs,
            settings.vocReleaseMs,
            settings.noiseLevel,
        )
        engine.setBpm(bpm) // shared bar clock (looper + drum/seq phase)
        if (bpm > 0) {
            engine.setDelayMs(TapTempo.quarterNoteMs(bpm))
        }
    }

    // Settings STATUS BAR row: apply on launch and on every toggle.
    val statusBarHost = LocalContext.current as? MainActivity
    LaunchedEffect(settings.hideStatusBar) {
        statusBarHost?.applyStatusBar(settings.hideStatusBar)
    }

    // OSC view: feed the engine's output ring, sample it at ~30 fps.
    LaunchedEffect(oscView) {
        engine.scopeOn = oscView
        if (!oscView) return@LaunchedEffect
        while (true) {
            engine.scope.readInto(scopeSamples)
            scopeTick++
            delay(33)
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
    // Phase-offset entry: when the bar clock runs, join the pattern at the
    // step the grid is already on (instant start, downbeat-aligned).
    LaunchedEffect(mode, loopGenre, bpm) {
        if (mode != PlayMode.LOOPS) return@LaunchedEffect
        val steps = DrumPatterns.stepsFor(loopGenre)
        val stepMs = TapTempo.subdivisionMs(bpm, DrumPatterns.BEATS_PER_STEP).toLong()
        var start = 0
        if (engine.clock.running) {
            val entry = engine.clock.patternEntry(steps.size)
            start = entry.index
            val waitMs = (entry.waitFraction * stepMs).toLong()
            if (waitMs > 0) delay(waitMs)
        }
        while (true) {
            for (i in steps.indices) {
                val step = steps[(start + i) % steps.size]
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
            vocoderOn = granted && engine.setVocoder(true)
            if (vocoderOn) applyVocoderFxPolicy()
            persist()
        }
    }

    // Restore the last mic take (survives power-off) off the main thread.
    LaunchedEffect(Unit) {
        launch(Dispatchers.IO) {
            val saved = SampleStore.load(activity.filesDir)
            if (saved != null) engine.sampler.load(saved.first, saved.second)
        }
        if (midiWanted) toggleMidi()
    }

    // Restore the looper session off the main thread; arm taps wait on storeReady.
    LaunchedEffect(Unit) {
        launch(Dispatchers.IO) {
            val session = LoopStore.load(activity.filesDir)
            if (session != null) engine.looper.importSession(session)
            engine.looper.storeReady = true
        }
    }
    LaunchedEffect(metroOn) { engine.metro.on = metroOn }

    // 10 Hz looper tick: refresh transport UI, save on closes, CAPPED flash.
    LaunchedEffect(Unit) {
        while (true) {
            loopTick++
            if (engine.looper.closeEvents.getAndSet(0) > 0) {
                engine.looper.saveTo(activity.filesDir)
            }
            delay(100)
        }
    }
    LaunchedEffect(loopStatus) {
        val status = loopStatus ?: return@LaunchedEffect
        delay(2_000)
        if (loopStatus == status) loopStatus = null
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
    LaunchedEffect(fxStatus) {
        val status = fxStatus ?: return@LaunchedEffect
        delay(2_000)
        if (fxStatus == status) fxStatus = null
    }

    DisposableEffect(engine) {
        engine.onFocusLoss = { stopAllAudio() }
        engine.noteMirror = { f, on -> if (midiOn) midiOut.send(f, on) }
        midiOut.bpmProvider = { bpm }
        midiOut.onDeviceLost = {
            midiOn = false
            midiStatus = "MIDI LOST"
            persist()
        }
        activity.onPauseHook = {
            if (recording) stopMicRecording(commit = false)
            engine.setVocoder(false)
            if (midiOn) midiOut.stopClock() // Stop (0xFC): gear must not run on
            engine.looper.saveTo(activity.filesDir)
        }
        activity.onResumeHook = {
            if (vocoderOn && !engine.setVocoder(true)) {
                vocoderOn = false
                persist()
            }
            if (midiOn) midiOut.startClock() // Start (0xFA) + fresh ticks
        }
        onDispose {
            engine.onFocusLoss = null
            engine.noteMirror = null
            midiOut.onDeviceLost = null
            midiOut.close() // close() stops the clock first
            midiOut.bpmProvider = null
            activity.onPauseHook = null
            activity.onResumeHook = null
        }
    }

    // Corner gear → app configuration screen (voice, glide, bass, strum, vocoder…).
    if (settingsOpen) {
        SettingsScreen(
            settings = settings,
            envPreset = envPreset,
            onChange = { next ->
                settings = next
                next.save(prefs)
            },
            onFactoryReset = {
                haptic()
                stopAllAudio()
                // Wipe first: bumps the save generation so a pending save
                // can't resurrect loops.bin after the delete (REQ-5).
                engine.looper.wipe(activity.filesDir)
                runCatching { SampleStore.delete(activity.filesDir) }
                prefs.edit().clear().apply()
                activity.recreate()
            },
            onClose = { settingsOpen = false },
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Shell)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // —— Top bar: logo + speaker · OLED · Key/Sound/Mode · gear (hardware row) ——
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: logo over the speaker grill (hardware top-left).
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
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
            // —— OLED ——
            Box(
                modifier = Modifier
                    .weight(1f)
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
                // Play modes only — mic modes keep their own screens (manual).
                val showScope = oscView && menu == Menu.NONE && randomFlash == null &&
                    mode != PlayMode.MIC
                if (showScope) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Read the ~30 fps capture counter so this draw redraws with it.
                        @Suppress("UNUSED_VARIABLE")
                        val frame = scopeTick
                        val midY = size.height / 2f
                        val amp = size.height * 0.40f
                        drawLine(
                            color = DisplayFg.copy(alpha = 0.22f),
                            start = Offset(0f, midY),
                            end = Offset(size.width, midY),
                            strokeWidth = 1.dp.toPx(),
                        )
                        val path = Path()
                        val last = scopeSamples.lastIndex
                        for (i in scopeSamples.indices) {
                            val x = size.width * i / last
                            val y = midY - scopeSamples[i].coerceIn(-1f, 1f) * amp
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, color = DisplayFg, style = Stroke(width = 1.5.dp.toPx()))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopStart),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "${ChordTheory.keyName(keyIndex)}  " + when {
                                heldDegrees.size >= 2 -> {
                                    val bass = chordLabel(keyIndex, heldDegrees.first(), Quality.DEFAULT, scale)
                                    val upper = chordLabel(keyIndex, heldDegrees.last(), quality, scale)
                                    "$upper/$bass"
                                }
                                heldDegrees.size == 1 ->
                                    chordLabel(keyIndex, heldDegrees.first(), quality, scale)
                                else -> "press a chord"
                            },
                            color = DisplayFg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            text = "OSC · ${mode.label.uppercase()}",
                            color = DisplayFg.copy(alpha = 0.75f),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                } else {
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
                                        if (fxStatus != null) {
                                            append(" ")
                                            append(fxStatus)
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
            }
            // —— 3 hardware menu buttons: Key · Sound · Mode ——
            Row(
                modifier = Modifier.weight(1.2f),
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
            // Settings gear (app-only; not on the hardware).
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(Ink, RoundedCornerShape(50))
                    .clickable {
                        haptic()
                        settingsOpen = true
                    }
                    .semantics { contentDescription = "Settings" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = null,
                    tint = Cream,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // —— Main: controls left, big pads right (hardware photo) ——
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Left: volume + tap, knob at the bottom (hardware photo).
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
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
                Spacer(modifier = Modifier.height(6.dp))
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
                    },
                )
            }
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
                    .weight(2f)
                    .fillMaxHeight(),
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
        }

        Spacer(modifier = Modifier.height(6.dp))

        // —— Bottom: status/mixer line above the scrolling chips ——
        Column(modifier = Modifier.fillMaxWidth()) {
            @Suppress("UNUSED_EXPRESSION") loopTick
            val loopStateNow = engine.looper.stateOf(loopTrack)
            val cappedNow = System.currentTimeMillis() < engine.looper.cappedUntil
            // Take position at the 10 Hz tick: e.g. ▶ 2.4/8.0s (playback progression).
            fun secs(v: Float): String {
                val t = (v * 10f).toInt()
                return "${t / 10}.${t % 10}"
            }
            val loopTr = engine.looper.tracks[loopTrack]
            val showPos = loopTr.length > 0 && (
                loopStateNow == LoopState.PLAYING ||
                    loopStateNow == LoopState.OVERDUB ||
                    loopStateNow == LoopState.STOPPED
                )
            val loopLine = buildString {
                append("LOOP T${loopTrack + 1} ")
                append(loopStateLabel(loopTrack))
                if (showPos) {
                    append(' ')
                    append(secs(loopTr.playhead / engine.sampleRate))
                    append('/')
                    append(secs(loopTr.length / engine.sampleRate.toFloat()))
                    append('s')
                }
                if (cappedNow) append(" CAPPED")
                loopStatus?.let { append(" · $it") }
            }
            if (mixerOpen && menu == Menu.NONE) {
                // Mixer overlay (blueprint §6B): 7 cells; stick picks + levels.
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (i in 0..6) {
                            val isMetro = i == 6
                            val sel = mixerSel == i
                            val tr = if (isMetro) null else engine.looper.tracks[i]
                            val empty = isMetro || tr?.state == LoopState.EMPTY
                            val label = if (isMetro) "MET" else "T${i + 1}"
                            val dim = if (isMetro) !metroOn else tr?.muted == true
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(30.dp)
                                    .background(
                                        color = if (sel) Ink else Cream,
                                        shape = RoundedCornerShape(8.dp),
                                    )
                                    .pointerInput(i) {
                                        detectTapGestures(
                                            onTap = {
                                                haptic()
                                                if (isMetro) {
                                                    metroOn = !metroOn
                                                    persist()
                                                } else {
                                                    engine.looper.toggleMute(i)
                                                }
                                            },
                                            onLongPress = {
                                                haptic()
                                                if (isMetro) {
                                                    engine.looper.wipe(activity.filesDir)
                                                } else {
                                                    engine.looper.clear(i)
                                                    engine.looper.saveTo(activity.filesDir)
                                                }
                                            },
                                        )
                                    }
                                    .semantics {
                                        contentDescription =
                                            if (isMetro) "Metronome" else "Loop track ${i + 1}"
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = when {
                                        isMetro && metroOn -> "●MET"
                                        !empty -> "▶$label"
                                        else -> label
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = if (sel || !empty) FontWeight.Bold else FontWeight.Medium,
                                    color = when {
                                        sel -> Color.White
                                        dim -> Ink.copy(alpha = 0.35f)
                                        else -> Ink
                                    },
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = buildString {
                            if (loopStateNow != LoopState.EMPTY || loopStatus != null) {
                                append(loopLine)
                                append(" · ")
                            }
                            append("←/→ track · ↑/↓ level · tap mute · hold clear · click closes")
                        },
                        fontSize = 11.sp,
                        color = Ink.copy(alpha = 0.5f),
                    )
                }
            } else {
                Text(
                    text = when (menu) {
                        Menu.NONE -> {
                            // Loop transport status wins the hint line while a take exists.
                            if (loopStateNow != LoopState.EMPTY || loopStatus != null) {
                                loopLine
                            } else {
                                when {
                                    mode == PlayMode.MIC -> "hold pad 1 = record (≤3s) · auto-tunes to C"
                                    mode == PlayMode.ARP -> "drag stick = quality · tap knob = reset · hold knob = arp order"
                                    else -> "drag stick = quality · knob tap = reset"
                                }
                            }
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
            }
            Spacer(modifier = Modifier.height(4.dp))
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
                            color = if (settings.glide != GlideLevel.OFF) Ink else Cream,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = {
                                haptic()
                                val entries = GlideLevel.entries
                                settings = settings.copy(
                                    glide = entries[(settings.glide.ordinal + 1) % entries.size],
                                )
                                settings.save(prefs)
                            })
                        }
                        .semantics { contentDescription = "Glide level ${settings.glide.label}, tap to cycle" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (settings.glide == GlideLevel.OFF) "Glide" else settings.glide.label,
                        fontSize = 12.sp,
                        fontWeight = if (settings.glide != GlideLevel.OFF) FontWeight.Bold else FontWeight.Medium,
                        color = if (settings.glide != GlideLevel.OFF) Color.White else Ink,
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
                        .width(48.dp)
                        .height(30.dp)
                        .background(
                            color = if (oscView) Ink else Cream,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = {
                                haptic()
                                oscView = !oscView
                                persist()
                            })
                        }
                        .semantics { contentDescription = "Oscilloscope view toggle" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "OSC",
                        fontSize = 12.sp,
                        fontWeight = if (oscView) FontWeight.Bold else FontWeight.Medium,
                        color = if (oscView) Color.White else Ink,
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
                // Looper transport (blueprint §6A): tap cycles the state machine
                // on the selected track, hold opens the mixer overlay.
                @Suppress("UNUSED_EXPRESSION") loopTick
                val loopActive = engine.looper.stateOf(loopTrack) != LoopState.EMPTY || mixerOpen
                Box(
                    modifier = Modifier
                        .width(52.dp)
                        .height(30.dp)
                        .background(
                            color = if (loopActive) Ink else Cream,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { onLoopTap() },
                                onLongPress = { onLoopHold() },
                            )
                        }
                        .semantics { contentDescription = "Looper transport" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "LOOP",
                        fontSize = 12.sp,
                        fontWeight = if (loopActive) FontWeight.Bold else FontWeight.Medium,
                        color = if (loopActive) Color.White else Ink,
                    )
                }
                // Global transport: stop all playing tracks (rewind to
                // start) or start every stopped take together from 0.
                @Suppress("UNUSED_EXPRESSION") loopTick
                val loopAnyActive = engine.looper.anyActive()
                val loopAnyStopped = engine.looper.anyStopped()
                Box(
                    modifier = Modifier
                        .width(52.dp)
                        .height(30.dp)
                        .background(
                            color = if (loopAnyActive || loopAnyStopped) Ink else Cream,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    haptic()
                                    // Read live state: pointerInput(Unit) never
                                    // restarts, so composed vals would go stale.
                                    val looper = engine.looper
                                    when {
                                        looper.anyActive() -> looper.stopAll()
                                        looper.anyStopped() -> looper.startAll()
                                        else -> loopStatus = "EMPTY"
                                    }
                                },
                                onLongPress = {
                                    haptic()
                                    // One-level undo of the selected track's
                                    // last overdub pass (blueprint §6A).
                                    loopStatus =
                                        if (engine.looper.undo(loopTrack)) "UNDID"
                                        else "NO UNDO"
                                },
                            )
                        }
                        .semantics {
                            contentDescription = "Looper stop or start all, hold to undo selected track"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (loopAnyStopped) "PLAY" else "STOP",
                        fontSize = 12.sp,
                        fontWeight = if (loopAnyActive || loopAnyStopped) FontWeight.Bold else FontWeight.Medium,
                        color = if (loopAnyActive || loopAnyStopped) Color.White else Ink,
                    )
                }
            }
        }
    }
}

