package com.renderham.pocketchord.ui

import android.graphics.drawable.BitmapDrawable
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.renderham.pocketchord.DisplayBg
import com.renderham.pocketchord.DisplayDance
import com.renderham.pocketchord.DisplayRing
import com.renderham.pocketchord.Ink
import com.renderham.pocketchord.R
import kotlinx.coroutines.delay

/** Poses laid out left to right in the sprite sheet (each is 64×64 px). */
private const val FRAMES = 8
private const val FRAME_MS = 150L

/**
 * Second OLED beside the joystick: a pixel Miku dancing through the eight
 * poses of `miku_dance.png`. `tools/vintage_assets/build_miku_dance.py` turns
 * the AI-generated sheet into a three-level white alpha mask (off, dim,
 * bright); the sheet is tinted here in the theme's [DisplayDance] color
 * (bright amber on GRUVBOX, bright cyan on MIKU), so one asset serves every
 * theme. Same ink bezel + inset ring as [OledDisplay]. Nearest-neighbour
 * scaling with whole-pixel cells keeps the pixels crisp; the frame counter
 * is read in the draw phase only, so the dance redraws without recomposing.
 */
@Composable
fun MikuDisplay(modifier: Modifier = Modifier) {
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(FRAME_MS)
            frame = (frame + 1) % FRAMES
        }
    }
    // Loaded once through the platform resource APIs; drawable-nodpi keeps
    // the decode 1:1, so the sheet is exactly 8×64 by 64 pixels.
    val context = LocalContext.current
    val sheet = remember(context) {
        (ResourcesCompat.getDrawable(context.resources, R.drawable.miku_dance, null) as BitmapDrawable)
            .bitmap.asImageBitmap()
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
                val side = sheet.height
                // Whole-pixel cells: every sprite pixel is the same size on screen.
                val cell = minOf(size.width / side, size.height / side).toInt().coerceAtLeast(1)
                val shown = cell * side
                val corner = IntOffset(
                    ((size.width - shown) / 2f).toInt(),
                    ((size.height - shown) / 2f).toInt(),
                )
                drawImage(
                    image = sheet,
                    srcOffset = IntOffset(frame * side, 0),
                    srcSize = IntSize(side, side),
                    dstOffset = corner,
                    dstSize = IntSize(shown, shown),
                    colorFilter = ColorFilter.tint(DisplayDance),
                    filterQuality = FilterQuality.None,
                )
            },
    ) {}
}
