package com.renderham.pocketchord

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

// —— Vintage sun-faded comic palette (ink-and-parchment; docs/vintage-comic-ui.md) ——

/** Pad / chip / button face cream. */
internal val Cream = Color(0xFFE8D9BC)
/** Pressed cream (pad held, button down). */
internal val CreamPressed = Color(0xFFD1BE9B)
/** Outer shell parchment. */
internal val Shell = Color(0xFFE4D5B5)
/** Ink outline, hard shadow, glyphs on cream. */
internal val Ink = Color(0xFF231F1D)
/** Faded LCD glass. */
internal val DisplayBg = Color(0xFF26312B)
/** Faded LCD glyphs. */
internal val DisplayFg = Color(0xFF9BC2AC)
/** LCD bezel inset ring. */
internal val DisplayRing = Color(0xFF4A5B51)
/** Key button — slate mode fill (rest / pressed). */
internal val GreyBtn = Color(0xFF7F8F94)
internal val GreyBtnPressed = Color(0xFF647378)
/** Sound button — yellow mode fill (rest / pressed). */
internal val YellowBtn = Color(0xFFD49E34)
internal val YellowBtnPressed = Color(0xFFB27F20)
/** Mode button + danger — coral mode fill (rest / pressed). */
internal val RedBtn = Color(0xFFC2513B)
internal val RedBtnPressed = Color(0xFF9B3B2A)
/** Coral contrast label/icon tint. */
internal val CoralContrast = Color(0xFFEFE3C8)

/**
 * Hard comic drop shadow behind a control face: an ink copy of the shape
 * offset down-right, hidden while the face is pressed (the face then slides
 * into the shadow). [offset] is the rest-state shadow distance in dp.
 */
