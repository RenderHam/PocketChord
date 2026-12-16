package com.renderham.pocketchord

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renderham.pocketchord.audio.AudioEngine
import com.renderham.pocketchord.theory.ChordTheory
import com.renderham.pocketchord.theory.Quality

private val Cream = Color(0xFFF2EAD8)
private val CreamDark = Color(0xFFE0D5BE)
private val Shell = Color(0xFFECEAE6)
private val DisplayBg = Color(0xFF2A2A2E)
private val DisplayFg = Color(0xFFB8F5C8)
private val GreyBtn = Color(0xFFB0B3B8)
private val YellowBtn = Color(0xFFF5C518)
private val RedBtn = Color(0xFFE85D4C)

class MainActivity : ComponentActivity() {
    private var engine: AudioEngine? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = AudioEngine().also { it.start() }
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HiChordScreen(engine = engine!!)
                }
            }
        }
    }

    override fun onDestroy() {
        engine?.stop()
        engine = null
        super.onDestroy()
    }
}

@Composable
fun HiChordScreen(engine: AudioEngine) {
    var keyIndex by remember { mutableStateOf(0) }
    var quality by remember { mutableStateOf(Quality.DEFAULT) }
    var heldDegree by remember { mutableStateOf(-1) }
    var heldFreqs by remember { mutableStateOf(FloatArray(0)) }
    var volume by remember { mutableFloatStateOf(0.8f) }

    fun releaseHeld() {
        heldFreqs.forEach { engine.noteOff(it) }
        heldFreqs = FloatArray(0)
        heldDegree = -1
    }

    fun pressDegree(degree: Int) {
        if (heldDegree == degree) return
        releaseHeld()
        val real = ChordTheory.chordMidis(keyIndex, degree, quality)
            .map { ChordTheory.midiToFreq(it) }
            .toFloatArray()
        real.forEach { engine.noteOn(it) }
        heldFreqs = real
        heldDegree = degree
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Shell)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // —— Top row: logo + display + 3 function keys ——
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "HiChord",
                fontSize = 22.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.SansSerif,
                color = Color(0xFF1A1A1A),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // OLED display
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(48.dp)
                        .background(DisplayBg, RoundedCornerShape(6.dp))
                        .padding(6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = buildString {
                            append(ChordTheory.keyName(keyIndex))
                            append("  ")
                            append(if (heldDegree > 0) heldDegree.toString() else "–")
                            append('\n')
                            append(quality.name.take(4))
                        },
                        color = DisplayFg,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        lineHeight = 14.sp,
                    )
                }
                FunctionKey(GreyBtn, "Key") {
                    releaseHeld()
                    keyIndex = (keyIndex + 1) % 12
                }
                FunctionKey(YellowBtn, "Qlt") {
                    releaseHeld()
                    val all = Quality.entries
                    quality = all[(all.indexOf(quality) + 1) % all.size]
                }
                FunctionKey(RedBtn, "Rec") {
                    // play mode / rec — Phase 3
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // —— Speaker grill (decorative) ——
        SpeakerGrill(
            modifier = Modifier
                .align(Alignment.Start)
                .padding(start = 8.dp),
        )

        // —— Pad grid: 3 short (5–7) over 4 tall (1–4) ——
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (d in 5..7) {
                    PadButton(
                        degree = d,
                        held = heldDegree == d,
                        modifier = Modifier
                            .weight(1f)
                            .height(88.dp),
                        onPress = { pressDegree(d) },
                        onRelease = { releaseHeld() },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (d in 1..4) {
                    PadButton(
                        degree = d,
                        held = heldDegree == d,
                        modifier = Modifier
                            .weight(1f)
                            .height(140.dp),
                        onPress = { pressDegree(d) },
                        onRelease = { releaseHeld() },
                    )
                }
            }
        }

        // —— Volume knob ——
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VolumeKnob(
                volume = volume,
                onVolumeChange = { v ->
                    volume = v
                    engine.setVolume(v)
                },
            )
            Text(
                text = "Chord Synthesizer 1.0",
                fontSize = 11.sp,
                color = Color(0xFF666666),
            )
        }
    }
}

@Composable
private fun FunctionKey(color: Color, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .background(color, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (color == RedBtn || color == YellowBtn) Color.White
            else Color(0xFF333333),
        )
    }
}

@Composable
private fun PadButton(
    degree: Int,
    held: Boolean,
    modifier: Modifier = Modifier,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    Box(
        modifier = modifier
            .background(
                color = if (held) Color(0xFFC9E8C9) else Cream,
                shape = RoundedCornerShape(10.dp),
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
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        // Degree label notch (matches the small tab on physical pads)
        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .size(width = 36.dp, height = 22.dp)
                .background(CreamDark, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = degree.toString(),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF444444),
            )
        }
    }
}

@Composable
private fun SpeakerGrill(modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .size(120.dp)
            .padding(8.dp),
    ) {
        val rows = 9
        val cols = 9
        val dotR = 4.dp.toPx()
        val gapX = size.width / cols
        val gapY = size.height / rows
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                // circular mask: skip corners for round grill look
                val dx = c - (cols - 1) / 2f
                val dy = r - (rows - 1) / 2f
                if (dx * dx + dy * dy > 16f) continue
                drawCircle(
                    color = Color(0xFF3A3A3A),
                    radius = dotR,
                    center = Offset(
                        gapX / 2 + c * gapX,
                        gapY / 2 + r * gapY,
                    ),
                )
            }
        }
    }
}

@Composable
private fun VolumeKnob(volume: Float, onVolumeChange: (Float) -> Unit) {
    Box(
        modifier = Modifier
            .size(72.dp)
            .background(Cream, CircleShape)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val delta = -dragAmount.y / 400f
                    onVolumeChange((volume + delta).coerceIn(0f, 1f))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // pointer line
        Canvas(modifier = Modifier.size(72.dp)) {
            val angle = Math.toRadians((-135 + volume * 270).toDouble())
            val cx = size.width / 2
            val cy = size.height / 2
            val r = size.minDimension / 2 - 8.dp.toPx()
            val ex = cx + r * kotlin.math.cos(angle).toFloat()
            val ey = cy + r * kotlin.math.sin(angle).toFloat()
            drawLine(
                color = Color(0xFF555555),
                start = Offset(cx, cy),
                end = Offset(ex, ey),
                strokeWidth = 4.dp.toPx(),
            )
        }
    }
}
