package com.renderham.pocketchord

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renderham.pocketchord.audio.EnvelopePreset
import kotlinx.coroutines.delay
import kotlin.math.atan2
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** Glide / portamento levels (device Glide menu: OFF → SHORT → MEDIUM → LONG). */
enum class GlideLevel(val label: String, val ms: Float) {
    OFF("OFF", 0f),
    SHORT("SHORT", 30f),
    MEDIUM("MEDIUM", 80f),
    LONG("LONG", 240f);

    companion object {
        /** Stored names, plus legacy boolean strings from old prefs/snapshots. */
        fun fromStored(s: String?): GlideLevel =
            entries.firstOrNull { it.name == s }
                ?: if (s.toBoolean()) MEDIUM else OFF
    }
}

/** Bass line modes (device Bass menu: OFF → ROOT → SLASH). */
enum class BassMode(val label: String) {
    OFF("OFF"),
    ROOT("ROOT"),
    SLASH("SLASH"),
}

/**
 * App-level configuration exposed in the Settings screen — everything that
 * used to be compiled in. Persisted under `set_*` keys; instrument state
 * (key, scale, FX…) stays in the regular prefs via MainActivity.persist().
 */
data class AppSettings(
    val voice: Int = 8,
    val glide: GlideLevel = GlideLevel.OFF,
    val bass: BassMode = BassMode.OFF,
    val outLine: Boolean = false,
    val stereo: Boolean = false,
    val hideStatusBar: Boolean = false,
    val theme: ThemeId = ThemeId.GRUVBOX,
    val strumMs: Int = 45,
    val envAttackMs: Float? = null,
    val envReleaseMs: Float? = null,
    val formantSt: Int = 0,
    val bandQ: Float = 1f,
    val gate: Int = 31,
    val vocAttackMs: Float = 2f,
    val vocReleaseMs: Float = 25f,
    val noiseLevel: Int = 100,
) {
    fun save(prefs: SharedPreferences) {
        prefs.edit()
            .putInt("set_voice", voice)
            .putString("set_glide", glide.name)
            .putString("set_bass", bass.name)
            .putBoolean("set_out", outLine)
            .putBoolean("set_stereo", stereo)
            .putBoolean("set_hidesb", hideStatusBar)
            .putString("set_theme", theme.name)
            .putInt("set_strum", strumMs)
            .putFloat("set_atk", envAttackMs ?: -1f)
            .putFloat("set_rel", envReleaseMs ?: -1f)
            .putInt("set_formant", formantSt)
            .putFloat("set_q", bandQ)
            .putInt("set_gate", gate)
            .putFloat("set_vatk", vocAttackMs)
            .putFloat("set_vrel", vocReleaseMs)
            .putInt("set_noise", noiseLevel)
            .apply()
    }

    companion object {
        /** Device voice-pool options (OSC menu: 8 → 4 → 2 → 1). */
        val VOICES = listOf(8, 4, 2, 1)

        fun load(prefs: SharedPreferences): AppSettings {
            // Current key first; "glide" was once a boolean pref — accept either legacy shape.
            val glideStored = runCatching { prefs.getString("set_glide", null) }.getOrNull()
                ?: runCatching { prefs.getString("glide", null) }.getOrNull()
                ?: runCatching {
                    if (prefs.getBoolean("glide", false)) GlideLevel.MEDIUM.name
                    else GlideLevel.OFF.name
                }.getOrNull()
            return AppSettings(
                voice = prefs.getInt("set_voice", 8).let { if (it in VOICES) it else 8 },
                glide = GlideLevel.fromStored(glideStored),
                bass = runCatching { BassMode.valueOf(prefs.getString("set_bass", "OFF")!!) }
                    .getOrDefault(BassMode.OFF),
                outLine = prefs.getBoolean("set_out", false),
                stereo = prefs.getBoolean("set_stereo", false),
                hideStatusBar = prefs.getBoolean("set_hidesb", false),
                theme = runCatching {
                    ThemeId.valueOf(prefs.getString("set_theme", ThemeId.GRUVBOX.name)!!)
                }.getOrDefault(ThemeId.GRUVBOX),
                strumMs = prefs.getInt("set_strum", 45).coerceIn(15, 150),
                envAttackMs = prefs.getFloat("set_atk", -1f).takeIf { it > 0f }
                    ?.coerceIn(0.1f, 5000f),
                envReleaseMs = prefs.getFloat("set_rel", -1f).takeIf { it > 0f }
                    ?.coerceIn(0.1f, 5000f),
                formantSt = prefs.getInt("set_formant", 0).coerceIn(-12, 12),
                bandQ = prefs.getFloat("set_q", 1f).coerceIn(0.5f, 3f),
                gate = prefs.getInt("set_gate", 31).coerceIn(0, 127),
                vocAttackMs = prefs.getFloat("set_vatk", 2f).coerceIn(0.5f, 50f),
                vocReleaseMs = prefs.getFloat("set_vrel", 25f).coerceIn(1f, 200f),
                noiseLevel = prefs.getInt("set_noise", 100).coerceIn(0, 100),
            )
        }
    }
}

