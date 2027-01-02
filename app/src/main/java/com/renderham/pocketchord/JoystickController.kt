package com.renderham.pocketchord

import android.content.SharedPreferences
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.renderham.pocketchord.audio.AudioEngine
import com.renderham.pocketchord.audio.DrumKit
import com.renderham.pocketchord.audio.EnvelopePreset
import com.renderham.pocketchord.audio.FxType
import com.renderham.pocketchord.audio.LoopGenre
import com.renderham.pocketchord.audio.LpfFx
import com.renderham.pocketchord.audio.Preset
import com.renderham.pocketchord.theory.ArpOrder
import com.renderham.pocketchord.theory.Quality
import kotlin.math.roundToInt

/**
 * Joystick dispatch (S7m): the stick's meaning per menu/mode — mixer
 * navigation, key/sound/mode/preset menus, dice holds, quality steering —
 * extracted verbatim from the composition's `onJoy`/`toggleMenu`.
 * Owns the dispatch state (menu, mixer selection, FnKey hold flags, combo
 * guard, FX flash); settings writes go to [AppViewModel]; audio side
 * effects delegate to the other controllers / screen callbacks.
 */
class JoystickController(
    private val prefs: SharedPreferences,
    private val engine: AudioEngine,
    private val vm: AppViewModel,
    private val inversionState: MutableIntState,
    /** Screen-owned FX flash state (written before this controller exists). */
    private val fxStatusState: MutableState<String?>,
    private val transport: TransportController,
    private val recordingCtl: RecordingController,
    private val haptic: () -> Unit,
    private val persist: () -> Unit,
) {
    /** Wired by the screen right after construction (declared later there).
     *  Safe: gestures can only fire after the first composition completes. */
    lateinit var presetCtl: PresetController

    /** Wired by the screen right after construction (declared later there). */
    lateinit var voicingCtl: VoicingController

    /** Stop-all-audio side effect, wired after its screen definition. */
    lateinit var stopAllAudioAction: () -> Unit

    /** Currently open hardware menu. */
    val menu = mutableStateOf(Menu.NONE)

    /** Mixer overlay open (hold LOOP). */
    val mixerOpen = mutableStateOf(false)

    /** Mixer cell selection 0..5 = tracks, 6 = MET. */
    val mixerSel = mutableIntStateOf(0)

    /** LOOP transport target track (mixer selection mirrors it for 0..5). */
    val loopTrack = mutableIntStateOf(0)

    /** FnKey hold state (combo detection for dice/preset menu). */
    val keyHeld = mutableStateOf(false)
    val soundHeld = mutableStateOf(false)
    val modeHeld = mutableStateOf(false)

    /** After a Sound+Mode combo opens the preset menu, swallows its taps. */
    val comboGuard = mutableStateOf(false)

    private val sequencer get() = transport.sequencer
    private val soundCount get() = Preset.FACTORY.size + if (vm.hasSample.value) 1 else 0

    /** Live LPF cutoff mirror (Phase 44); engine starts at LpfFx's default. */
    private var lpfCutoff = 0.35f

    fun onJoy(dir: JoyDir) {
        haptic()
        // Mixer overlay owns the stick while open (chords still play — D4).
        if (mixerOpen.value && menu.value == Menu.NONE) {
            when (dir) {
                JoyDir.W, JoyDir.NW, JoyDir.SW -> {
                    mixerSel.intValue = if (mixerSel.intValue == 0) 6 else mixerSel.intValue - 1
                    if (mixerSel.intValue < 6) loopTrack.intValue = mixerSel.intValue
                }
                JoyDir.E, JoyDir.NE, JoyDir.SE -> {
                    mixerSel.intValue = (mixerSel.intValue + 1) % 7
                    if (mixerSel.intValue < 6) loopTrack.intValue = mixerSel.intValue
                }
                JoyDir.N -> nudgeMixerGain(+1)
                JoyDir.S -> nudgeMixerGain(-1)
                JoyDir.C -> {
                    mixerOpen.value = false
                    mixerSel.intValue = loopTrack.intValue
                }
            }
            return
        }
        when (menu.value) {
            Menu.KEY -> when (dir) {
                JoyDir.W -> vm.keyIndex.intValue = (vm.keyIndex.intValue + 11) % 12
                JoyDir.E -> vm.keyIndex.intValue = (vm.keyIndex.intValue + 1) % 12
                JoyDir.N -> vm.octave.intValue = (vm.octave.intValue + 1).coerceAtMost(1)
                JoyDir.S -> vm.octave.intValue = (vm.octave.intValue - 1).coerceAtLeast(-1)
                JoyDir.C -> if (keyHeld.value) presetCtl.randomAll() else menu.value = Menu.NONE
                else -> Unit
            }
            Menu.SOUND -> when (dir) {
                JoyDir.W -> {
                    vm.presetIndex.intValue = (vm.presetIndex.intValue + soundCount - 1) % soundCount
                    persist()
                }
                JoyDir.E -> {
                    vm.presetIndex.intValue = (vm.presetIndex.intValue + 1) % soundCount
                    persist()
                }
                JoyDir.N -> {
                    val vals = FxType.entries
                    val start = vm.fxType.value.ordinal
                    var i = start
                    var skipped = false
                    while (true) {
                        i = (i + 1) % vals.size
                        val t = vals[i]
                        if (vm.vocoderOn.value && t in AudioEngine.VOCODER_BYPASS) {
                            skipped = true
                        } else {
                            vm.fxType.value = t
                            persist()
                            break
                        }
                        if (i == start) break
                    }
                    if (skipped) fxStatusState.value = "FX LIMIT"
                }
                JoyDir.S -> {
                    val vals = EnvelopePreset.entries
                    vm.envPreset.value = vals[(vm.envPreset.value.ordinal + 1) % vals.size]
                    // Named shape clears the envelope fine-tune (manual).
                    vm.settings.value = vm.settings.value.copy(envAttackMs = null, envReleaseMs = null)
                    vm.settings.value.save(prefs)
                    persist()
                }
                JoyDir.C -> if (soundHeld.value) presetCtl.randomSound() else menu.value = Menu.NONE
                else -> Unit
            }
            Menu.MODE -> when (dir) {
                JoyDir.W -> {
                    val vals = PlayMode.entries
                    vm.mode.value = vals[(vm.mode.value.ordinal + vals.size - 1) % vals.size]
                    stopAllAudioAction()
                    persist()
                }
                JoyDir.E -> {
                    val vals = PlayMode.entries
                    vm.mode.value = vals[(vm.mode.value.ordinal + 1) % vals.size]
                    stopAllAudioAction()
                    persist()
                }
                JoyDir.N -> {
                    when (vm.mode.value) {
                        PlayMode.ARP -> {
                            vm.arpRateMs.intValue = (vm.arpRateMs.intValue - 20).coerceAtLeast(50)
                            persist()
                            if (voicingCtl.heldDegrees.value.isNotEmpty()) voicingCtl.refreshVoicing()
                        }
                        PlayMode.REPEAT -> {
                            val vals = RepeatDiv.entries
                            vm.repeatDiv.value = vals[(vm.repeatDiv.value.ordinal + vals.size - 1) % vals.size]
                            persist()
                            if (voicingCtl.heldDegrees.value.isNotEmpty()) voicingCtl.refreshVoicing()
                        }
                        PlayMode.SEQ -> {
                            if (sequencer.playing) {
                                transport.stopSeqPlayback()
                            } else {
                                transport.startSeqPlayback(
                                    vm.bpm.intValue,
                                    { degree ->
                                        ChordVoicing.freqsForDegree(
                                            degree, vm.octave.intValue, vm.keyIndex.intValue,
                                            vm.quality.value, inversionState.intValue,
                                            vm.scale.value, vm.settings.value.bass,
                                        )
                                    },
                                ) {
                                    voicingCtl.heldFreqs.value.forEach { engine.noteOff(it) }
                                    voicingCtl.heldFreqs.value = FloatArray(0)
                                }
                            }
                        }
                        PlayMode.DRUMS -> {
                            val vals = DrumKit.entries
                            vm.drumKit.value = vals[(vm.drumKit.value.ordinal + vals.size - 1) % vals.size]
                            persist()
                        }
                        PlayMode.LOOPS -> {
                            val vals = LoopGenre.entries
                            vm.loopGenre.value = vals[(vm.loopGenre.value.ordinal + vals.size - 1) % vals.size]
                            persist()
                        }
                        PlayMode.STRUM -> {
                            vm.settings.value = vm.settings.value.copy(
                                strumMs = (vm.settings.value.strumMs - 15).coerceAtLeast(15),
                            )
                            vm.settings.value.save(prefs)
                        }
                        else -> Unit
                    }
                }
                JoyDir.S -> {
                    when (vm.mode.value) {
                        PlayMode.ARP -> {
                            vm.arpRateMs.intValue = (vm.arpRateMs.intValue + 20).coerceAtMost(500)
                            persist()
                            if (voicingCtl.heldDegrees.value.isNotEmpty()) voicingCtl.refreshVoicing()
                        }
                        PlayMode.REPEAT -> {
                            val vals = RepeatDiv.entries
                            vm.repeatDiv.value = vals[(vm.repeatDiv.value.ordinal + 1) % vals.size]
                            persist()
                            if (voicingCtl.heldDegrees.value.isNotEmpty()) voicingCtl.refreshVoicing()
                        }
                        PlayMode.SEQ -> {
                            transport.stopSeqPlayback()
                            sequencer.clear()
                            transport.seqTick.intValue++
                        }
                        PlayMode.DRUMS -> {
                            val vals = DrumKit.entries
                            vm.drumKit.value = vals[(vm.drumKit.value.ordinal + 1) % vals.size]
                            persist()
                        }
                        PlayMode.LOOPS -> {
                            val vals = LoopGenre.entries
                            vm.loopGenre.value = vals[(vm.loopGenre.value.ordinal + 1) % vals.size]
                            persist()
                        }
                        PlayMode.STRUM -> {
                            vm.settings.value = vm.settings.value.copy(
                                strumMs = (vm.settings.value.strumMs + 15).coerceAtMost(150),
                            )
                            vm.settings.value.save(prefs)
                        }
                        else -> Unit
                    }
                }
                JoyDir.C -> if (modeHeld.value) presetCtl.randomPattern() else menu.value = Menu.NONE
                else -> Unit
            }
            Menu.PRESET -> when (dir) {
                JoyDir.W -> {
                    presetCtl.presetSel.intValue = (presetCtl.presetSel.intValue + 3) % 4
                    presetCtl.presetConfirm.value = null
                    presetCtl.presetStatus.value = null
                }
                JoyDir.E -> {
                    presetCtl.presetSel.intValue = (presetCtl.presetSel.intValue + 1) % 4
                    presetCtl.presetConfirm.value = null
                    presetCtl.presetStatus.value = null
                }
                JoyDir.N -> when (presetCtl.presetConfirm.value) {
                    null -> presetCtl.presetConfirm.value = PresetConfirm.SAVE
                    PresetConfirm.SAVE -> {
                        presetCtl.savePresetSlot()
                        presetCtl.presetConfirm.value = null
                    }
                    PresetConfirm.LOAD -> {
                        presetCtl.loadPresetSlot()
                        presetCtl.presetConfirm.value = null
                    }
                }
                JoyDir.S -> when (presetCtl.presetConfirm.value) {
                    null -> {
                        if (vm.slotData.value[presetCtl.presetSel.intValue] != null) {
                            presetCtl.presetConfirm.value = PresetConfirm.LOAD
                        } else {
                            presetCtl.presetStatus.value = "EMPTY"
                        }
                    }
                    else -> presetCtl.presetConfirm.value = null
                }
                JoyDir.C -> menu.value = Menu.NONE
                else -> Unit
            }
            Menu.NONE -> {
                vm.quality.value = qualityForDir(dir, vm.quality.value)
                persist()
                if (voicingCtl.heldDegrees.value.isNotEmpty() && vm.mode.value != PlayMode.DRONE) {
                    voicingCtl.refreshVoicing()
                }
                if (vm.mode.value == PlayMode.DRONE && voicingCtl.droneFreqs.value.isNotEmpty()) {
                    voicingCtl.refreshVoicing()
                }
            }
        }
    }

    /** Live LPF sweep: raw vertical knob drag px, up (negative) = brighter. */
    fun onKnobDrag(dy: Float) {
        lpfCutoff = (lpfCutoff - dy / LPF_SWEEP_PX)
            .coerceIn(LpfFx.MIN_CUTOFF, 1f)
        engine.setLpfCutoff(lpfCutoff)
        val status = "LPF ${(lpfCutoff * 100).roundToInt()}%"
        if (fxStatusState.value != status) fxStatusState.value = status
    }

    fun toggleMenu(m: Menu) {
        if (comboGuard.value) return
        haptic()
        menu.value = if (menu.value == m) Menu.NONE else m
        if (menu.value != Menu.NONE) {
            mixerOpen.value = false // menus take the stick back
            // opening a menu stops drone latch so navigation is predictable
            if (vm.mode.value == PlayMode.DRONE) stopAllAudioAction()
            if (recordingCtl.recording.value) recordingCtl.stop(commit = false)
        }
    }

    /** Stick ↑/↓ in the overlay: selected track level (or click level on MET). */
    private fun nudgeMixerGain(dir: Int) {
        if (mixerSel.intValue == 6) {
            engine.setMetroGain((engine.metro.gain + dir * 0.1f).coerceIn(0f, 1f))
        } else {
            val tr = engine.looper.tracks[mixerSel.intValue]
            tr.gain = (tr.gain + dir * 0.1f).coerceIn(0f, 1f)
        }
    }

    private companion object {
        /** Vertical knob travel (px) for a full 0..1 cutoff sweep. */
        const val LPF_SWEEP_PX = 360f
    }
}

/** Joystick direction → quality (hardware Default mapping — HiChord has no bank remap). */
internal fun qualityForDir(dir: JoyDir, current: Quality): Quality = when (dir) {
    JoyDir.NW -> Quality.AUG
    JoyDir.N -> if (current == Quality.MINOR) Quality.MAJOR else Quality.MINOR
    JoyDir.NE -> Quality.DOM7
    JoyDir.E -> Quality.MAJ7
    JoyDir.SE -> Quality.NINE
    JoyDir.S -> Quality.SUS4
    JoyDir.SW -> Quality.SIXTH
    JoyDir.W -> Quality.DIM
    JoyDir.C -> Quality.DEFAULT
}
