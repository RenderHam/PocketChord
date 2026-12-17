package com.renderham.pocketchord

import android.content.Context
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renderham.pocketchord.audio.AudioEngine
import com.renderham.pocketchord.audio.Preset
import com.renderham.pocketchord.theory.ChordTheory
import com.renderham.pocketchord.theory.Quality
import com.renderham.pocketchord.theory.Scale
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

/** Top-level play modes (hardware Mode menu). */
enum class PlayMode(val label: String) {
    PLAY("Play"),
    STRUM("Strum"),
    LEAD("Lead"),
    DRONE("Drone"),
}

/** Transient menus opened by the three colored buttons; joystick then navigates. */
enum class Menu { NONE, KEY, SOUND, MODE }

/** Joystick 8-way + center. */
enum class JoyDir { NW, N, NE, W, C, E, SW, S, SE }

class MainActivity : ComponentActivity() {
    private var engine: AudioEngine? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = AudioEngine().also { it.start() }
        val prefs = getSharedPreferences("pocketchord", Context.MODE_PRIVATE)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HiChordScreen(engine = engine!!, prefs = prefs)
                }
            }
        }
    }

    override fun onPause() {
        engine?.allNotesOff()
        super.onPause()
    }

    override fun onDestroy() {
        engine?.stop()
        engine = null
        super.onDestroy()
    }
}

private fun chordLabel(key: Int, degree: Int, quality: Quality, scale: Scale): String {
    val root = ChordTheory.KEY_NAMES[ChordTheory.degreeRoot(key, degree, scale)]
    val suffix = when (quality) {
        Quality.DEFAULT -> when (scale) {
            Scale.MAJOR -> when (degree) {
                2, 3, 6 -> "m"; 7 -> "°"; else -> ""
            }
            Scale.MINOR -> when (degree) {
                1, 4, 5 -> "m"; 2 -> "°"; else -> ""
            }
            Scale.DORIAN -> when (degree) {
                1, 4, 5 -> "m"; 6 -> "°"; else -> ""
            }
            Scale.MIXOLYDIAN -> when (degree) {
                2, 5, 6 -> "m"; 3 -> "°"; else -> ""
            }
        }
        Quality.MAJOR -> ""; Quality.MINOR -> "m"; Quality.DOM7 -> "7"
        Quality.MAJ7 -> "maj7"; Quality.NINE -> "9"; Quality.SUS4 -> "sus4"
        Quality.SIXTH -> "6"; Quality.DIM -> "°"; Quality.AUG -> "+"
    }
    return root + suffix
}

