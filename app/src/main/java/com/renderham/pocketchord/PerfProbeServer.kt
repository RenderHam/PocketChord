package com.renderham.pocketchord

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Loopback measurement channel (docs/stability-plan.md §6). Android only lets
 * an app read its own logcat entries, so tools/perf_log.py cannot see our
 * PerfProbe lines through logdr — this socket serves them on 127.0.0.1 instead:
 * the backlog of recent lines on connect, then live lines as they are pushed.
 * Bound to loopback only; the app stays offline (no external traffic).
 */
object PerfProbeServer {
    const val PORT = 47821
    private const val MAX_BACKLOG = 500

    private val lock = Any()
    private val backlog = ArrayDeque<String>()
    private val clients = ArrayList<Socket>()
    private val started = AtomicBoolean(false)

    fun ensureStarted() {
        if (!started.compareAndSet(false, true)) return
        Thread(
            {
                try {
                    val server = ServerSocket(PORT, 8, InetAddress.getByName("127.0.0.1"))
                    while (true) {
                        val client = server.accept()
                        synchronized(lock) {
                            try {
                                val out = client.getOutputStream()
                                backlog.forEach { out.write((it + "\n").toByteArray(Charsets.UTF_8)) }
                                out.flush()
                                clients.add(client)
                            } catch (_: Exception) {
                                runCatching { client.close() }
                            }
                        }
                    }
                } catch (_: Throwable) {
                    started.set(false)
                }
            },
            "perf-probe-server",
        ).apply {
            isDaemon = true
            start()
        }
    }

    fun push(line: String) {
        synchronized(lock) {
            backlog.addLast(line)
            while (backlog.size > MAX_BACKLOG) backlog.removeFirst()
            val dead = ArrayList<Socket>()
            for (sock in clients) {
                try {
                    val out = sock.getOutputStream()
                    out.write((line + "\n").toByteArray(Charsets.UTF_8))
                    out.flush()
                } catch (_: Exception) {
                    dead.add(sock)
                    runCatching { sock.close() }
                }
            }
            clients.removeAll(dead)
        }
    }
}
