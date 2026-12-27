package com.renderham.pocketchord.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renderham.pocketchord.DisplayBg
import com.renderham.pocketchord.DisplayFg
import com.renderham.pocketchord.DisplayRing
import com.renderham.pocketchord.Ink
import com.renderham.pocketchord.Menu
import com.renderham.pocketchord.PlayMode
import com.renderham.pocketchord.PresetConfirm
import com.renderham.pocketchord.RepeatDiv
import com.renderham.pocketchord.audio.DrumKit
import com.renderham.pocketchord.audio.FxType
import com.renderham.pocketchord.audio.LoopGenre
import com.renderham.pocketchord.chordLabel
import com.renderham.pocketchord.theory.ArpOrder
import com.renderham.pocketchord.theory.ChordTheory
import com.renderham.pocketchord.theory.Quality
import com.renderham.pocketchord.theory.Scale
import com.renderham.pocketchord.theory.StepSequencer

/**
 * OLED face (S7f; formerly inline in the top bar): oscilloscope view or the
 * menu/status text screens. Pure presentation — all state arrives as values
 * (or tick providers, see below) and the inversion tap/long-press leave via
 * callbacks. [scopeTick]/[seqTick] are providers invoked during composition
 * so only this subtree subscribes to the ~30 fps / per-step counters.
 */
@Composable
fun OledDisplay(
    scopeTick: () -> Int,
    seqTick: () -> Int,
    scopeSamples: FloatArray,
    sequencer: StepSequencer,
    oscView: Boolean,
    menu: Menu,
    randomFlash: String?,
    mode: PlayMode,
    keyIndex: Int,
    octave: Int,
    heldDegrees: List<Int>,
    quality: Quality,
    scale: Scale,
    presetName: String,
    fxType: FxType,
    presetSel: Int,
    slotData: List<String?>,
    presetConfirm: PresetConfirm?,
    presetStatus: String?,
    arpOrder: ArpOrder,
    arpRateMs: Int,
    repeatDiv: RepeatDiv,
    drumKit: DrumKit,
    loopGenre: LoopGenre,
    recording: Boolean,
    recTick: Int,
    micStatus: String?,
    fxStatus: String?,
    inversion: Int,
    bpm: Int,
    vocoderOn: Boolean,
    onCycleInversion: () -> Unit,
    onResetInversion: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(68.dp)
            // Ink bezel → gap → faded glass → inset ring → text padding.
            .border(3.dp, Ink, RoundedCornerShape(10.dp))
            .padding(3.dp)
            .background(DisplayBg, RoundedCornerShape(7.dp))
            .border(2.dp, DisplayRing, RoundedCornerShape(7.dp))
            // v5: 68 - 6 (bezel gap) - 10 (text pad) = 52dp for the
            // 3-line block; v8 left only 46dp and clipped "press a chord".
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onCycleInversion() },
                    onLongPress = { onResetInversion() },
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
                val frame = scopeTick()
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
                // Top-align the short status column: centering it
                // against the tall key-letter column dropped the
                // status line into the chord line's band, where
                // "press a chord" and "Play · R · Reverb" collided.
                verticalAlignment = Alignment.Top,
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
                                text = presetName.uppercase(),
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
                                            @Suppress("UNUSED_EXPRESSION") seqTick()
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
                                        @Suppress("UNUSED_EXPRESSION") seqTick()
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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
}
