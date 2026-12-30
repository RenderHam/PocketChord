package com.renderham.pocketchord.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import com.renderham.pocketchord.AppSettings
import com.renderham.pocketchord.AppTheme
import com.renderham.pocketchord.MainActivity
import com.renderham.pocketchord.Menu
import com.renderham.pocketchord.PlayMode
import com.renderham.pocketchord.PresetConfirm
import com.renderham.pocketchord.RepeatDiv
import com.renderham.pocketchord.TransportController
import com.renderham.pocketchord.VoicingController
import com.renderham.pocketchord.applyThemeBars
import com.renderham.pocketchord.audio.AudioEngine
import com.renderham.pocketchord.audio.DrumKit
import com.renderham.pocketchord.audio.DrumPatterns
import com.renderham.pocketchord.audio.EnvelopePreset
import com.renderham.pocketchord.audio.FxType
import com.renderham.pocketchord.audio.LoopGenre
import com.renderham.pocketchord.audio.LoopStore
import com.renderham.pocketchord.audio.Preset
import com.renderham.pocketchord.audio.SampleStore
import com.renderham.pocketchord.audio.TapTempo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Engine-facing effects (S7l): the master settings→engine apply effect,
 * scope feeding, drum/seq clock restarts, session/sample restore, the
 * 10 Hz looper tick, status-flash auto-clears and the lifecycle hooks —
 * extracted verbatim from HiChordScreen. Values arrive as params (effect
 * keys), live reads (mixerOpen, drumKit, held state, vocoderOn in hooks)
 * as providers, and screen-state writes as callbacks (status clears carry
 * the expected value so the "still current?" guard stays screen-side).
 */
