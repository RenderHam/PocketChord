package com.renderham.pocketchord.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.renderham.pocketchord.DisplayBg
import com.renderham.pocketchord.DisplayDance
import com.renderham.pocketchord.DisplayRing
import com.renderham.pocketchord.Ink
import kotlinx.coroutines.delay

private const val COLS = 20
private const val ROWS = 21
private const val FRAME_MS = 170L
/** Hair brightness: lit arms and legs stay readable over the twin-tails. */
private const val HAIR_ALPHA = 0.55f

/**
 * Pixel frames of the dance, [COLS]×[ROWS]: '#' lit, 'o' hair at
 * [HAIR_ALPHA], '.' off. The loop is A–B–A–C: arms alternate up, the
 * twin-tails swing, and she hops a pixel on the raised-arm poses.
 */
private val FRAMES: List<List<String>> = listOf(
        listOf(
            "....................",
            ".......oooooo.......",
            "......oooooooo......",
            "..oooooooooooooooo..",
            ".ooo.o..#..#..o.ooo.",
            ".ooo.o........o.ooo.",
            "ooo...oooooooo...ooo",
            "ooo......##......ooo",
            "ooo...oo####oo...ooo",
            "ooo.##o..##..o##.ooo",
            "ooo##.o..##..o.##ooo",
            "ooo#.o########o.#ooo",
            "ooo..oooooooooo..ooo",
            "ooo.oooooooooooo.ooo",
            ".ooo...##..##...ooo.",
            ".ooo...##..##...ooo.",
            ".ooo...##..##...ooo.",
            "..ooo..##..##..ooo..",
            "..ooo..##..##..ooo..",
            "...oo..##..##..oo...",
            "......###..###......",
        ),
        listOf(
            ".......oooooo.......",
            "......oooooooo......",
            "..oooooooooooooooo..",
            ".ooo.o..#..#..o.o#o.",
            ".ooo.o........o.##o.",
            "ooo...oooooooo..#ooo",
            "ooo......##....##ooo",
            "ooo...oo####oo##.ooo",
            "ooo.##o..##..o...ooo",
            "ooo##.o..##..o...ooo",
            "ooo#.o########o..ooo",
            "ooo..oooooooooo..ooo",
            "ooo.oooooooooooo.ooo",
            "ooo....##..##....ooo",
            "ooo....##..##....ooo",
            "ooo....##...##...ooo",
            ".ooo...##...##..ooo.",
            ".ooo...##...##..ooo.",
            "..oo...##...##..oo..",
            "......###...###.....",
            "....................",
        ),
        listOf(
            "....................",
            ".......oooooo.......",
            "......oooooooo......",
            "..oooooooooooooooo..",
            ".ooo.o..#..#..o.ooo.",
            ".ooo.o........o.ooo.",
            "ooo...oooooooo...ooo",
            "ooo......##......ooo",
            "ooo...oo####oo...ooo",
            "ooo.##o..##..o##.ooo",
            "ooo##.o..##..o.##ooo",
            "ooo#.o########o.#ooo",
            "ooo..oooooooooo..ooo",
            "ooo.oooooooooooo.ooo",
            ".ooo...##..##...ooo.",
            ".ooo...##..##...ooo.",
            ".ooo...##..##...ooo.",
            "..ooo..##..##..ooo..",
            "..ooo..##..##..ooo..",
            "...oo..##..##..oo...",
            "......###..###......",
        ),
        listOf(
            ".......oooooo.......",
            "......oooooooo......",
            "..oooooooooooooooo..",
            ".o#o.o..#..#..o.ooo.",
            ".o##.o........o.ooo.",
            "ooo#..oooooooo...ooo",
            ".oo##....##.....ooo.",
            ".ooo##oo####oo..ooo.",
            ".ooo..o..##..o##ooo.",
            ".ooo..o..##..o.##oo.",
            ".ooo.o########o.#oo.",
            ".ooo.oooooooooo.ooo.",
            ".oooooooooooooooooo.",
            "..ooo..##..##..ooo..",
            "..ooo..##..##..ooo..",
            "..ooo.##...##..ooo..",
            "...ooo##...##.ooo...",
            "...ooo##...##.ooo...",
            "....oo##...##.oo....",
            ".....###...###......",
            "....................",
        ),
)

/**
 * Second OLED beside the joystick: a pixel Miku dancing a four-step loop.
 * Same ink bezel + inset ring as [OledDisplay]; pixels light in the theme's
 * [DisplayDance] color (bright amber on GRUVBOX, bright cyan on MIKU). The
 * frame counter is read in the draw phase only, so the loop redraws without
 * recomposing anything.
 */
@Composable
fun MikuDisplay(modifier: Modifier = Modifier) {
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(FRAME_MS)
            frame = (frame + 1) % FRAMES.size
        }
    }
    Box(
        modifier = modifier
            // Ink bezel → gap → faded glass → inset ring, as in OledDisplay.
            .border(3.dp, Ink, RoundedCornerShape(10.dp))
            .padding(3.dp)
            .background(DisplayBg, RoundedCornerShape(7.dp))
            .border(2.dp, DisplayRing, RoundedCornerShape(7.dp))
            .padding(6.dp)
            .drawBehind {
                val cells = FRAMES[frame]
                val cell = minOf(size.width / COLS, size.height / ROWS)
                val left = (size.width - cell * COLS) / 2f
                val top = (size.height - cell * ROWS) / 2f
                // A hairline gap between cells keeps the pixel grid readable.
                val gap = cell * 0.12f
                for (y in 0 until ROWS) {
                    val line = cells[y]
                    for (x in 0 until COLS) {
                        val alpha = when (line[x]) {
                            '#' -> 1f
                            'o' -> HAIR_ALPHA
                            else -> continue
                        }
                        drawRect(
                            color = DisplayDance.copy(alpha = alpha),
                            topLeft = Offset(left + x * cell + gap / 2, top + y * cell + gap / 2),
                            size = Size(cell - gap, cell - gap),
                        )
                    }
                }
            },
    ) {}
}
