package com.renderham.pocketchord.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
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
import com.renderham.pocketchord.GlideLevel
import com.renderham.pocketchord.Ink
import com.renderham.pocketchord.theory.Scale

/**
 * Bottom chip row (S7g): Scale (tap cycles all 12) + V.Lead + Glide + VOC +
 * OSC toggles. Pure presentation in the parent Row's scope — values arrive
 * as params, taps leave via callbacks (all state/audio logic screen-side).
 */
@Composable
fun RowScope.ChipRow(
    scale: Scale,
    voiceLead: Boolean,
    glide: GlideLevel,
    vocoderOn: Boolean,
    oscView: Boolean,
    onScaleTap: () -> Unit,
    onVoiceLeadTap: () -> Unit,
    onGlideTap: () -> Unit,
    onVocTap: () -> Unit,
    onOscTap: () -> Unit,
) {
    // One fixed chip replaces the scrolling row of 12 scale chips.
    Box(
        modifier = Modifier
            .width(60.dp)
            .height(30.dp)
            .background(
                color = Ink,
                shape = RoundedCornerShape(8.dp),
            )
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onScaleTap() })
            }
            .semantics { contentDescription = "Scale ${scale.label}, tap to cycle" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = scale.label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
    Box(
        modifier = Modifier
            .width(64.dp)
            .height(30.dp)
            .background(
                color = if (voiceLead) Ink else Cream,
                shape = RoundedCornerShape(8.dp),
            )
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onVoiceLeadTap() })
            }
            .semantics { contentDescription = "Voice leading toggle" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "V.Lead",
            fontSize = 12.sp,
            fontWeight = if (voiceLead) FontWeight.Bold else FontWeight.Medium,
            color = if (voiceLead) Color.White else Ink,
        )
    }
    Box(
        modifier = Modifier
            .width(56.dp)
            .height(30.dp)
            .background(
                color = if (glide != GlideLevel.OFF) Ink else Cream,
                shape = RoundedCornerShape(8.dp),
            )
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onGlideTap() })
            }
            .semantics { contentDescription = "Glide level ${glide.label}, tap to cycle" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (glide == GlideLevel.OFF) "Glide" else glide.label,
            fontSize = 12.sp,
            fontWeight = if (glide != GlideLevel.OFF) FontWeight.Bold else FontWeight.Medium,
            color = if (glide != GlideLevel.OFF) Color.White else Ink,
        )
    }
    Box(
        modifier = Modifier
            .width(48.dp)
            .height(30.dp)
            .background(
                color = if (vocoderOn) Ink else Cream,
                shape = RoundedCornerShape(8.dp),
            )
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onVocTap() })
            }
            .semantics { contentDescription = "Vocoder toggle" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "VOC",
            fontSize = 12.sp,
            fontWeight = if (vocoderOn) FontWeight.Bold else FontWeight.Medium,
            color = if (vocoderOn) Color.White else Ink,
        )
    }
    Box(
        modifier = Modifier
            .width(48.dp)
            .height(30.dp)
            .background(
                color = if (oscView) Ink else Cream,
                shape = RoundedCornerShape(8.dp),
            )
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onOscTap() })
            }
            .semantics { contentDescription = "Oscilloscope view toggle" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "OSC",
            fontSize = 12.sp,
            fontWeight = if (oscView) FontWeight.Bold else FontWeight.Medium,
            color = if (oscView) Color.White else Ink,
        )
    }
}