@Composable
fun EngineEffects(
    engine: AudioEngine,
    activity: MainActivity,
    transport: TransportController,
    voicingCtl: VoicingController,
    preset: Preset,
    presetIndex: Int,
    volume: Float,
    fxType: FxType,
    bpm: Int,
    envPreset: EnvelopePreset,
    settings: AppSettings,
    metroOn: Boolean,
    oscView: Boolean,
    mode: PlayMode,
    repeatDiv: RepeatDiv,
    loopGenre: LoopGenre,
    presetStatus: String?,
    menu: Menu,
    presetSel: Int,
    presetConfirm: PresetConfirm?,
    randomFlash: String?,
    loopStatus: String?,
    micStatus: String?,
    fxStatus: String?,
    recording: Boolean,
    soundHeld: Boolean,
    modeHeld: Boolean,
    comboGuard: Boolean,
    scopeSamples: FloatArray,
    mixerOpen: () -> Boolean,
    drumKit: () -> DrumKit,
    hasHeld: () -> Boolean,
    vocoderOn: () -> Boolean,
    seqVoicing: (Int) -> FloatArray,
    clearHeldFreqs: () -> Unit,
    onScopeTick: () -> Unit,
    onLoopTick: () -> Unit,
    onRecTick: () -> Unit,
    clearLoopStatus: (String) -> Unit,
    clearMicStatus: (String) -> Unit,
    clearFxStatus: (String) -> Unit,
    clearRandomFlash: () -> Unit,
    clearPresetStatus: () -> Unit,
    clearComboGuard: () -> Unit,
    closeMenu: () -> Unit,
    onVocoderOnChange: (Boolean) -> Unit,
    applyVocoderFxPolicy: () -> Unit,
    persist: () -> Unit,
    stopAllAudio: () -> Unit,
    stopRecordingIfActive: () -> Unit,
) {
    LaunchedEffect(presetIndex, volume, fxType, bpm, envPreset, settings) {
        engine.setPreset(preset)
        engine.setVolume(volume)
        engine.setFx(fxType)
        engine.setEnvelope(envPreset)
        engine.setGlide(settings.glide.ms)
        engine.setVoiceLimit(settings.voice)
        engine.setOutLevel(settings.outLine)
        engine.setEnvelopeTweak(
            settings.envAttackMs?.let { it / 1000f },
            settings.envReleaseMs?.let { it / 1000f },
        )
        engine.setStereo(settings.stereo)
        engine.configureVocoder(
            settings.formantSt,
            settings.bandQ,
            settings.gate,
            settings.vocAttackMs,
            settings.vocReleaseMs,
            settings.noiseLevel,
        )
        engine.setBpm(bpm) // shared bar clock (looper + drum/seq phase)
        if (bpm > 0) {
            engine.setDelayMs(TapTempo.quarterNoteMs(bpm))
        }
    }

    // Settings STATUS BAR row: apply on launch and on every toggle.
    val statusBarHost = LocalActivity.current as? MainActivity
    LaunchedEffect(settings.hideStatusBar) {
        statusBarHost?.applyStatusBar(settings.hideStatusBar)
    }

    // Settings THEME row: push the selection into the live theme — every
    // token getter and the joystick art read AppTheme.current — then refresh
    // the system-bar chrome, a window API that Compose can't repaint.
    LaunchedEffect(settings.theme) {
        AppTheme.current = settings.theme
        activity.window.applyThemeBars()
    }

    // OSC view: feed the engine's output ring, sample it at ~30 fps.
    LaunchedEffect(oscView) {
        engine.setScope(oscView)
        if (!oscView) return@LaunchedEffect
        while (true) {
            engine.scope.readInto(scopeSamples)
            onScopeTick()
            delay(33)
        }
    }

    // Re-gate Repeat when the clock or subdivision changes while a chord is held.
    LaunchedEffect(bpm, repeatDiv) {
        if (mode == PlayMode.REPEAT && hasHeld()) voicingCtl.refreshVoicing()
    }

    // Restart sequencer on the new clock without losing the pattern.
    LaunchedEffect(bpm) {
        if (mode == PlayMode.SEQ && transport.sequencer.playing) {
            transport.startSeqPlayback(bpm, seqVoicing, clearHeldFreqs)
        }
    }

    // Drum Loops: bar of 16ths at TAP BPM while mode is active.
    // Phase-offset entry: when the bar clock runs, join the pattern at the
    // step the grid is already on (instant start, downbeat-aligned).
    LaunchedEffect(mode, loopGenre, bpm) {
        if (mode != PlayMode.LOOPS) return@LaunchedEffect
        val steps = DrumPatterns.stepsFor(loopGenre)
        val stepMs = TapTempo.subdivisionMs(bpm, DrumPatterns.BEATS_PER_STEP).toLong()
        var start = 0
        if (engine.clock.running) {
            val entry = engine.clock.patternEntry(steps.size)
            start = entry.index
            val waitMs = (entry.waitFraction * stepMs).toLong()
            if (waitMs > 0) delay(waitMs)
        }
        while (true) {
            for (i in steps.indices) {
                val step = steps[(start + i) % steps.size]
                for ((voice, vel) in step) {
                    engine.drumHit(voice, drumKit(), vel)
                }
                delay(stepMs)
            }
        }
    }

    // Mode change (or leaving the screen) always stops Seq and releases its notes.
    DisposableEffect(mode) {
        onDispose { transport.stopSeqPlayback() }
    }

    // Dice splash clears itself after a beat ("wait for it to clear before you play").
    LaunchedEffect(randomFlash) {
        if (randomFlash != null) {
            delay(1_400)
            clearRandomFlash()
        }
    }

    // The Sound+Mode combo's own tap/long-press events must not fire after it
    // opens the preset menu; re-arm once both fingers are up and events settle.
    LaunchedEffect(soundHeld, modeHeld) {
        if (comboGuard && !soundHeld && !modeHeld) {
            delay(150)
            if (!soundHeld && !modeHeld) clearComboGuard()
        }
    }

    // Preset confirmations (SAVED / LOADED / EMPTY) flash for a beat.
    LaunchedEffect(presetStatus) {
        if (presetStatus != null) {
            delay(1_500)
            clearPresetStatus()
        }
    }

    // The preset menu closes itself after 5s without input (per the manual).
    LaunchedEffect(menu, presetSel, presetConfirm) {
        if (menu == Menu.PRESET) {
            delay(5_000)
            if (menu == Menu.PRESET) closeMenu()
        }
    }

    // Restore the vocoder mic if it was on when the app was closed.
    LaunchedEffect(Unit) {
        if (vocoderOn()) {
            val granted = ContextCompat.checkSelfPermission(
                activity,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            val onNow = granted && engine.setVocoder(true)
            onVocoderOnChange(onNow)
            if (onNow) applyVocoderFxPolicy()
            persist()
        }
    }

    // Restore the last mic take (survives power-off) off the main thread.
    LaunchedEffect(Unit) {
        launch(Dispatchers.IO) {
            val saved = SampleStore.load(activity.filesDir)
            if (saved != null) engine.loadSample(saved.first, saved.second)
        }
    }

    // Restore the looper session off the main thread; arm taps wait on storeReady.
    LaunchedEffect(Unit) {
        launch(Dispatchers.IO) {
            val session = LoopStore.load(activity.filesDir)
            if (session != null) engine.looper.importSession(session)
            engine.looper.storeReady = true
        }
    }
    LaunchedEffect(metroOn) { engine.setMetro(metroOn) }

    // 10 Hz looper tick (S2b): refresh transport UI only while the looper
    // needs it — playing, mixer open, session loading, cap flash. Idle
    // frames skip loopTick so the screen stops redrawing 10×/s; the
    // close-event save drain runs every frame either way (no UI state).
    LaunchedEffect(Unit) {
        var wasActive = true
        while (true) {
            val active =
                engine.looper.anyActive() ||
                    mixerOpen() ||
                    !engine.looper.storeReady ||
                    System.currentTimeMillis() < engine.looper.cappedUntil
            if (active || wasActive) onLoopTick()
            wasActive = active
            if (engine.looper.closeEvents.getAndSet(0) > 0) {
                engine.looper.saveTo(activity.filesDir)
            }
            delay(100)
        }
    }
    LaunchedEffect(loopStatus) {
        val status = loopStatus ?: return@LaunchedEffect
        delay(2_000)
        clearLoopStatus(status)
    }

    // REC timer while pad 1 is held; mic status flashes for 2 s.
    LaunchedEffect(recording) {
        while (recording) {
            delay(100)
            onRecTick()
        }
    }
    LaunchedEffect(micStatus) {
        val status = micStatus ?: return@LaunchedEffect
        delay(2_000)
        clearMicStatus(status)
    }
    LaunchedEffect(fxStatus) {
        val status = fxStatus ?: return@LaunchedEffect
        delay(2_000)
        clearFxStatus(status)
    }

    DisposableEffect(engine) {
        engine.onFocusLoss = { stopAllAudio() }
        activity.onPauseHook = {
            stopRecordingIfActive()
            engine.setVocoder(false)
            engine.looper.saveTo(activity.filesDir)
        }
        activity.onResumeHook = {
            if (vocoderOn() && !engine.setVocoder(true)) {
                onVocoderOnChange(false)
                persist()
            }
        }
        onDispose {
            engine.onFocusLoss = null
            activity.onPauseHook = null
            activity.onResumeHook = null
        }
    }
}
