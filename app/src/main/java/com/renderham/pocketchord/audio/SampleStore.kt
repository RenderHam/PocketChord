package com.renderham.pocketchord.audio

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.abs

/** Persist the latest mic take (raw floats + detected f0) in app storage. */
object SampleStore {
    const val FILE_NAME = "mic_sample.bin"
    private const val MAX_SECONDS = 1.0f
    private const val MIN_SECONDS = 0.12f
    private const val SILENCE = 0.01f
    private const val MAX_SAMPLES = 2_000_000
    const val PEAK = 0.85f

    /**
     * Trim leading/trailing silence, cap at 1 s from the sound's start
     * (manual: "keeps about the first second"), peak-normalize.
     * Returns an empty array when nothing usable remains.
     */
    fun trim(raw: FloatArray, sampleRate: Int): FloatArray {
        var start = 0
        while (start < raw.size && abs(raw[start]) < SILENCE) start++
        var end = raw.size
        while (end > start && abs(raw[end - 1]) < SILENCE) end--
        if (end - start < (MIN_SECONDS * sampleRate).toInt()) return FloatArray(0)
        val cap = (MAX_SECONDS * sampleRate).toInt()
        val out = raw.copyOfRange(start, minOf(end, start + cap))
        var peak = 0f
        for (v in out) {
            val a = abs(v)
            if (a > peak) peak = a
        }
        if (peak > 1e-4f) {
            val g = PEAK / peak
            for (i in out.indices) out[i] *= g
        }
        return out
    }

    fun save(dir: File, data: FloatArray, f0: Float) {
        DataOutputStream(FileOutputStream(File(dir, FILE_NAME))).use { out ->
            out.writeFloat(f0)
            out.writeInt(data.size)
            for (v in data) out.writeFloat(v)
        }
    }

    fun load(dir: File): Pair<FloatArray, Float>? = runCatching {
        DataInputStream(FileInputStream(File(dir, FILE_NAME))).use { input ->
            val f0 = input.readFloat()
            val n = input.readInt()
            if (n <= 0 || n > MAX_SAMPLES) return@runCatching null
            val data = FloatArray(n)
            for (i in 0 until n) data[i] = input.readFloat()
            data to f0
        }
    }.getOrNull()

    fun delete(dir: File) {
        File(dir, FILE_NAME).delete()
    }
}
