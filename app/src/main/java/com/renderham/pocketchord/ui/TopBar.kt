package com.renderham.pocketchord.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renderham.pocketchord.CoralContrast
import com.renderham.pocketchord.Cream
import com.renderham.pocketchord.FnKey
import com.renderham.pocketchord.GreyBtn
import com.renderham.pocketchord.GreyBtnPressed
import com.renderham.pocketchord.Ink
import com.renderham.pocketchord.RedBtn
import com.renderham.pocketchord.RedBtnPressed
import com.renderham.pocketchord.SpeakerGrill
import com.renderham.pocketchord.YellowBtn
import com.renderham.pocketchord.YellowBtnPressed
import com.renderham.pocketchord.YellowContrast

/** Left: logo over the speaker grill (hardware top-left). Pure leaf. */
@Composable
fun LogoColumn(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = "HiChord",
            fontSize = 18.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.SansSerif,
            color = Ink,
        )
        SpeakerGrill(modifier = Modifier.size(44.dp))
    }
}

/**
 * The 3 hardware menu buttons: Key · Sound · Mode (S7i). Labels/active
 * flags arrive as values; every gesture leaves via callback — key-hold
 * combo detection (comboGuard, held flags) stays screen-side.
 */
@Composable
fun RowScope.FnKeyRow(
    keyName: String,
    presetName: String,
    modeLabel: String,
    keyActive: Boolean,
    soundActive: Boolean,
    modeActive: Boolean,
    onKeyTap: () -> Unit,
    onKeyLongPress: () -> Unit,
    onKeyDown: () -> Unit,
    onKeyUp: () -> Unit,
    onSoundTap: () -> Unit,
    onSoundLongPress: () -> Unit,
    onSoundDown: () -> Unit,
    onSoundUp: () -> Unit,
    onModeTap: () -> Unit,
    onModeLongPress: () -> Unit,
    onModeDown: () -> Unit,
    onModeUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.weight(1.2f),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FnKey(
            label = "Key",
            value = keyName,
            color = GreyBtn,
            pressedColor = GreyBtnPressed,
            textColor = Ink,
            active = keyActive,
            modifier = Modifier.weight(1f),
            onTap = onKeyTap,
            onLongPress = onKeyLongPress,
            onDown = onKeyDown,
            onUp = onKeyUp,
        )
        FnKey(
            label = "Sound",
            value = presetName,
            color = YellowBtn,
            pressedColor = YellowBtnPressed,
            textColor = YellowContrast,
            active = soundActive,
            modifier = Modifier.weight(1f),
            onTap = onSoundTap,
            onLongPress = onSoundLongPress,
            onDown = onSoundDown,
            onUp = onSoundUp,
        )
        FnKey(
            label = "Mode",
            value = modeLabel,
            color = RedBtn,
            pressedColor = RedBtnPressed,
            textColor = CoralContrast,
            active = modeActive,
            modifier = Modifier.weight(1f),
            onTap = onModeTap,
            onLongPress = onModeLongPress,
            onDown = onModeDown,
            onUp = onModeUp,
        )
    }
}

/** Settings gear (app-only; not on the hardware). */
@Composable
fun GearButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(36.dp)
            .background(Ink, RoundedCornerShape(50))
            .clickable { onClick() }
            .semantics { contentDescription = "Settings" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Settings,
            contentDescription = null,
            tint = Cream,
            modifier = Modifier.size(20.dp),
        )
    }
}