/**
 * Full-screen settings panel (opened from the corner gear). Cycle rows tap to
 * advance; sliders/wheels write through [onChange], which persists in the caller.
 * [envPreset] supplies the shape defaults the ADSR wheels sit on top of;
 * [onFactoryReset] wipes prefs + the mic sample (two-step confirm inside).
 */
@Composable
internal fun SettingsScreen(
    settings: AppSettings,
    envPreset: EnvelopePreset,
    onChange: (AppSettings) -> Unit,
    onFactoryReset: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Shell)
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "SETTINGS",
                fontSize = 18.sp,
                fontWeight = FontWeight.Black,
                color = Ink,
            )
            Box(
                modifier = Modifier
                    .background(Ink, RoundedCornerShape(8.dp))
                    .clickable { onClose() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "CLOSE",
                    color = Cream,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        SectionLabel("PERFORMANCE")
        CycleRow("OSC VOICES", settings.voice.toString()) {
            val i = AppSettings.VOICES.indexOf(settings.voice).coerceAtLeast(0)
            onChange(settings.copy(voice = AppSettings.VOICES[(i + 1) % AppSettings.VOICES.size]))
        }
        CycleRow("GLIDE", settings.glide.label) {
            val next = GlideLevel.entries[(settings.glide.ordinal + 1) % GlideLevel.entries.size]
            onChange(settings.copy(glide = next))
        }
        CycleRow("BASS", settings.bass.label) {
            val next = BassMode.entries[(settings.bass.ordinal + 1) % BassMode.entries.size]
            onChange(settings.copy(bass = next))
        }
        CycleRow("OUT LVL", if (settings.outLine) "LINE" else "HOT") {
            onChange(settings.copy(outLine = !settings.outLine))
        }
        CycleRow("STEREO", if (settings.stereo) "ON" else "OFF") {
            onChange(settings.copy(stereo = !settings.stereo))
        }
        CycleRow("STATUS BAR", if (settings.hideStatusBar) "HIDDEN" else "VISIBLE") {
            onChange(settings.copy(hideStatusBar = !settings.hideStatusBar))
        }
        SliderRow(
            label = "STRUM",
            valueText = "${settings.strumMs}ms",
            value = (settings.strumMs - 15f) / 135f,
            range = 0f..1f,
        ) { p ->
            val ms = (p * 9f).roundToInt() * 15 + 15
            onChange(settings.copy(strumMs = ms.coerceIn(15, 150)))
        }

        Spacer(modifier = Modifier.height(6.dp))
        SectionLabel("APPEARANCE")
        CycleRow("THEME", settings.theme.label) {
            val next = ThemeId.entries[(settings.theme.ordinal + 1) % ThemeId.entries.size]
            onChange(settings.copy(theme = next))
        }

        Spacer(modifier = Modifier.height(6.dp))
        SectionLabel("ENVELOPE FINE-TUNE (manual +wheel)")
        WheelRow(
            label = "ATTACK",
            valueMs = settings.envAttackMs,
            defaultMs = envPreset.attack * 1000f,
            onValue = { onChange(settings.copy(envAttackMs = it)) },
            onClear = if (settings.envAttackMs != null) {
                { onChange(settings.copy(envAttackMs = null)) }
            } else {
                null
            },
        )
        WheelRow(
            label = "RELEASE",
            valueMs = settings.envReleaseMs,
            defaultMs = envPreset.release * 1000f,
            onValue = { onChange(settings.copy(envReleaseMs = it)) },
            onClear = if (settings.envReleaseMs != null) {
                { onChange(settings.copy(envReleaseMs = null)) }
            } else {
                null
            },
        )

        Spacer(modifier = Modifier.height(6.dp))
        SectionLabel("VOCODER (Companion-App ranges)")
        SliderRow(
            label = "FORMANT",
            valueText = "${settings.formantSt}st",
            value = settings.formantSt.toFloat(),
            range = -12f..12f,
        ) { p -> onChange(settings.copy(formantSt = p.roundToInt())) }
        SliderRow(
            label = "BAND Q",
            valueText = "${(settings.bandQ * 10).roundToInt() / 10f}",
            value = settings.bandQ,
            range = 0.5f..3f,
        ) { p -> onChange(settings.copy(bandQ = (p * 10f).roundToInt() / 10f)) }
        SliderRow(
            label = "GATE",
            valueText = "${settings.gate}",
            value = settings.gate.toFloat(),
            range = 0f..127f,
        ) { p -> onChange(settings.copy(gate = p.roundToInt())) }
        SliderRow(
            label = "NOISE",
            valueText = "${settings.noiseLevel}%",
            value = settings.noiseLevel / 100f,
            range = 0f..1f,
        ) { p -> onChange(settings.copy(noiseLevel = (p * 20f).roundToInt() * 5)) }
        SliderRow(
            label = "V. ATTACK",
            valueText = "${(settings.vocAttackMs * 10).roundToInt() / 10f}ms",
            value = logPos(0.5f, 50f, settings.vocAttackMs),
            range = 0f..1f,
        ) { p -> onChange(settings.copy(vocAttackMs = logVal(0.5f, 50f, p))) }
        SliderRow(
            label = "V. RELEASE",
            valueText = "${(settings.vocReleaseMs * 10).roundToInt() / 10f}ms",
            value = logPos(1f, 200f, settings.vocReleaseMs),
            range = 0f..1f,
        ) { p -> onChange(settings.copy(vocReleaseMs = logVal(1f, 200f, p))) }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Picking an ADSR shape on the main screen clears the fine-tune.",
            fontSize = 11.sp,
            color = Ink.copy(alpha = 0.6f),
        )

        Spacer(modifier = Modifier.height(10.dp))
        SectionLabel("DANGER")
        FactoryResetRow(onConfirm = onFactoryReset)

        // Milestone footer: written once the stability plan shipped (S0–S7).
        val ctx = LocalContext.current
        val versionName = remember(ctx) {
            runCatching {
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
            }.getOrNull() ?: "?"
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "HiChord v$versionName · stability plan shipped ★ S0–S7",
            fontSize = 11.sp,
            color = Ink.copy(alpha = 0.45f),
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = Ink.copy(alpha = 0.55f),
        modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
    )
}