@Composable
internal fun BoxScope.HardShadow(shape: Shape, offset: Dp) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .offset(offset, offset)
            .background(Ink, shape),
    )
}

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
    // Cap press flash: set on any finger-down inside the cell, cleared when
    // every pointer lifts. One state write per press/release, none per move.
    var pressed by remember { mutableStateOf(false) }
    val cell = 136.dp
    val maxPull = 40.dp

    Box(
        modifier = Modifier
            .size(cell)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.none { it.pressed }) break
                    }
                    pressed = false
                }
            }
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
        // Ring art (cardinal ticks, pointers, hatching) from the
        // vintage asset pipeline — square source, fits the square cell.
        Image(
            painter = painterResource(R.drawable.joystick_ring),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
        )
        // highlight flash for current quality direction — all eight locks sit
        // on one 48 dp radius (a regular octagon, on the ring art). The old
        // ±48/±48 table put diagonals at radius 68, out at the cell corners,
        // which read as square behavior.
        if (highlight != null && highlight != JoyDir.C) {
            val angle = when (highlight) {
                JoyDir.E -> 0.0
                JoyDir.NE -> 45.0
                JoyDir.N -> 90.0
                JoyDir.NW -> 135.0
                JoyDir.W -> 180.0
                JoyDir.SW -> -135.0
                JoyDir.S -> -90.0
                JoyDir.SE -> -45.0
                JoyDir.C -> 0.0
            }
            val rad = Math.toRadians(angle)
            val hx = (Math.cos(rad) * 48.0).toFloat()
            val hy = (-Math.sin(rad) * 48.0).toFloat()
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .offset { IntOffset(hx.dp.toPx().roundToInt(), hy.dp.toPx().roundToInt()) }
                    .background(RedBtn, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "•",
                    color = CoralContrast,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        // knob: cream cap art swaps to the pressed variant while held
        Box(
            modifier = Modifier
                .offset { IntOffset(knobX.roundToInt(), knobY.roundToInt()) }
                .size(56.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onDir(JoyDir.C) },
                        onLongPress = { onKnobHold() },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(
                    if (pressed) R.drawable.joystick_cap_pressed
                    else R.drawable.joystick_cap_rest
                ),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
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
    pressedColor: Color = color,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onDown: () -> Unit = {},
    onUp: () -> Unit = {},
) {
    val shape = RoundedCornerShape(10.dp)
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier.height(54.dp),
    ) {
        // Hard comic shadow drops away while pressed — reference pad_mode_*_pressed
        // has no baked shadow; the face darkens and slides 2 dp down-right.
        if (!pressed) {
            HardShadow(shape = shape, offset = 3.dp)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .offset(if (pressed) 2.dp else 0.dp, if (pressed) 2.dp else 0.dp)
                .background(if (pressed) pressedColor else color, shape)
                .border(2.dp, Ink, shape)
                // Reference corner scratches (build_hichord_mode_pads.py
                // draw_corner_hatching): three "/" strokes at bottom-right,
                // the same three fainter at top-left.
                .drawBehind {
                    val strong = if (pressed) 0.63f else 0.73f
                    val faint = if (pressed) 0.31f else 0.36f
                    val width = 1.6.dp.toPx()
                    val inset = 2.25.dp.toPx()
                    for (i in 0..2) {
                        val depth = (6f + i * 3.75f).dp.toPx()
                        drawLine(
                            Ink.copy(alpha = strong),
                            Offset(size.width - depth, size.height - inset),
                            Offset(size.width - inset, size.height - depth),
                            strokeWidth = width,
                        )
                        drawLine(
                            Ink.copy(alpha = faint),
                            Offset(inset, depth),
                            Offset(depth, inset),
                            strokeWidth = width,
                        )
                    }
                }
                .pointerInput(label) {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            onDown()
                            try {
                                tryAwaitRelease()
                            } finally {
                                pressed = false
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
}

/** Per-degree badge tints from the reference preview (pad label chips). */
private val DegreeBadgeTints = mapOf(
    1 to Color(0xFFF4DF9B),
    2 to Color(0xFFEEDBB2),
    3 to Color(0xFFDCE3C7),
    4 to Color(0xFFEEDBB2),
    5 to Color(0xFFCBE0DF),
    6 to Color(0xFFF2C9B8),
    7 to Color(0xFFE6D4E8),
)

@Composable
internal fun PadButton(
    degree: Int,
    chord: String,
    held: Boolean,
    modifier: Modifier = Modifier,
    onPress: () -> Unit,
    onRelease: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier.fillMaxHeight(),
        contentAlignment = Alignment.Center,
    ) {
        // Rest: hard ink shadow. The pressed reference PNG has no baked
        // shadow, so a held pad drops the shadow and slides 2 dp down-right.
        if (!held) {
            HardShadow(shape = shape, offset = 4.dp)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset(if (held) 2.dp else 0.dp, if (held) 2.dp else 0.dp)
                .background(if (held) CreamPressed else Cream, shape)
                .border(2.5.dp, Ink, shape)
                // Reference corner scratches (build_hichord_pads.py
                // draw_keycap_hatching): six "/" strokes at top-left and
                // bottom-right, four short "\" ticks at the other corners.
                .drawBehind {
                    val stroke = if (held) 0.65f else 0.76f
                    val color = Ink.copy(alpha = stroke)
                    val width = 1.25.dp.toPx()
                    val inset = 4.dp.toPx()
                    for (d in floatArrayOf(4.5f, 8f, 11.5f, 15f, 18.5f, 22f)) {
                        val off = d.dp.toPx()
                        drawLine(color, Offset(inset, off), Offset(off, inset), strokeWidth = width)
                        drawLine(
                            color,
                            Offset(size.width - inset, size.height - off),
                            Offset(size.width - off, size.height - inset),
                            strokeWidth = width,
                        )
                    }
                    for (t in floatArrayOf(3.5f, 7f, 10f, 13.5f)) {
                        val tick = t.dp.toPx()
                        drawLine(
                            color,
                            Offset(size.width - tick, inset),
                            Offset(size.width - inset, tick),
                            strokeWidth = width,
                        )
                        drawLine(
                            color,
                            Offset(inset, size.height - tick),
                            Offset(tick, size.height - inset),
                            strokeWidth = width,
                        )
                    }
                }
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
                        .background(
                            DegreeBadgeTints[degree] ?: CreamPressed,
                            RoundedCornerShape(6.dp),
                        )
                        .border(1.5.dp, Ink.copy(alpha = 0.22f), RoundedCornerShape(6.dp)),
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
}

/**
 * Bottom-strip pill chip (vintage comic styling): fixed width so chips can
 * never compress, hard 2 dp ink shadow, ink outline, cream rest face that
 * inverts to ink while [active]. The containing row scrolls horizontally so
 * every chip stays reachable on narrow screens.
 */
@Composable
internal fun ComicChip(
    active: Boolean,
    width: Dp,
    description: String,
    onTap: () -> Unit,
    onHold: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    label: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val onTapState = rememberUpdatedState(onTap)
    val onHoldState = rememberUpdatedState(onHold)
    Box(
        modifier = modifier.width(width).height(30.dp),
        contentAlignment = Alignment.Center,
    ) {
        HardShadow(shape = shape, offset = 2.dp)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (active) Ink else Cream, shape)
                .border(2.dp, Ink, shape)
                .pointerInput(Unit) {
                    val hold = onHoldState.value
                    detectTapGestures(
                        onTap = { onTapState.value() },
                        onLongPress = if (hold != null) {
                            { _: Offset -> hold() }
                        } else {
                            null
                        },
                    )
                }
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            label()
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
                    color = Ink,
                    radius = dotR,
                    center = Offset(gapX / 2 + c * gapX, gapY / 2 + r * gapY),
                )
            }
        }
    }
}
