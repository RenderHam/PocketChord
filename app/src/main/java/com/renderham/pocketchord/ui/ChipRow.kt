package com.renderham.pocketchord.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renderham.pocketchord.ComicChip
import com.renderham.pocketchord.Cream
import com.renderham.pocketchord.GlideLevel
import com.renderham.pocketchord.Ink
import com.renderham.pocketchord.theory.Scale

/**
 * Bottom chip row (S7g): Scale (tap cycles all 12) + V.Lead + Glide + VOC +
 * OSC toggles. Pure presentation in the parent Row's scope — values arrive
 * as params, taps leave via callbacks (all state/audio logic screen-side).
 * Each chip is a vintage [ComicChip] pill (hard shadow, ink outline, cream
 * face inverting to ink while active) inside the screen's scrolling row.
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
    ComicChip(
        active = true,
        width = 60.dp,
        description = "Scale ${scale.label}, tap to cycle",
        onTap = { onScaleTap() },
    ) {
        Text(
            text = scale.label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = Cream,
        )
    }
    ComicChip(
        active = voiceLead,
        width = 64.dp,
        description = "Voice leading toggle",
        onTap = { onVoiceLeadTap() },
    ) {
        Text(
            text = "V.Lead",
            fontSize = 12.sp,
            fontWeight = if (voiceLead) FontWeight.Bold else FontWeight.Medium,
            color = if (voiceLead) Cream else Ink,
        )
    }
    ComicChip(
        active = glide != GlideLevel.OFF,
        width = 56.dp,
        description = "Glide level ${glide.label}, tap to cycle",
        onTap = { onGlideTap() },
    ) {
        Text(
            text = if (glide == GlideLevel.OFF) "Glide" else glide.label,
            fontSize = 12.sp,
            fontWeight = if (glide != GlideLevel.OFF) FontWeight.Bold else FontWeight.Medium,
            color = if (glide != GlideLevel.OFF) Cream else Ink,
        )
    }
    ComicChip(
        active = vocoderOn,
        width = 48.dp,
        description = "Vocoder toggle",
        onTap = { onVocTap() },
    ) {
        Text(
            text = "VOC",
            fontSize = 12.sp,
            fontWeight = if (vocoderOn) FontWeight.Bold else FontWeight.Medium,
            color = if (vocoderOn) Cream else Ink,
        )
    }
    ComicChip(
        active = oscView,
        width = 48.dp,
        description = "Oscilloscope view toggle",
        onTap = { onOscTap() },
    ) {
        Text(
            text = "OSC",
            fontSize = 12.sp,
            fontWeight = if (oscView) FontWeight.Bold else FontWeight.Medium,
            color = if (oscView) Cream else Ink,
        )
    }
}
