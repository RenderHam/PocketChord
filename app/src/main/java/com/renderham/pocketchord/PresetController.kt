package com.renderham.pocketchord

import android.content.SharedPreferences
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.renderham.pocketchord.audio.DrumKit
import com.renderham.pocketchord.audio.EnvelopePreset
import com.renderham.pocketchord.audio.FxType
import com.renderham.pocketchord.audio.LoopGenre
import com.renderham.pocketchord.audio.Preset
import com.renderham.pocketchord.preset.PresetSnapshot
import com.renderham.pocketchord.theory.ArpGrid
import com.renderham.pocketchord.theory.ArpOrder
import com.renderham.pocketchord.theory.Randomizer
import com.renderham.pocketchord.theory.Scale

/**
 * Presets + dice (S7): user-slot snapshots and the randomize actions that
 * used to be local funs in the composition. Owns the preset-menu state
 * (slot selection/confirm/status, dice flash, chord inversion); writes go
 * to [AppViewModel] (persisted settings) and the screen supplies audio/UI
 * side-effects (stop-all, FX limiting, haptics, menu, persist) as lambdas.
 */
class PresetController(
    private val prefs: SharedPreferences,
    private val vm: AppViewModel,
    private val transport: TransportController,
    /** Screen-held inversion state (not persisted; not part of the VM domain). */
    private val inversionState: MutableIntState,
    private val persist: () -> Unit,
    private val stopAllAudio: () -> Unit,
    private val refreshHeldChord: () -> Unit,
    private val haptic: () -> Unit,
    private val setFxLimited: (FxType, Boolean) -> Unit,
    private val setMenu: (Menu) -> Unit,
    private val armComboGuard: () -> Unit,
) {
    /** Selected user slot 0..3 (preset menu). */
    val presetSel = mutableIntStateOf(0)

    /** Pending save/load confirmation step in the preset menu. */
    val presetConfirm = mutableStateOf<PresetConfirm?>(null)

    /** Transient slot result flash (SAVED / LOADED / EMPTY). */
    val presetStatus = mutableStateOf<String?>(null)

    /** Dice result flash on the OLED (cleared by the screen's effect). */
    val randomFlash = mutableStateOf<String?>(null)

    private val sequencer get() = transport.sequencer
    private val soundCount get() = Preset.FACTORY.size + if (vm.hasSample.value) 1 else 0

    fun rollSound() {
        vm.presetIndex.value = Randomizer.presetIndex()
        setFxLimited(Randomizer.fx(), false)
        vm.envPreset.value = Randomizer.envelope()
        // A named shape clears the envelope fine-tune (manual).
        vm.settings.value = vm.settings.value.copy(envAttackMs = null, envReleaseMs = null)
        vm.settings.value.save(prefs)
    }

    fun showRandomFlash(text: String) {
        setMenu(Menu.NONE)
        randomFlash.value = text
        persist()
    }

    /** Sound menu hold+click: new waveform/env/effects — key, tempo, rate stay. */
    fun randomSound() {
        rollSound()
        refreshHeldChord()
        showRandomFlash("RANDOMIZED SOUND")
    }

    /** Mode menu hold+click: new seq pattern, arp order, arp rate and arp grid — sound stays. */
    fun randomPattern() {
        if (sequencer.playing) transport.stopSeqPlayback()
        sequencer.writePattern(Randomizer.seqSteps())
        vm.arpOrder.value = Randomizer.arpOrder()
        vm.arpRateMs.value = Randomizer.arpRateMs()
        vm.arpGrid.value = Randomizer.arpGrid()
        transport.seqTick.intValue++
        refreshHeldChord()
        showRandomFlash("RANDOMIZED PATTERN")
    }

    /** Key menu hold+click: the full slot-machine — sound, key, scale, tempo, patterns. */
    fun randomAll() {
        rollSound()
        vm.keyIndex.value = Randomizer.key()
        vm.scale.value = Randomizer.scale()
        vm.bpm.value = Randomizer.bpm()
        if (sequencer.playing) transport.stopSeqPlayback()
        sequencer.writePattern(Randomizer.seqSteps())
        vm.arpOrder.value = Randomizer.arpOrder()
        vm.arpRateMs.value = Randomizer.arpRateMs()
        vm.arpGrid.value = Randomizer.arpGrid()
        transport.seqTick.intValue++
        refreshHeldChord()
        showRandomFlash("RANDOMIZED ALL")
    }

    fun captureSnapshot(): PresetSnapshot = PresetSnapshot(
        key = vm.keyIndex.value,
        octave = vm.octave.value,
        scale = vm.scale.value.name,
        inversion = inversionState.intValue,
        preset = vm.presetIndex.value,
        fx = vm.fxType.value.name,
        env = vm.envPreset.value.name,
        glide = vm.settings.value.glide.name,
        vlead = vm.voiceLead.value,
        arpRate = vm.arpRateMs.value,
        arpOrder = vm.arpOrder.value.name,
        repeatDiv = vm.repeatDiv.value.name,
        bpm = vm.bpm.value,
        mode = vm.mode.value.name,
        drumKit = vm.drumKit.value.name,
        loopGenre = vm.loopGenre.value.name,
        seq = sequencer.steps.joinToString(","),
        arpGrid = ArpGrid.encode(vm.arpGrid.value),
    )

    fun applySnapshot(s: PresetSnapshot) {
        stopAllAudio()
        vm.keyIndex.value = s.key.coerceIn(0, 11)
        vm.octave.value = s.octave.coerceIn(-1, 1)
        runCatching { vm.scale.value = Scale.valueOf(s.scale) }
        inversionState.intValue = s.inversion.coerceIn(0, 3)
        vm.presetIndex.value = s.preset.coerceIn(0, soundCount - 1)
        runCatching { setFxLimited(FxType.valueOf(s.fx), false) }
        runCatching { vm.envPreset.value = EnvelopePreset.valueOf(s.env) }
        // Named ADSR shape from the preset: clears the fine-tune (manual).
        vm.settings.value = vm.settings.value.copy(
            glide = GlideLevel.fromStored(s.glide),
            envAttackMs = null,
            envReleaseMs = null,
        )
        vm.settings.value.save(prefs)
        vm.voiceLead.value = s.vlead
        vm.arpRateMs.value = s.arpRate.coerceIn(50, 500)
        runCatching { vm.arpOrder.value = ArpOrder.valueOf(s.arpOrder) }
        vm.arpGrid.value = ArpGrid.parse(s.arpGrid)
        runCatching { vm.repeatDiv.value = RepeatDiv.valueOf(s.repeatDiv) }
        vm.bpm.value = s.bpm
        runCatching { vm.mode.value = PlayMode.valueOf(s.mode) }
        runCatching { vm.drumKit.value = DrumKit.valueOf(s.drumKit) }
        runCatching { vm.loopGenre.value = LoopGenre.valueOf(s.loopGenre) }
        runCatching {
            val steps = s.seq.split(",").map { it.toInt() }
            if (steps.size == sequencer.length) sequencer.writePattern(steps.toIntArray())
        }
        persist()
        refreshHeldChord()
    }

    fun openPresetMenu() {
        haptic()
        armComboGuard()
        presetConfirm.value = null
        presetStatus.value = null
        setMenu(Menu.PRESET)
        if (vm.mode.value == PlayMode.DRONE) stopAllAudio()
    }

    fun savePresetSlot() {
        val encoded = captureSnapshot().encode()
        vm.slotData.value = vm.slotData.value.toMutableList().also { it[presetSel.intValue] = encoded }
        prefs.edit().putString("userPreset${presetSel.intValue + 1}", encoded).apply()
        presetStatus.value = "SAVED"
    }

    fun loadPresetSlot() {
        val snap = vm.slotData.value[presetSel.intValue]?.let { PresetSnapshot.decode(it) }
        if (snap == null) {
            presetStatus.value = "EMPTY"
            return
        }
        applySnapshot(snap)
        presetStatus.value = "LOADED"
    }
}
