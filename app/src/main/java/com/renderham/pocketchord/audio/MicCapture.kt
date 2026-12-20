package com.renderham.pocketchord.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.concurrent.thread

/**
 * Mono mic capture on a background thread. One consumer at a time:
 * the vocoder analyzes each window, the sampler accumulates them.
 */
class MicCapture(private val sampleRate: Int = 44_100) {
    @Volatile
    var running: Boolean = false
        private set

    private var reader: Thread? = null

    /** Start capturing; [onWindow] runs on the reader thread per [WINDOW] samples. */
    fun start(onWindow: (FloatArray, Int) -> Unit): Boolean {
        if (running) return true
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return false
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                (minBuf * 2).coerceAtLeast(WINDOW * 2),
            )
        } catch (e: SecurityException) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }
        running = true
        rec.startRecording()
        reader = thread(name = "pocket-chord-mic") {
            val shorts = ShortArray(WINDOW)
            val floats = FloatArray(WINDOW)
            while (running) {
                val read = rec.read(shorts, 0, shorts.size)
                if (read <= 0) {
                    Thread.sleep(5)
                    continue
                }
                for (i in 0 until read) floats[i] = shorts[i] / 32768f
                if (read < floats.size) for (i in read until floats.size) floats[i] = 0f
                onWindow(floats, read)
            }
            rec.stop()
            rec.release()
        }
        return true
    }

    fun stop() {
        if (!running) return
        running = false
        reader?.join(500)
        reader = null
    }

    companion object {
        const val WINDOW = 1024
    }
}