/** Joystick direction → quality (Default bank from the official manual). */
private fun qualityForDir(dir: JoyDir, current: Quality): Quality = when (dir) {
    JoyDir.NW -> Quality.AUG
    JoyDir.N -> if (current == Quality.MINOR) Quality.MAJOR else Quality.MINOR // Maj/Min flip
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
    var volume by remember { mutableFloatStateOf(prefs.getFloat("volume", 0.8f)) }
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var strumJob by remember { mutableStateOf<Job?>(null) }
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
            .apply()
    }

    fun stopAllAudio() {
        strumJob?.cancel()
        strumJob = null
        heldFreqs.forEach { engine.noteOff(it) }
        droneFreqs.forEach { engine.noteOff(it) }
        heldFreqs = FloatArray(0)
        droneFreqs = FloatArray(0)
        heldDegrees = listOf<Int>()
    }

    fun buildTarget(): FloatArray {
        val base = 48 + octave * 12
        val midis = when {
            heldDegrees.isEmpty() -> return FloatArray(0)
            mode == PlayMode.LEAD -> {
                // Monophonic: root of the (last) pressed degree
                val d = heldDegrees.last()
                intArrayOf(ChordTheory.chordMidis(keyIndex, d, quality, baseMidi = base, inversion = 0, scale = scale).first())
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
        return midis.map { ChordTheory.midiToFreq(it) }.toFloatArray()
    }

    fun refreshVoicing() {
        strumJob?.cancel()
        strumJob = null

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
        if (degree in heldDegrees) return
        haptic()
        if (menu != Menu.NONE) menu = Menu.NONE
        heldDegrees = heldDegrees + degree
        refreshVoicing()
    }

    fun releaseDegree(degree: Int) {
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
                JoyDir.W -> keyIndex = (keyIndex + 11) % 12
                JoyDir.E -> keyIndex = (keyIndex + 1) % 12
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
                JoyDir.C, JoyDir.N -> menu = Menu.NONE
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
        haptic()
        menu = if (menu == m) Menu.NONE else m
        if (menu != Menu.NONE) {
            // opening a menu stops drone latch so navigation is predictable
            if (mode == PlayMode.DRONE) stopAllAudio()
        }
    }

    LaunchedEffect(presetIndex, volume) {
        engine.setPreset(preset)
        engine.setVolume(volume)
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
                    detectTapGestures(onTap = {
                        haptic()
                        inversion = (inversion + 1) % 4
                    })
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
                                text = "L/R sound · C exit",
                                color = DisplayFg.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Menu.MODE -> {
                            Text(
                                text = mode.label.uppercase(),
                                color = DisplayFg,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = "L/R mode · C exit",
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
                            text = "${mode.label} · ${ChordTheory.inversionName(inversion)}",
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
            ) { toggleMenu(Menu.KEY) }
            FnKey(
                label = "Sound",
                value = preset.name,
                color = YellowBtn,
                textColor = Ink,
                active = menu == Menu.SOUND,
                modifier = Modifier.weight(1f),
            ) { toggleMenu(Menu.SOUND) }
            FnKey(
                label = "Mode",
                value = mode.label,
                color = RedBtn,
                textColor = Color.White,
                active = menu == Menu.MODE,
                modifier = Modifier.weight(1f),
            ) { toggleMenu(Menu.MODE) }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // —— Scale chips (app extra; kept from user request) ——
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Scale.entries.forEach { s ->
                val selected = scale == s
                Box(
                    modifier = Modifier
                        .weight(1f)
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
        }

        Spacer(modifier = Modifier.height(6.dp))

        // —— Joystick (8-way + center) ——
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
                        chord = chordLabel(keyIndex, d, quality, scale),
                        held = d in heldDegrees,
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
                        chord = chordLabel(keyIndex, d, quality, scale),
                        held = d in heldDegrees,
                        modifier = Modifier.weight(1f),
                        onPress = { pressDegree(d) },
                        onRelease = { releaseDegree(d) },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // —— Volume wheel (slider) ——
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
                modifier = Modifier.width(40.dp),
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun Joystick(onDir: (JoyDir) -> Unit, highlight: JoyDir?) {
    val rows = listOf(
        listOf(JoyDir.NW, JoyDir.N, JoyDir.NE),
        listOf(JoyDir.W, JoyDir.C, JoyDir.E),
        listOf(JoyDir.SW, JoyDir.S, JoyDir.SE),
    )
    val symbols = mapOf(
        JoyDir.NW to "↖", JoyDir.N to "↑", JoyDir.NE to "↗",
        JoyDir.W to "←", JoyDir.C to "●", JoyDir.E to "→",
        JoyDir.SW to "↙", JoyDir.S to "↓", JoyDir.SE to "↘",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = if (highlight == null) " " else "voicing",
            fontSize = 10.sp,
            color = Ink.copy(alpha = 0.45f),
        )
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { dir ->
                    val active = dir == highlight
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(
                                color = if (active) Color(0xFF5B7CFA) else JoyBg,
                                shape = if (dir == JoyDir.C) CircleShape else RoundedCornerShape(10.dp),
                            )
                            .pointerInput(dir) {
                                detectTapGestures(onTap = { onDir(dir) })
                            }
                            .semantics { contentDescription = "Joystick $dir" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = symbols.getValue(dir),
                            fontSize = if (dir == JoyDir.C) 14.sp else 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color.White else Ink,
                        )
                    }
                }
            }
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
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .height(54.dp)
            .background(color, RoundedCornerShape(10.dp))
            .then(
                if (active) Modifier.background(
                    color.copy(alpha = 0.85f),
                    RoundedCornerShape(10.dp),
                ) else Modifier,
            )
            .pointerInput(label) {
                detectTapGestures(onTap = { onClick() })
            }
            .semantics { contentDescription = "$label $value" }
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
            text = value,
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
