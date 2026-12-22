package com.renderham.pocketchord.audio

import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper

/**
 * Listens to the first connected MIDI input device (any channel) and feeds
 * raw bytes to [parser] on the main thread. Safe no-op with no device —
 * a device plugged in after [open] connects on arrival, [onDeviceLost] fires
 * on the main thread when the cable is yanked, and [close] releases whatever
 * the parser still holds.
 */
class MidiIn(midiManager: MidiManager?, private val parser: MidiInParser) {
    var connected = false
        private set

    /** Fired on the main thread when the open device disappears. */
    var onDeviceLost: (() -> Unit)? = null

    private val manager = midiManager
    private val handler = Handler(Looper.getMainLooper())
    private var device: MidiDevice? = null
    private var port: MidiOutputPort? = null
    private var info: MidiDeviceInfo? = null
    private var registered = false
    private var wanted = false
    private var result: ((Boolean) -> Unit)? = null

    private val receiver = object : MidiReceiver() {
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            // The system reuses msg — copy before hopping to the main thread.
            val copy = msg.copyOfRange(offset, offset + count)
            handler.post { parser.feed(copy, 0, copy.size) }
        }
    }

    private val callback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(deviceInfo: MidiDeviceInfo) {
            if (wanted && !connected) attempt()
        }

        override fun onDeviceRemoved(deviceInfo: MidiDeviceInfo) {
            if (deviceInfo == info) {
                close()
                onDeviceLost?.invoke()
            }
        }
    }

    /** Ask for the first MIDI-sending device; result arrives on the main thread. */
    fun open(onResult: (Boolean) -> Unit) {
        wanted = true
        result = onResult
        attempt()
    }

    private fun attempt() {
        if (connected) {
            result?.invoke(true)
            return
        }
        val mm = manager
        if (mm == null) {
            result?.invoke(false)
            return
        }
        if (!registered) {
            mm.registerDeviceCallback(callback, handler)
            registered = true
        }
        val target = mm.devices.firstOrNull { it.outputPortCount > 0 }
        if (target == null) {
            result?.invoke(false)
            return
        }
        val onResult = result ?: return
        mm.openDevice(target, { dev ->
            val p = dev?.runCatching { openOutputPort(0) }?.getOrNull()
            if (dev != null && p != null) {
                p.connect(receiver)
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
        wanted = false
        result = null
        port?.runCatching { disconnect(receiver) }
        port?.runCatching { close() }
        device?.runCatching { close() }
        port = null
        device = null
        info = null
        connected = false
        // Whatever was still sounding from this parser releases now — pedal or not.
        parser.releaseAll()
        if (registered) {
            manager?.unregisterDeviceCallback(callback)
            registered = false
        }
    }
}