@Composable
private fun CycleRow(label: String, value: String, onTap: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Cream, RoundedCornerShape(10.dp))
            .clickable { onTap() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Text(
            text = "▸ $value",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Ink,
        )
    }
    Spacer(modifier = Modifier.height(6.dp))
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onClear: (() -> Unit)? = null,
    onChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Cream, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(valueText, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                if (onClear != null) {
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .background(Ink, RoundedCornerShape(6.dp))
                            .clickable { onClear() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "CLR",
                            color = Cream,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Ink,
                activeTrackColor = Ink,
                inactiveTrackColor = CreamPressed,
            ),
        )
    }
    Spacer(modifier = Modifier.height(6.dp))
}

private fun logPos(min: Float, max: Float, v: Float): Float =
    ln(v.coerceIn(min, max) / min) / ln(max / min)

private fun logVal(min: Float, max: Float, p: Float): Float =
    min * (max / min).pow(p.coerceIn(0f, 1f))

// —— ADSR wheels (manual "+wheel = attack / release", 0.1–5000 ms) ——

internal const val WHEEL_MIN_MS = 0.1f
internal const val WHEEL_MAX_MS = 5000f

/** Log-scaled 0..1 wheel position for a time in ms (0.1 ms … 5 s). */
internal fun wheelTFromMs(ms: Float): Float = logPos(WHEEL_MIN_MS, WHEEL_MAX_MS, ms)

