package com.renderham.pocketchord.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renderham.pocketchord.Cream
import com.renderham.pocketchord.Ink
import com.renderham.pocketchord.Menu
import com.renderham.pocketchord.PlayMode
import com.renderham.pocketchord.audio.LoopState
import com.renderham.pocketchord.audio.Looper
import java.io.File

/**
 * Looper status line + mixer overlay (S7e; formerly local funs in
 * MainActivity). Own recomposition scope (S2b/F6): reads the 10 Hz tick via
 * [tick] inside, so the chip row below doesn't redraw every tick — the
 * provider lambda must be invoked during composition to subscribe this
 * scope only. All state arrives as values; gestures leave via callbacks.
 */
@Composable
fun LooperStatus(
    tick: () -> Int,
    looper: Looper,
    sampleRate: Int,
    loopTrack: Int,
    loopStatus: String?,
    mixerOpen: Boolean,
    menu: Menu,
    mixerSel: Int,
    metroOn: Boolean,
    mode: PlayMode,
    filesDir: File,
    stateLabel: (Int) -> String,
    onToggleMetro: () -> Unit,
    onHaptic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    @Suppress("UNUSED_EXPRESSION") tick()
    val loopStateNow = looper.stateOf(loopTrack)
    val cappedNow = System.currentTimeMillis() < looper.cappedUntil
    // Take position at the 10 Hz tick: e.g. ▶ 2.4/8.0s (playback progression).
    fun secs(v: Float): String {
        val t = (v * 10f).toInt()
        return "${t / 10}.${t % 10}"
    }
    val loopTr = looper.tracks[loopTrack]
    val showPos = loopTr.length > 0 && (
        loopStateNow == LoopState.PLAYING ||
            loopStateNow == LoopState.OVERDUB ||
            loopStateNow == LoopState.STOPPED
        )
    val loopLine = buildString {
        append("LOOP T${loopTrack + 1} ")
        append(stateLabel(loopTrack))
        if (showPos) {
            append(' ')
            append(secs(loopTr.playhead / sampleRate))
            append('/')
            append(secs(loopTr.length / sampleRate.toFloat()))
            append('s')
        }
        if (cappedNow) append(" CAPPED")
        loopStatus?.let { append(" · $it") }
    }
    if (mixerOpen && menu == Menu.NONE) {
        // Mixer overlay (blueprint §6B): 7 cells; stick picks + levels.
        Column(modifier = modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (i in 0..6) {
                    val isMetro = i == 6
                    val sel = mixerSel == i
                    val tr = if (isMetro) null else looper.tracks[i]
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
                                        onHaptic()
                                        if (isMetro) {
                                            onToggleMetro()
                                        } else {
                                            looper.toggleMute(i)
                                        }
                                    },
                                    onLongPress = {
                                        onHaptic()
                                        if (isMetro) {
                                            looper.wipe(filesDir)
                                        } else {
                                            looper.clear(i)
                                            looper.saveTo(filesDir)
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
            modifier = modifier,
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
}

/** LOOP transport chip (own tick scope, S2b): tap = tap, hold = hold. */
@Composable
fun LoopChip(
    tick: () -> Int,
    looper: Looper,
    loopTrack: Int,
    mixerOpen: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    @Suppress("UNUSED_EXPRESSION") tick()
    val loopActive = looper.stateOf(loopTrack) != LoopState.EMPTY || mixerOpen
    Box(
        modifier = modifier
            .width(52.dp)
            .height(30.dp)
            .background(
                color = if (loopActive) Ink else Cream,
                shape = RoundedCornerShape(8.dp),
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() },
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
}

/** Global stop/start chip (own tick scope, S2b): tap = stop/start all, hold = undo. */
@Composable
fun StopChip(
    tick: () -> Int,
    looper: Looper,
    loopTrack: Int,
    onHaptic: () -> Unit,
    onStatus: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    @Suppress("UNUSED_EXPRESSION") tick()
    val loopAnyActive = looper.anyActive()
    val loopAnyStopped = looper.anyStopped()
    Box(
        modifier = modifier
            .width(52.dp)
            .height(30.dp)
            .background(
                color = if (loopAnyActive || loopAnyStopped) Ink else Cream,
                shape = RoundedCornerShape(8.dp),
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        onHaptic()
                        // Read live state: pointerInput(Unit) never
                        // restarts, so composed vals would go stale.
                        when {
                            looper.anyActive() -> looper.stopAll()
                            looper.anyStopped() -> looper.startAll()
                            else -> onStatus("EMPTY")
                        }
                    },
                    onLongPress = {
                        onHaptic()
                        // One-level undo of the selected track's
                        // last overdub pass (blueprint §6A).
                        onStatus(
                            if (looper.undo(loopTrack)) "UNDID" else "NO UNDO",
                        )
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
