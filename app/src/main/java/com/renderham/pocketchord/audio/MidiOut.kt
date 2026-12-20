package com.renderham.pocketchord.audio

import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.os.Handler
import android.os.Looper
import com.renderham.pocketchord.theory.ChordTheory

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

    fun send(freq: Float, on: Boolean) {
        if (!on && freq <= 0f) {
            panic()
            return
        }
        val p = port ?: return
        try {
            val note = ChordTheory.freqToMidi(freq)
            val status = if (on) 0x90 else 0x80
            val vel = if (on) 100 else 0
            val msg = byteArrayOf(status.toByte(), note.toByte(), vel.toByte())
            p.send(msg, 0, msg.size)
        } catch (_: Exception) {
            // dead port — the DeviceCallback cleans up
        }
    }

    /** All Notes Off on channel 1 so external synths release everything. */
    fun panic() {
        val p = port ?: return
        try {
            val msg = byteArrayOf(0xB0.toByte(), 123, 0)
            p.send(msg, 0, msg.size)
        } catch (_: Exception) {
        }
    }
}
