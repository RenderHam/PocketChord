package com.renderham.pocketchord.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LoopStoreTest {
    private fun tempDir(): File =
        File(System.getProperty("java.io.tmpdir"), "pc-ls-${System.nanoTime()}").apply { mkdirs() }

    private fun session(): LoopSession = LoopSession(
        arrayOf(
            StoredLoop(
                bars = 2,
                recordedBpm = 96,
                gain = 0.5f,
                muted = true,
                left = FloatArray(64) { i -> i / 64f },
                right = FloatArray(64) { i -> -i / 64f },
            ),
            null,
            null,
            null,
            null,
            null,
        ),
    )

    @Test
    fun saveLoadRoundtrip() {
        val dir = tempDir()
        try {
            LoopStore.saveAsync(dir, session(), gen = 0, stillValid = { true })
            waitUntil("session written") { LoopStore.load(dir) != null }
            val back = LoopStore.load(dir)!!
            assertEquals(6, back.tracks.size)
            val t = back.tracks[0]!!
            assertEquals(2, t.bars)
            assertEquals(96, t.recordedBpm)
            assertEquals(0.5f, t.gain, 0f)
            assertTrue(t.muted)
            assertArrayEquals(session().tracks[0]!!.left, t.left, 0f)
            assertArrayEquals(session().tracks[0]!!.right, t.right, 0f)
            assertNull(back.tracks[1])
        } finally {
            LoopStore.delete(dir)
            dir.delete()
        }
    }

    @Test
    fun emptySessionDeletesTheFile() {
        val dir = tempDir()
        try {
            LoopStore.saveAsync(dir, session(), gen = 0, stillValid = { true })
            waitUntil("session written") { LoopStore.load(dir) != null }
            val empty = LoopSession(Array(Looper.TRACKS) { null })
            LoopStore.saveAsync(dir, empty, gen = 0, stillValid = { true })
            waitUntil("session deleted") { LoopStore.load(dir) == null }
        } finally {
            LoopStore.delete(dir)
            dir.delete()
        }
    }

    @Test
    fun staleGenerationSkipsTheWrite() {
        val dir = tempDir()
        try {
            LoopStore.saveAsync(dir, session(), gen = 1, stillValid = { false })
            waitUntil("stale write skipped") { LoopStore.load(dir) == null }
        } finally {
            dir.delete()
        }
    }

    @Test
    fun corruptFileReturnsNull() {
        val dir = tempDir()
        try {
            File(dir, LoopStore.FILE_NAME).writeBytes(byteArrayOf(1, 2, 3, 4, 5))
            assertNull(LoopStore.load(dir))
        } finally {
            dir.delete()
        }
    }

    @Test
    fun missingFileReturnsNull() {
        val dir = tempDir()
        try {
            assertNull(LoopStore.load(dir))
        } finally {
            dir.delete()
        }
    }

    /** The store writes on its own thread — poll until [check] holds. */
    private fun waitUntil(what: String, timeoutMs: Long = 2_000, check: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end && !check()) Thread.sleep(20)
        if (!check()) throw AssertionError("$what not met within ${timeoutMs}ms")
    }
}
