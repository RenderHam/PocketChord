package com.renderham.pocketchord.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renderham.pocketchord.Accent
import com.renderham.pocketchord.Cream
import com.renderham.pocketchord.CreamPressed
import com.renderham.pocketchord.HardShadow
import com.renderham.pocketchord.Ink
import com.renderham.pocketchord.Joystick
import com.renderham.pocketchord.JoyDir

/**
 * Left controls column (S7j): volume slider + tap tempo over a row of the
 * drag joystick (left) and the dancing-Miku OLED (filling the rest of the
 * row) — hardware photo layout (volume + tap top, knob bottom-left).
 * Pure presentation: values in, gestures out via callbacks; all state
 * writes (volume/persist/arp-order) stay screen-side.
 */
@Composable
fun ControlsColumn(
    volume: Float,
    bpm: Int,
    joyHighlight: JoyDir?,
    onVolumeChange: (Float) -> Unit,
    onVolumeFinished: () -> Unit,
    onTapTempo: () -> Unit,
    onDir: (JoyDir) -> Unit,
    onKnobHold: () -> Unit,
    onKnobDrag: ((Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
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
                onValueChange = onVolumeChange,
                onValueChangeFinished = onVolumeFinished,
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = "Volume slider" },
                colors = SliderDefaults.colors(
                    thumbColor = Ink,
                    activeTrackColor = Accent,
                    inactiveTrackColor = CreamPressed,
                ),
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
                    .height(34.dp),
            ) {
                HardShadow(shape = RoundedCornerShape(8.dp), offset = 2.dp)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .background(
                            color = if (bpm > 0) Ink else Cream,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .border(2.dp, Ink, RoundedCornerShape(8.dp))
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
                        color = if (bpm > 0) Cream else Ink,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        // —— Joystick on the left, the dancing-Miku OLED filling the rest ——
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            // Real drag joystick
            Joystick(
                onDir = onDir,
                highlight = joyHighlight,
                onKnobHold = onKnobHold,
                onKnobDrag = onKnobDrag,
            )
            MikuDisplay(
                modifier = Modifier
                    .weight(1f)
                    .height(136.dp),
            )
        }
    }
}
