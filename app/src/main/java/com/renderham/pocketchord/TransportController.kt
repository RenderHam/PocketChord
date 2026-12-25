package com.renderham.pocketchord

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.renderham.pocketchord.audio.AudioEngine
import com.renderham.pocketchord.theory.ArpGrid
import com.renderham.pocketchord.theory.ArpOrder
import com.renderham.pocketchord.theory.StepSequencer
import com.renderham.pocketchord.theory.TapTempo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Arp / repeat / sequencer transport (S7, F15): owns the playback jobs and
 * sequencer state that used to be loose `scope.launch` jobs + `remember`
 * vars inside the composition. Constructed once with the screen's scope;
 * every start stops its predecessor first. Engine writes still post through
 * the S5 command queue — this class only schedules notes, it never touches
 * render-thread state directly.
 */
class TransportController(
    private val engine: AudioEngine,
    private val scope: CoroutineScope,
) {
    /** UI refresh counter while the sequencer plays (grid highlight). */
    val seqTick = mutableIntStateOf(0)

    /** Notes the sequencer is sounding right now (released on stop). */
    private val seqSounding = mutableStateOf(FloatArray(0))

    val sequencer = StepSequencer(length = 8)

    private var arpJob: Job? = null
    private var repeatJob: Job? = null
    private var seqJob: Job? = null

    fun stopArp() {
        arpJob?.cancel()
        arpJob = null
    }

    fun stopRepeat() {
        repeatJob?.cancel()
        repeatJob = null
    }

    fun releaseSeqNotes() {
        seqSounding.value.forEach { engine.noteOff(it) }
        seqSounding.value = FloatArray(0)
    }

    fun stopSeq() {
        seqJob?.cancel()
        seqJob = null
        sequencer.stop()
        releaseSeqNotes()
    }

    fun stopSeqPlayback() {
        stopSeq()
        seqTick.intValue++
    }

    private fun seqStepMs(bpm: Int): Int {
        val clockBpm = if (bpm > 0) bpm else 120
        return TapTempo.subdivisionMs(clockBpm, 0.5f) // eighth notes
    }

    /**
     * @param freqsForDegree screen-owned voicing (degree → chord frequencies)
     * @param clearHeld releases held pad notes (screen-owned held state)
     */
    fun startSeqPlayback(
        bpm: Int,
        freqsForDegree: (Int) -> FloatArray,
        clearHeld: () -> Unit,
    ) {
        stopSeq()
        if (!sequencer.isNotEmpty()) {
            seqTick.intValue++
            return
        }
        seqTick.intValue++
        clearHeld()
        val stepMs = seqStepMs(bpm).toLong()
        // Phase-offset entry: join the eighth-note grid where it already is.
        var waitMs = 0L
        if (engine.clock.running) {
            val entry = engine.clock.patternEntry(sequencer.length)
            sequencer.startAt(entry.index)
            waitMs = (entry.waitFraction * stepMs).toLong()
        } else {
            sequencer.startAt(0)
        }
        seqJob = scope.launch {
            try {
                if (waitMs > 0) delay(waitMs)
                while (true) {
                    val degree = sequencer.advance()
                    seqTick.intValue++
                    releaseSeqNotes()
                    if (degree in 1..7) {
                        val chord = freqsForDegree(degree)
                        chord.forEach { engine.noteOn(it) }
                        seqSounding.value = chord
                        delay(stepMs)
                    } else {
                        delay(stepMs)
                    }
                }
            } finally {
                // Mode switch / cancel must not leave the chord hanging.
                releaseSeqNotes()
            }
        }
    }

    fun startArp(notes: FloatArray, order: ArpOrder, grid: IntArray, rateMs: Int) {
        stopArp()
        if (notes.isEmpty()) return
        val seq = notes.sorted()
        var step = 0
        arpJob = scope.launch {
            while (true) {
                val velocity = ArpGrid.velocity(step, grid)
                if (velocity == null) {
                    delay(rateMs.toLong()) // rest keeps the step timing
                } else {
                    val f = seq[order.noteAt(step, seq.size)]
                    engine.noteOn(f, velocity)
                    delay(rateMs.toLong())
                    engine.noteOff(f)
                }
                step++
            }
        }
    }

    private fun repeatStepMs(bpm: Int, div: RepeatDiv): Int {
        val clockBpm = if (bpm > 0) bpm else 120
        return TapTempo.subdivisionMs(clockBpm, div.beats)
    }

    fun startRepeat(notes: FloatArray, bpm: Int, div: RepeatDiv) {
        stopRepeat()
        if (notes.isEmpty()) return
        val step = repeatStepMs(bpm, div)
        val gate = TapTempo.gateMs(step)
        val rest = (step - gate).coerceAtLeast(10)
        val chord = notes.copyOf()
        repeatJob = scope.launch {
            while (true) {
                chord.forEach { engine.noteOn(it) }
                delay(gate.toLong())
                chord.forEach { engine.noteOff(it) }
                delay(rest.toLong())
            }
        }
    }
}