/** Time in ms for a wheel position — 0.1 ms steps below 10 ms, 1 ms above. */
internal fun msFromWheelT(t: Float): Float {
    val v = logVal(WHEEL_MIN_MS, WHEEL_MAX_MS, t)
    return if (v < 10f) (v * 10f).roundToInt() / 10f else v.roundToInt().toFloat()
}

/** Angle from the wheel's top (clockwise degrees) → 0..1 across its 270° sweep. */
internal fun wheelTFromAngle(deg: Float): Float = ((deg + 135f) / 270f).coerceIn(0f, 1f)

/** ms label for the wheel readout: "0.5ms", "12ms", "1234ms". */
private fun wheelMsLabel(ms: Float): String =
    if (ms < 10f) ((ms * 10f).roundToInt() / 10f).toString() else ms.roundToInt().toString()

/**
 * Rotary fine-tune row: drag anywhere on the dial — position maps absolutely
 * onto the 270° log sweep (bottom gap clamps to the ends). [valueMs] null means
 * "shape default": the dial shows [defaultMs] and CLR is hidden until you turn it.
 */
@Composable
private fun WheelRow(
    label: String,
    valueMs: Float?,
    defaultMs: Float,
    onValue: (Float) -> Unit,
    onClear: (() -> Unit)?,
) {
    val theta = -135f + wheelTFromMs(valueMs ?: defaultMs) * 270f
    // pointerInput(Unit) never restarts — read the latest callback through a
    // state holder so a drag can't write back a stale settings snapshot.
    val onValueState = rememberUpdatedState(onValue)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Cream, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(Ink, RoundedCornerShape(50))
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                val pos = change.position
                                val dx = pos.x - size.width / 2f
                                val dy = pos.y - size.height / 2f
                                // 0° = top, clockwise — matches the dial indicator.
                                val deg = Math.toDegrees(atan2(dx.toDouble(), -dy.toDouble())).toFloat()
                                onValueState.value(msFromWheelT(wheelTFromAngle(deg)))
                            }
                        },
                ) {
                    Box(modifier = Modifier.fillMaxSize().rotate(theta)) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 5.dp)
                                .size(width = 3.dp, height = 14.dp)
                                .background(Cream, RoundedCornerShape(2.dp)),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = valueMs?.let { "${wheelMsLabel(it)}ms" } ?: "AUTO",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                )
                if (onClear != null) {
                    Box(
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .background(Ink, RoundedCornerShape(6.dp))
                            .clickable { onClear() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "CLR",
                            color = Cream,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(6.dp))
}

/**
 * Two-step erase (the device's 5 s hold + "ERASE ALL?" confirm): first tap
 * arms a red state that times out after 4 s, second tap wipes everything.
 */
@Composable
private fun FactoryResetRow(onConfirm: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) {
        if (armed) {
            delay(4_000)
            armed = false
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (armed) RedBtn else Cream, RoundedCornerShape(10.dp))
            .border(2.dp, Ink, RoundedCornerShape(10.dp))
            .clickable {
                if (armed) onConfirm() else armed = true
            }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "FACTORY RESET",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (armed) CoralContrast else Ink,
        )
        Text(
            text = if (armed) "TAP AGAIN TO ERASE ALL" else "▸ ERASE",
            fontSize = if (armed) 12.sp else 14.sp,
            fontWeight = FontWeight.Bold,
            color = if (armed) CoralContrast else Ink,
        )
    }
}
