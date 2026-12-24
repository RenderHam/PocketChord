package com.renderham.pocketchord

import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Loopback measurement channel (docs/stability-plan.md §6). Android only lets
 * an app read its own logcat entries, so tools/perf_log.py cannot see our
 * PerfProbe lines through logdr — this socket serves them on 127.0.0.1 instead:
 * the backlog of recent lines on connect, then live lines as they are pushed.
 * Bound to loopback only; the app stays offline (no external traffic).
 *
 * Hardened after a field failure: a transient accept() error used to kill the
 * thread and leak the listener (queue fills → client connects time out). Now
 * the loop survives IOExceptions, the socket is closed on exit, and any push
 * restarts a dead server.
 */
object PerfProbeServer {
    const val PORT = 47821
    private const val MAX_BACKLOG = 500

    private val lock = Any()
    private val backlog = ArrayDeque<String>()
    private val clients = ArrayList<Socket>()
    private val started = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null

    fun ensureStarted() {
        if (!started.compareAndSet(false, true)) return
        Thread(
            {
                try {
                    synchronized(lock) {
                        runCatching { serverSocket?.close() }
                        serverSocket = null
                    }
                    val server = ServerSocket().apply {
                        reuseAddress = true
                        bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT))
                    }
                    synchronized(lock) { serverSocket = server }
                    while (!server.isClosed) {
                        try {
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
                        } catch (_: IOException) {
                            if (server.isClosed) break
                            Thread.sleep(100) // transient: back off instead of dying
                        }
                    }
                } catch (_: Throwable) {
                    // fall through to cleanup
                } finally {
                    started.set(false)
                    synchronized(lock) {
                        runCatching { serverSocket?.close() }
                        serverSocket = null
                    }
                }
            },
            "perf-probe-server",
        ).apply {
            isDaemon = true
            start()
        }
    }

    fun push(line: String) {
        if (!started.get()) ensureStarted() // self-heal a dead server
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
