package com.renderham.pocketchord

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.renderham.pocketchord.audio.AudioEngine
import com.renderham.pocketchord.audio.PitchDetector
import com.renderham.pocketchord.audio.Preset
import com.renderham.pocketchord.audio.SampleStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Collections

/**
 * Mic Sample capture lifecycle (S7): owns the recording state machine that
 * used to live as `remember` vars + local funs in the composition (hold
 * pad 1 in MIC mode, ≤3 s, auto-tune to C → Lead). The permission flow
 * (activity-result launcher) stays screen-side; [start] is called only
 * after permission was granted. Committing a take updates the persisted
 * settings through [AppViewModel] + the screen's [persist] callback.
 */
class RecordingController(
    private val engine: AudioEngine,
    private val scope: CoroutineScope,
    private val filesDir: File,
    private val vm: AppViewModel,
    private val persist: () -> Unit,
) {
    /** True while capturing (UI: REC/STOP pad label + timer). */
    val recording = mutableStateOf(false)

    /** Tenths of a second while recording (drives the REC timer text). */
    val recTick = mutableIntStateOf(0)

    /** Transient status flash (NO MIC / NO PITCH / SAVED). */
    val micStatus = mutableStateOf<String?>(null)

    // Mic callback thread appends; stop() copies on the calling thread.
    private val recData = Collections.synchronizedList(mutableListOf<Float>())
    private var recJob: Job? = null

    /** Begin capturing; call only after mic permission was granted. */
    fun start() {
        if (recording.value) return
        recData.clear()
        micStatus.value = null
        val started = engine.micCapture { window, n ->
            for (i in 0 until n) recData.add(window[i])
        }
        if (!started) {
            micStatus.value = "NO MIC"
            return
        }
        recording.value = true
        recTick.intValue = 0
        recJob = scope.launch {
            delay(3_000)
            if (recording.value) stop(commit = true)
        }
    }

    /**
     * Stop capturing. With [commit], trim + pitch-detect the take, load it
     * as the sample sound, persist it, and select it as the current preset.
     */
    fun stop(commit: Boolean) {
        if (!recording.value) return
        recording.value = false
        recJob?.cancel()
        recJob = null
        engine.micRelease()
        if (!commit) {
            recData.clear()
            return
        }
        val raw = FloatArray(recData.size)
        for (i in recData.indices) raw[i] = recData[i]
        recData.clear()
        val data = SampleStore.trim(raw, engine.sampleRate)
        val f0 = if (data.isEmpty()) null else PitchDetector.detect(data, engine.sampleRate)
        if (f0 == null) {
            micStatus.value = "NO PITCH"
            return
        }
        engine.loadSample(data, f0)
        SampleStore.save(filesDir, data, f0)
        micStatus.value = "SAVED"
        vm.hasSample.value = true
        vm.presetIndex.value = Preset.FACTORY.size // the take becomes the selected sound
        vm.mode.value = PlayMode.LEAD
        persist()
    }
}
