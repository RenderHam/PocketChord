package com.renderham.pocketchord.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.concurrent.thread

/**
 * Microphone capture + pitch detection on a background thread.
 * UI polls [frequency] (Hz; 0 = silence or no confident note).
 */
class TunerInput(private val sampleRate: Int = 44_100) {
    @Volatile
    var frequency: Float = 0f
        private set

    @Volatile
    var running: Boolean = false
        private set

    private var reader: Thread? = null
    private var record: AudioRecord? = null

    fun start() {
        if (running) return
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                (minBuf * 2).coerceAtLeast(WINDOW * 2),
            )
        } catch (e: SecurityException) {
            return
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return
        }
        record = rec
        running = true
        rec.startRecording()
        reader = thread(name = "pocket-chord-tuner") {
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
                frequency = PitchDetector.detect(floats, sampleRate)
            }
            frequency = 0f
            rec.stop()
            rec.release()
        }
    }

    fun stop() {
        if (!running) return
        running = false
        reader?.join(500)
        reader = null
        record = null
        frequency = 0f
    }

    companion object {
        const val WINDOW = 4096
    }
}
