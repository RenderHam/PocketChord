package com.renderham.pocketchord.audio

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

/**
 * S0 measurement probe (docs/stability-plan.md): finger-down → AudioTrack
 * handoff latency. The UI stamps [noteTouched] on pad press; the render loop
 * stamps [onBlockHandedOff] each block. Aggregates are drained by the engine's
 * reporter thread and logged under the `PerfProbe` tag (tools/perf_log.py).
 */
class PerfProbe {
    private val touchNanos = AtomicLong(0)
    private val samples = ConcurrentLinkedQueue<Long>()

    /** UI thread: a pad went down. */
    fun noteTouched() {
        touchNanos.set(System.nanoTime())
    }

    /** Audio thread: a rendered block was handed to AudioTrack. */
    fun onBlockHandedOff(nowNanos: Long) {
        val touched = touchNanos.getAndSet(0)
        if (touched != 0L) samples.add(nowNanos - touched)
    }

    /** Drain latency samples since the last call, in milliseconds. */
    fun drainLatencyMs(): List<Double> {
        val out = ArrayList<Double>()
        while (true) {
            val ns = samples.poll() ?: break
            out.add(ns / 1_000_000.0)
        }
        return out
    }
}
