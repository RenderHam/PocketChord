package com.renderham.pocketchord.audio

import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.os.Handler
import android.os.Looper
import com.renderham.pocketchord.theory.ChordTheory
import java.util.concurrent.locks.LockSupport

/**
 * Nanoseconds between MIDI clock ticks (24 per quarter note) at [bpm], or
 * -1 when the tempo is not usable yet. Top-level so unit tests can load it
 * without touching [MidiOut]'s android.media.midi references.
 */
fun tickIntervalNanos(bpm: Int): Long =
    if (bpm <= 0) -1L else 60_000_000_000L / (bpm * 24L)

/**
 * Mirrors note events to the first connected MIDI device (channel 1).
 * Safe no-op when there is no device, the port dies, or the cable is yanked —
 * [onDeviceLost] fires on the main thread so the UI can switch itself off.
 */
class MidiOut(midiManager: MidiManager?) {
    var connected = false
        private set

    /** Fired on the main thread when the open device disappears. */
    var onDeviceLost: (() -> Unit)? = null

    private val manager = midiManager
    private var device: MidiDevice? = null
    private var port: MidiInputPort? = null
    private var info: MidiDeviceInfo? = null
    private var registered = false

    private val callback = object : MidiManager.DeviceCallback() {
        override fun onDeviceRemoved(deviceInfo: MidiDeviceInfo) {
            if (deviceInfo == info) {
                close()
                onDeviceLost?.invoke()
            }
        }
    }

    /** Opens the first device that accepts input; result arrives on the main thread. */
    fun open(onResult: (Boolean) -> Unit) {
        if (connected) {
            onResult(true)
            return
        }
        val mm = manager
        if (mm == null) {
            onResult(false)
            return
        }
        val handler = Handler(Looper.getMainLooper())
        if (!registered) {
            mm.registerDeviceCallback(callback, handler)
            registered = true
        }
        val target = mm.devices.firstOrNull { it.inputPortCount > 0 }
        if (target == null) {
            onResult(false)
            return
        }
        mm.openDevice(target, { dev ->
            val p = dev?.runCatching { openInputPort(0) }?.getOrNull()
            if (dev != null && p != null) {
                device = dev
                port = p
                info = target
                connected = true
                onResult(true)
            } else {
                dev?.close()
                onResult(false)
            }
        }, handler)
    }

    fun close() {
        stopClock()
        port?.runCatching { close() }
        device?.runCatching { close() }
        port = null
        device = null
        info = null
        connected = false
        if (registered) {
            manager?.unregisterDeviceCallback(callback)
            registered = false
        }
    }

    /** Live tempo read by the clock thread (main-thread Compose state). */
    var bpmProvider: (() -> Int)? = null

    @Volatile
    private var clockRunning = false
    private var clockThread: Thread? = null

    /**
     * Stream `0xF8` at 24/ppq paced to [bpmProvider], preceded by Start
     * (`0xFA`). Ticks pause while the tempo reads 0. Audio-clock quality
     * comes from a dedicated thread on absolute nanoTime — the 50 ms render
     * block would bunch ticks into visible bursts.
     */
    fun startClock() {
        if (clockRunning || !connected) return
        clockRunning = true
        sendBytes(byteArrayOf(0xFA.toByte()))
        clockThread = Thread({
            var next = System.nanoTime()
            while (clockRunning) {
                val interval = tickIntervalNanos(bpmProvider?.invoke() ?: 0)
                if (interval > 0) {
                    next += interval
                    sendBytes(byteArrayOf(0xF8.toByte()))
                    var wait = next - System.nanoTime()
                    while (wait > 0 && clockRunning) {
                        // Chunked so stopClock's join never waits out a slow tempo.
                        LockSupport.parkNanos(wait.coerceAtMost(20_000_000L))
                        wait = next - System.nanoTime()
                    }
                    if (wait <= 0 && clockRunning) next = System.nanoTime() // stalled: resync
                } else {
                    next = System.nanoTime()
                    LockSupport.parkNanos(10_000_000L)
                }
            }
        }, "pocket-chord-midi-clock").apply {
            isDaemon = true
            start()
        }
    }

    /** Stop with Stop (`0xFC`) and join the clock thread. */
    fun stopClock() {
        if (!clockRunning && clockThread == null) return
        clockRunning = false
        sendBytes(byteArrayOf(0xFC.toByte()))
        clockThread?.join(200)
        clockThread = null
    }

    fun send(freq: Float, on: Boolean) {
        if (!on && freq <= 0f) {
            panic()
            return
        }
        val note = ChordTheory.freqToMidi(freq)
        val status = if (on) 0x90 else 0x80
        val vel = if (on) 100 else 0
        sendBytes(byteArrayOf(status.toByte(), note.toByte(), vel.toByte()))
    }

    /** All Notes Off on channel 1 so external synths release everything. */
    fun panic() {
        sendBytes(byteArrayOf(0xB0.toByte(), 123, 0))
    }

    private fun sendBytes(msg: ByteArray) {
        val p = port ?: return
        try {
            p.send(msg, 0, msg.size)
        } catch (_: Exception) {
            // dead port — the DeviceCallback cleans up
        }
    }
}
