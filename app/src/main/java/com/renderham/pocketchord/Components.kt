package com.renderham.pocketchord

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

// —— Shell palette (hi-chord beige body, dark OLED, coloured buttons) ——

internal val Cream = Color(0xFFF5EFE2)
internal val CreamDark = Color(0xFFE4D9C3)
internal val Shell = Color(0xFFECEAE6)
internal val Ink = Color(0xFF1C1C1E)
internal val DisplayBg = Color(0xFF1E2124)
internal val DisplayFg = Color(0xFF7DFCA8)
internal val GreyBtn = Color(0xFF9AA0A6)
internal val YellowBtn = Color(0xFFF0B90B)
internal val RedBtn = Color(0xFFE2574C)
internal val JoyBg = Color(0xFFD8D4CC)

/** Direction from a drag offset (x right, y down). */
internal fun dirFromOffset(dx: Float, dy: Float): JoyDir? {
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
internal fun Joystick(
    onDir: (JoyDir) -> Unit,
    highlight: JoyDir?,
    onKnobHold: () -> Unit = {},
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
                        onLongPress = { onKnobHold() },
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
internal fun FnKey(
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
internal fun PadButton(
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
internal fun SpeakerGrill(modifier: Modifier = Modifier) {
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
