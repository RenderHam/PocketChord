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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
private val BlueBtn = Color(0xFF5B7CFA)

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
                2, 3, 6 -> "m"
                7 -> "°"
                else -> ""
            }
            Scale.MINOR -> when (degree) {
                1, 4, 5 -> "m"
                2 -> "°"
                else -> ""
            }
            Scale.DORIAN -> when (degree) {
                1, 4, 5 -> "m"
                6 -> "°"
                else -> ""
            }
            Scale.MIXOLYDIAN -> when (degree) {
                2, 5, 6 -> "m"
                3 -> "°"
                else -> ""
            }
        }
        Quality.MAJOR -> ""
        Quality.MINOR -> "m"
        Quality.DOM7 -> "7"
        Quality.MAJ7 -> "maj7"
        Quality.NINE -> "9"
        Quality.SUS4 -> "sus4"
        Quality.SIXTH -> "6"
        Quality.DIM -> "°"
        Quality.AUG -> "+"
    }
    return root + suffix
}

@Composable
fun HiChordScreen(engine: AudioEngine, prefs: android.content.SharedPreferences) {
    var keyIndex by remember { mutableIntStateOf(prefs.getInt("key", 0)) }
    var quality by remember {
        mutableStateOf(
            runCatching { Quality.valueOf(prefs.getString("quality", "DEFAULT")!!) }
                .getOrDefault(Quality.DEFAULT),
        )
    }
    var presetIndex by remember {
        mutableIntStateOf(prefs.getInt("preset", 0).coerceIn(0, Preset.FACTORY.lastIndex))
    }
    var heldDegrees by remember { mutableStateOf(listOf<Int>()) }
    var inversion by remember { mutableIntStateOf(0) }
    var heldFreqs by remember { mutableStateOf(FloatArray(0)) }
    var volume by remember { mutableFloatStateOf(prefs.getFloat("volume", 0.8f)) }
    var scale by remember {
        mutableStateOf(
            runCatching { Scale.valueOf(prefs.getString("scale", "MAJOR")!!) }
                .getOrDefault(Scale.MAJOR),
        )
    }
    var strum by remember { mutableStateOf(prefs.getBoolean("strum", false)) }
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
            .putString("quality", quality.name)
            .putInt("preset", presetIndex)
            .putFloat("volume", volume)
            .putString("scale", scale.name)
            .putBoolean("strum", strum)
            .apply()
    }

    fun releaseAll() {
        strumJob?.cancel()
        strumJob = null
        heldFreqs.forEach { engine.noteOff(it) }
        heldFreqs = FloatArray(0)
        heldDegrees = listOf<Int>()
    }

    fun refreshVoicing() {
        strumJob?.cancel()
        strumJob = null
        val target = when {
            heldDegrees.isEmpty() -> FloatArray(0)
            heldDegrees.size == 1 -> {
                val d = heldDegrees.first()
                ChordTheory.chordMidis(keyIndex, d, quality, inversion = inversion, scale = scale)
                    .map { ChordTheory.midiToFreq(it) }
                    .toFloatArray()
            }
            else -> {
                ChordTheory.slashMidis(
                    key = keyIndex,
                    bassDegree = heldDegrees.first(),
                    upperDegree = heldDegrees.last(),
                    quality = quality,
                    inversion = inversion,
                    scale = scale,
                ).map { ChordTheory.midiToFreq(it) }
                    .toFloatArray()
            }
        }
        val toStop = heldFreqs.filter { f -> target.none { it == f } }
        val toStart = target.filter { f -> heldFreqs.none { it == f } }
        toStop.forEach { engine.noteOff(it) }
        heldFreqs = target
        when {
            toStart.isEmpty() -> Unit
            strum && toStart.size > 1 -> {
                strumJob = scope.launch {
                    for (f in toStart) {
                        engine.noteOn(f)
                        delay(12)
                    }
                }
            }
            else -> toStart.forEach { engine.noteOn(it) }
        }
    }

    fun pressDegree(degree: Int) {
        if (degree in heldDegrees) return
        haptic()
        heldDegrees = heldDegrees + degree
        refreshVoicing()
    }

    fun releaseDegree(degree: Int) {
        if (degree !in heldDegrees) return
        heldDegrees = heldDegrees - degree
        refreshVoicing()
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
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // —— Header ——
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "HiChord",
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.SansSerif,
                color = Ink,
            )
            SpeakerGrill(modifier = Modifier.size(56.dp))
        }

        Spacer(modifier = Modifier.height(10.dp))

        // —— OLED display ——
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .background(DisplayBg, RoundedCornerShape(10.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = ChordTheory.keyName(keyIndex),
                        color = DisplayFg,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = when {
                            heldDegrees.size >= 2 -> {
                                val bass = chordLabel(keyIndex, heldDegrees.first(), Quality.DEFAULT, scale)
                                val upper = chordLabel(keyIndex, heldDegrees.last(), quality, scale)
                                "$upper/$bass · ${ChordTheory.inversionName(inversion)}"
                            }
                            heldDegrees.size == 1 -> {
                                val d = heldDegrees.first()
                                "chord $d · ${chordLabel(keyIndex, d, quality, scale)} · ${ChordTheory.inversionName(inversion)}"
                            }
                            else -> "hold a pad"
                        },
                        color = DisplayFg.copy(alpha = 0.75f),
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${quality.name} · ${scale.label}",
                        color = DisplayFg,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = buildString {
                            append(preset.name)
                            if (strum) append(" · STR")
                        },
                        color = DisplayFg.copy(alpha = 0.75f),
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // —— Function keys (min 48dp touch targets) ——
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FnKey(
                label = "Key",
                value = ChordTheory.keyName(keyIndex),
                color = GreyBtn,
                textColor = Ink,
                modifier = Modifier.weight(1f),
            ) {
                haptic(); releaseAll()
                keyIndex = (keyIndex + 1) % 12
                persist()
            }
            FnKey(
                label = "Sound",
                value = preset.name,
                color = YellowBtn,
                textColor = Ink,
                modifier = Modifier.weight(1f),
            ) {
                haptic(); releaseAll()
                presetIndex = (presetIndex + 1) % Preset.FACTORY.size
                persist()
            }
            FnKey(
                label = "Quality",
                value = quality.name,
                color = BlueBtn,
                textColor = Color.White,
                modifier = Modifier.weight(1f),
            ) {
                haptic(); releaseAll()
                val all = Quality.entries
                quality = all[(all.indexOf(quality) + 1) % all.size]
                persist()
            }
            FnKey(
                label = "Inv",
                value = ChordTheory.inversionName(inversion),
                color = RedBtn,
                textColor = Color.White,
                modifier = Modifier.weight(1f),
            ) {
                haptic()
                inversion = (inversion + 1) % 4
                refreshVoicing() // live re-voice if a chord is held
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // —— Scale chips + Strum ——
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Scale.entries.forEach { s ->
                val selected = scale == s
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .background(
                            color = if (selected) Ink else Cream,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .pointerInput(s) {
                            detectTapGestures(onTap = {
                                haptic()
                                releaseAll()
                                scale = s
                                persist()
                            })
                        }
                        .semantics { contentDescription = "Scale ${s.label}" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = s.label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Color.White else Ink,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = 6.dp),
            ) {
                Text(
                    text = "Strum",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                )
                Switch(
                    checked = strum,
                    onCheckedChange = { on ->
                        haptic()
                        strum = on
                        persist()
                    },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = Color(0xFF2E7D32),
                    ),
                    modifier = Modifier.semantics { contentDescription = "Strum mode" },
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // —— Pads fill remaining space ——
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (d in 5..7) {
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
                    .weight(1.35f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (d in 1..4) {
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

        Spacer(modifier = Modifier.height(8.dp))

        // —— Volume slider (accessible) ——
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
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

        Text(
            text = "Chord Synthesizer 1.0",
            fontSize = 11.sp,
            color = Color(0xFF777777),
            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
        )
    }
}

@Composable
private fun FnKey(
    label: String,
    value: String,
    color: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .height(58.dp)
            .background(color, RoundedCornerShape(10.dp))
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
            fontSize = 14.sp,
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
                shape = RoundedCornerShape(14.dp),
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
                    .size(width = 40.dp, height = 26.dp)
                    .background(CreamDark, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = degree.toString(),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Ink,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = chord,
                fontSize = 20.sp,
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
        val dotR = 3.dp.toPx()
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
