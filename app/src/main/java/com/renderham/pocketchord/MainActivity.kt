package com.renderham.pocketchord

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renderham.pocketchord.audio.AudioEngine
import com.renderham.pocketchord.theory.ChordTheory
import com.renderham.pocketchord.theory.Quality

class MainActivity : ComponentActivity() {
    private var engine: AudioEngine? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = AudioEngine().also { it.start() }
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ChordScreen(engine = engine!!)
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

private val Quality.label: String
    get() = if (this == Quality.DEFAULT) "Dia" else name.take(4)

@Composable
fun ChordScreen(engine: AudioEngine) {
    var key by remember { mutableStateOf(0) }
    var quality by remember { mutableStateOf(Quality.DEFAULT) }
    var heldDegree by remember { mutableStateOf(-1) }
    var heldFreqs by remember { mutableStateOf(FloatArray(0)) }

    fun releaseHeld() {
        heldFreqs.forEach { engine.noteOff(it) }
        heldFreqs = FloatArray(0)
        heldDegree = -1
    }

    fun pressDegree(degree: Int) {
        if (heldDegree == degree) return
        releaseHeld()
        val freqs = ChordTheory.chordMidis(key, degree, quality)
            .map { ChordTheory.midiToFreq(it) }
            .toFloatArray()
        freqs.forEach { engine.noteOn(it) }
        heldFreqs = freqs
        heldDegree = degree
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = {
                releaseHeld()
                key = (key + 1) % 12
            }) {
                Text(
                    text = "Key ${ChordTheory.keyName(key)}",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = quality.name,
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        val padRows = listOf(
            listOf(Quality.MAJOR, Quality.MINOR, Quality.DOM7),
            listOf(Quality.MAJ7, Quality.DEFAULT, Quality.NINE),
            listOf(Quality.SUS4, Quality.DIM, Quality.AUG),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            padRows.forEach { rowQs ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowQs.forEach { q ->
                        QualityCell(
                            quality = q,
                            selected = quality == q,
                            onClick = {
                                releaseHeld()
                                quality = q
                            },
                        )
                    }
                }
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (d in 1..4) {
                    ChordButton(
                        degree = d,
                        held = heldDegree == d,
                        onPress = { pressDegree(d) },
                        onRelease = { releaseHeld() },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (d in 5..7) {
                    ChordButton(
                        degree = d,
                        held = heldDegree == d,
                        onPress = { pressDegree(d) },
                        onRelease = { releaseHeld() },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Hold a number · switch quality anytime",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
private fun QualityCell(quality: Quality, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 104.dp, height = 48.dp)
            .background(
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = quality.label,
            color = if (selected) Color.White
            else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ChordButton(
    degree: Int,
    held: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(78.dp)
            .background(
                color = if (held) Color(0xFF2E7D32)
                else MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(16.dp),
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
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = degree.toString(),
            color = if (held) Color.White
            else MaterialTheme.colorScheme.onSecondaryContainer,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
