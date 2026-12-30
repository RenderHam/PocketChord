package com.renderham.pocketchord

import android.app.Application
import android.content.Context
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import com.renderham.pocketchord.audio.DrumKit
import com.renderham.pocketchord.audio.EnvelopePreset
import com.renderham.pocketchord.audio.FxType
import com.renderham.pocketchord.audio.LoopGenre
import com.renderham.pocketchord.audio.Preset
import com.renderham.pocketchord.audio.SampleStore
import com.renderham.pocketchord.theory.ArpGrid
import com.renderham.pocketchord.theory.ArpOrder
import com.renderham.pocketchord.theory.Quality
import com.renderham.pocketchord.theory.Scale
import java.io.File

/**
 * Settings domain that must outlive the composition (F8): everything
 * `persist()` writes, AppSettings, the mic-sample flag and the preset slots.
 * The state objects are plain Compose state owned by this ViewModel, so the
 * UI keeps its `keyIndex = x` write sites unchanged. Factory reset clears
 * prefs and re-runs [loadFromPrefs] in place — the old `activity.recreate()`
 * restart is gone.
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("pocketchord", Context.MODE_PRIVATE)
    private val files = application.filesDir

    val keyIndex = mutableIntStateOf(0)
    val octave = mutableIntStateOf(0)
    val quality = mutableStateOf(Quality.DEFAULT)
    val presetIndex = mutableIntStateOf(0)
    val mode = mutableStateOf(PlayMode.PLAY)
    val scale = mutableStateOf(Scale.MAJOR)
    val volume = mutableFloatStateOf(0.8f)
    val fxType = mutableStateOf(FxType.OFF)
    val voiceLead = mutableStateOf(true)
    val envPreset = mutableStateOf(EnvelopePreset.TOUCH)
    val vocoderOn = mutableStateOf(false)
    val oscView = mutableStateOf(false)
    val arpOrder = mutableStateOf(ArpOrder.entries[0])
    val arpRateMs = mutableIntStateOf(140)
    val arpGrid = mutableStateOf(ArpGrid.parse(null))
    val repeatDiv = mutableStateOf(RepeatDiv.E)
    val bpm = mutableIntStateOf(0)
    val metroOn = mutableStateOf(false)
    val drumKit = mutableStateOf(DrumKit.CLASSIC)
    val loopGenre = mutableStateOf(LoopGenre.ROCK)
    val settings = mutableStateOf(AppSettings())
    val hasSample = mutableStateOf(false)
    val slotData = mutableStateOf<List<String?>>(List(4) { null })

    init {
        loadFromPrefs()
    }

    /**
     * The one place defaults live: init reads stored values through it, and
     * factory reset re-runs it over a cleared prefs file so every setting
     * snaps back to the same expression's default.
     */
    private fun loadFromPrefs() {
        hasSample.value = File(files, SampleStore.FILE_NAME).exists()
        keyIndex.value = prefs.getInt("key", 0)
        octave.value = prefs.getInt("octave", 0).coerceIn(-1, 1)
        quality.value = runCatching { Quality.valueOf(prefs.getString("quality", "DEFAULT")!!) }
            .getOrDefault(Quality.DEFAULT)
        presetIndex.value = prefs.getInt("preset", 0)
            .coerceIn(0, Preset.FACTORY.lastIndex + (if (hasSample.value) 1 else 0))
        mode.value = runCatching { PlayMode.valueOf(prefs.getString("mode", "PLAY")!!) }
            .getOrDefault(PlayMode.PLAY)
        scale.value = runCatching { Scale.valueOf(prefs.getString("scale", "MAJOR")!!) }
            .getOrDefault(Scale.MAJOR)
        volume.value = prefs.getFloat("volume", 0.8f)
        fxType.value = runCatching { FxType.valueOf(prefs.getString("fx", "OFF")!!) }
            .getOrDefault(FxType.OFF)
        voiceLead.value = prefs.getBoolean("vlead", true)
        envPreset.value = runCatching { EnvelopePreset.valueOf(prefs.getString("env", "TOUCH")!!) }
            .getOrDefault(EnvelopePreset.TOUCH)
        vocoderOn.value = prefs.getBoolean("voc", false)
        oscView.value = prefs.getBoolean("osc", false)
        arpOrder.value = ArpOrder.entries[prefs.getInt("arpOrder", 0).coerceIn(0, ArpOrder.entries.size - 1)]
        arpGrid.value = ArpGrid.parse(prefs.getString("arpGrid", null))
        drumKit.value = runCatching { DrumKit.valueOf(prefs.getString("drumKit", "CLASSIC")!!) }
            .getOrDefault(DrumKit.CLASSIC)
        loopGenre.value = runCatching { LoopGenre.valueOf(prefs.getString("loopGenre", "ROCK")!!) }
            .getOrDefault(LoopGenre.ROCK)
        arpRateMs.value = prefs.getInt("arpRate", 140).coerceIn(50, 500)
        repeatDiv.value = runCatching { RepeatDiv.valueOf(prefs.getString("repeatDiv", "E")!!) }
            .getOrDefault(RepeatDiv.E)
        bpm.value = prefs.getInt("bpm", 0)
        metroOn.value = prefs.getBoolean("metro", false)
        settings.value = AppSettings.load(prefs)
        AppTheme.current = settings.value.theme
        slotData.value = List(4) { i -> prefs.getString("userPreset${i + 1}", null) }
    }

    /** Wipe prefs, then reload — defaults from [loadFromPrefs] replace them. */
    fun factoryReset() {
        prefs.edit().clear().apply()
        loadFromPrefs()
    }
}
