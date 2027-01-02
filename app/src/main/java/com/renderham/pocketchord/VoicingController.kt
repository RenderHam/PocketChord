package com.renderham.pocketchord

import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableStateOf
import com.renderham.pocketchord.audio.AudioEngine
import com.renderham.pocketchord.audio.DrumSynth
import com.renderham.pocketchord.theory.ChordTheory
import com.renderham.pocketchord.theory.VoiceLead
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pad voicing (S7k): held-pad state + chord-target building + press/release
 * handling, extracted verbatim from the composition's local funs. Owns the
 * held-degree/frequency state (delegated back into the screen); settings
 * reads go through [AppViewModel]; menu/recording side-effects stay
 * screen-side via callbacks. Transport starts/stops delegate to
 * [TransportController] exactly as before.
 */
class VoicingController(
    private val engine: AudioEngine,
    private val scope: CoroutineScope,
    private val vm: AppViewModel,
    private val inversionState: MutableIntState,
    private val transport: TransportController,
    private val haptic: () -> Unit,
    private val menuOpen: () -> Boolean,
    private val closeMenu: () -> Unit,
    private val startRecording: () -> Unit,
    private val stopRecording: () -> Unit,
) {
    /** Degrees currently held down (pad order pressed). */
    val heldDegrees = mutableStateOf(listOf<Int>())

    /** Frequencies currently sounding from held pads. */
    val heldFreqs = mutableStateOf(FloatArray(0))

    /** Latched DRONE frequencies (survive pad release). */
    val droneFreqs = mutableStateOf(FloatArray(0))

    /** Last built chord midis (voice-leading memory). */
    val lastMidis = mutableStateOf(IntArray(0))

    private var strumJob: Job? = null

    private val sequencer get() = transport.sequencer

    /** Strum cancel half of stop-all-audio (called first, order preserved). */
    fun cancelStrum() {
        strumJob?.cancel()
        strumJob = null
    }

    /** Release half of stop-all-audio: note-off held/drone, clear state. */
    fun releaseHeldNotes() {
        heldDegrees.value.filter { it == 2 || it == 4 || it == 6 }
            .forEach { engine.setMomentaryFx(it, false) }
        heldFreqs.value.forEach { engine.noteOff(it) }
        droneFreqs.value.forEach { engine.noteOff(it) }
        heldFreqs.value = FloatArray(0)
        droneFreqs.value = FloatArray(0)
        heldDegrees.value = listOf()
        lastMidis.value = IntArray(0)
    }

    private fun buildTarget(): FloatArray {
        val base = 48 + vm.octave.value * 12
        var midis = when {
            heldDegrees.value.isEmpty() -> return FloatArray(0)
            vm.mode.value == PlayMode.LEAD -> {
                // Monophonic: root of the (last) pressed degree
                val d = heldDegrees.value.last()
                intArrayOf(
                    ChordTheory.chordMidis(
                        vm.keyIndex.value, d, vm.quality.value,
                        baseMidi = base, inversion = 0, scale = vm.scale.value,
                    ).first(),
                )
            }
            heldDegrees.value.size == 1 -> {
                ChordTheory.chordMidis(
                    vm.keyIndex.value, heldDegrees.value.first(), vm.quality.value,
                    baseMidi = base, inversion = inversionState.intValue, scale = vm.scale.value,
                )
            }
            else -> ChordTheory.slashMidis(
                key = vm.keyIndex.value,
                bassDegree = heldDegrees.value.first(),
                upperDegree = heldDegrees.value.last(),
                quality = vm.quality.value,
                inversion = inversionState.intValue,
                scale = vm.scale.value,
            ).map { it + (base - 48) }.toIntArray()
        }
        if (vm.voiceLead.value && vm.mode.value != PlayMode.LEAD) {
            midis = VoiceLead.choose(midis, lastMidis.value)
        }
        lastMidis.value = midis
        // Manual BASS setting: low note under single-degree chords (a two-button
        // slash chord already carries its own bass from the held button).
        if (vm.settings.value.bass != BassMode.OFF && heldDegrees.value.size == 1 && vm.mode.value != PlayMode.LEAD) {
            midis = ChordVoicing.withBass(
                midis, heldDegrees.value.first(), vm.octave.value, vm.keyIndex.value,
                vm.scale.value, vm.settings.value.bass, vm.quality.value,
            )
        }
        return midis.map { ChordTheory.midiToFreq(it) }.toFloatArray()
    }

    fun refreshVoicing() {
        strumJob?.cancel()
        strumJob = null

        if (vm.mode.value == PlayMode.ARP) {
            transport.stopArp()
            transport.stopRepeat()
            transport.stopSeq()
            heldFreqs.value.forEach { engine.noteOff(it) }
            heldFreqs.value = FloatArray(0)
            val target = buildTarget()
            if (target.isEmpty()) return
            heldFreqs.value = target
            transport.startArp(target, vm.arpOrder.value, vm.arpGrid.value, vm.arpRateMs.value)
            return
        }

        if (vm.mode.value == PlayMode.REPEAT) {
            transport.stopRepeat()
            transport.stopArp()
            transport.stopSeq()
            heldFreqs.value.forEach { engine.noteOff(it) }
            heldFreqs.value = FloatArray(0)
            val target = buildTarget()
            if (target.isEmpty()) return
            heldFreqs.value = target
            transport.startRepeat(target, vm.bpm.value, vm.repeatDiv.value)
            return
        }

        if (vm.mode.value == PlayMode.SEQ) {
            // Playback owns the audio clock; live pads only preview when stopped.
            transport.stopArp()
            transport.stopRepeat()
            if (sequencer.playing) return
            val target = buildTarget()
            val toStop = heldFreqs.value.filter { f -> target.none { it == f } }
            val toStart = target.filter { f -> heldFreqs.value.none { it == f } }
            toStop.forEach { engine.noteOff(it) }
            heldFreqs.value = target
            toStart.forEach { engine.noteOn(it) }
            return
        }

        if (vm.mode.value == PlayMode.DRONE) {
            // Latch: new chord replaces drone; release does not stop audio.
            val target = buildTarget()
            if (target.isEmpty()) return
            droneFreqs.value.forEach { engine.noteOff(it) }
            heldFreqs.value.forEach { engine.noteOff(it) }
            target.forEach { engine.noteOn(it) }
            droneFreqs.value = target
            heldFreqs.value = target
            return
        }

        val target = buildTarget()
        val toStop = heldFreqs.value.filter { f -> target.none { it == f } }
        val toStart = target.filter { f -> heldFreqs.value.none { it == f } }
        toStop.forEach { engine.noteOff(it) }
        heldFreqs.value = target

        when {
            toStart.isEmpty() -> Unit
            vm.mode.value == PlayMode.STRUM && toStart.size > 1 -> {
                // Ascending roll — audible guitar-style strum
                val sorted = toStart.sorted()
                strumJob = scope.launch {
                    for (f in sorted) {
                        engine.noteOn(f)
                        delay(vm.settings.value.strumMs.toLong())
                    }
                }
            }
            else -> toStart.forEach { engine.noteOn(it) }
        }
    }

    fun pressDegree(degree: Int) {
        engine.probe.noteTouched() // S0 latency stamp (finger down)
        if (vm.mode.value == PlayMode.DRUMS || vm.mode.value == PlayMode.LOOPS) {
            haptic()
            if (menuOpen()) closeMenu()
            engine.drumHit(DrumSynth.voiceForDegree(degree), vm.drumKit.value)
            return
        }
        if (vm.mode.value == PlayMode.MIC) {
            haptic()
            if (menuOpen()) {
                closeMenu()
                return
            }
            if (degree == 1) startRecording()
            return
        }
        if (degree in heldDegrees.value) return
        if (degree == 2 || degree == 4 || degree == 6) engine.setMomentaryFx(degree, true)
        haptic()
        if (menuOpen()) closeMenu()
        val firstPad = heldDegrees.value.isEmpty()
        heldDegrees.value = heldDegrees.value + degree
        if (vm.mode.value == PlayMode.SEQ && firstPad && !sequencer.playing) {
            sequencer.write(degree)
            transport.seqTick.intValue++
        }
        refreshVoicing()
    }

    fun releaseDegree(degree: Int) {
        if (vm.mode.value == PlayMode.DRUMS || vm.mode.value == PlayMode.LOOPS) return // one-shot hits
        if (vm.mode.value == PlayMode.MIC) {
            if (degree == 1) stopRecording()
            return
        }
        if (degree !in heldDegrees.value) return
        if (degree == 2 || degree == 4 || degree == 6) engine.setMomentaryFx(degree, false)
        heldDegrees.value = heldDegrees.value - degree
        if (vm.mode.value == PlayMode.DRONE) {
            // keep latched sound; only rebuild if other pads still held
            if (heldDegrees.value.isNotEmpty()) refreshVoicing()
            return
        }
        refreshVoicing()
    }

    fun refreshHeldChord() {
        if (heldDegrees.value.isNotEmpty() && vm.mode.value != PlayMode.DRONE) refreshVoicing()
    }
}
