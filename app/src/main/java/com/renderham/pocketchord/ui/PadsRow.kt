package com.renderham.pocketchord.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.renderham.pocketchord.PadButton
import com.renderham.pocketchord.PlayMode
import com.renderham.pocketchord.audio.DrumSynth
import com.renderham.pocketchord.chordLabel
import com.renderham.pocketchord.theory.Quality
import com.renderham.pocketchord.theory.Scale

/**
 * Hardware pad grid 2·4·6 / 1·3·5·7 (S7d; own recomposition scope, S2b).
 * Pure presentation: labels/held state arrive as values, gestures leave
 * through [onPress]/[onRelease] — all audio/state logic stays screen-side.
 */
@Composable
fun RowScope.PadsRow(
    mode: PlayMode,
    recording: Boolean,
    heldDegrees: List<Int>,
    keyIndex: Int,
    quality: Quality,
    scale: Scale,
    onPress: (Int) -> Unit,
    onRelease: (Int) -> Unit,
) {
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
                    onPress = { onPress(d) },
                    onRelease = { onRelease(d) },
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
                    onPress = { onPress(d) },
                    onRelease = { onRelease(d) },
                )
            }
        }
    }
}
