package com.renderham.pocketchord.audio

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.Executors

/** One persisted loop take (stereo, whole-bar length). */
data class StoredLoop(
    val bars: Int,
    val recordedBpm: Int,
    val gain: Float,
    val muted: Boolean,
    val left: FloatArray,
    val right: FloatArray,
) {
    override fun equals(other: Any?): Boolean = this === other ||
        (other is StoredLoop && bars == other.bars && recordedBpm == other.recordedBpm &&
            gain == other.gain && muted == other.muted &&
            left.contentEquals(other.left) && right.contentEquals(other.right))

    override fun hashCode(): Int =
        (((bars * 31 + recordedBpm) * 31 + gain.hashCode()) * 31 + muted.hashCode())
            .let { it * 31 + left.contentHashCode() } * 31 + right.contentHashCode()
}

/** Full looper session: one slot per track (null = empty). */
class LoopSession(val tracks: Array<StoredLoop?>) {
    fun isEmpty(): Boolean = tracks.all { it == null }
}

/**
 * Persists the looper session as one file (magic + versioned header).
 * Writes run on a single background thread via temp-file + rename so a
 * crash mid-write can never corrupt the previous good file; [saveAsync]
 * tasks holding a stale generation (factory reset) are skipped.
 */
object LoopStore {
    const val FILE_NAME = "loops.bin"
    private const val MAGIC = 0x5043_4C4B // "PCLK"
    private const val VERSION = 1

    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "loop-store").apply { isDaemon = true }
    }

    /**
     * Serializes writes against deletes: a save that passed its generation
     * check can still be in flight when [delete] runs (factory reset) — the
     * lock guarantees the delete always lands last, so a wipe can never be
     * resurrected by a pending write.
     */
    private val fileLock = Any()

    fun saveAsync(dir: File, session: LoopSession, gen: Int, stillValid: () -> Boolean) {
        io.execute {
            synchronized(fileLock) {
                if (!stillValid()) return@synchronized
                if (session.isEmpty()) {
                    File(dir, FILE_NAME).delete()
                } else {
                    runCatching { write(dir, session) }
                }
            }
        }
    }

    /** Synchronous delete (factory reset path). */
    fun delete(dir: File) {
        synchronized(fileLock) { File(dir, FILE_NAME).delete() }
    }

    /** Null when missing or corrupt — callers treat that as "no session". */
    fun load(dir: File): LoopSession? = runCatching {
        DataInputStream(FileInputStream(File(dir, FILE_NAME))).use { input ->
            if (input.readInt() != MAGIC) return@runCatching null
            if (input.readInt() != VERSION) return@runCatching null
            val count = input.readInt()
            if (count !in 1..Looper.TRACKS) return@runCatching null
            val tracks = arrayOfNulls<StoredLoop>(count)
            for (i in 0 until count) {
                if (input.readByte().toInt() == 0) continue
                val bars = input.readInt()
                val bpm = input.readInt()
                val gain = input.readFloat()
                val muted = input.readByte().toInt() != 0
                val n = input.readInt()
                if (n <= 0 || n > Looper.MAX_SAMPLES) return@runCatching null
                val left = FloatArray(n)
                for (j in 0 until n) left[j] = input.readFloat()
                val right = FloatArray(n)
                for (j in 0 until n) right[j] = input.readFloat()
                tracks[i] = StoredLoop(bars, bpm, gain, muted, left, right)
            }
            LoopSession(tracks)
        }
    }.getOrNull()

    private fun write(dir: File, session: LoopSession) {
        val tmp = File(dir, "$FILE_NAME.tmp")
        DataOutputStream(FileOutputStream(tmp)).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(VERSION)
            out.writeInt(session.tracks.size)
            for (t in session.tracks) {
                if (t == null) {
                    out.writeByte(0)
                } else {
                    out.writeByte(1)
                    out.writeInt(t.bars)
                    out.writeInt(t.recordedBpm)
                    out.writeFloat(t.gain)
                    out.writeByte(if (t.muted) 1 else 0)
                    out.writeInt(t.left.size)
                    for (v in t.left) out.writeFloat(v)
                    for (v in t.right) out.writeFloat(v)
                }
            }
        }
        val target = File(dir, FILE_NAME)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) tmp.delete()
    }
}
