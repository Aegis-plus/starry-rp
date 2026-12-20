package com.aegisplus.starry.core.llm

import java.io.Closeable
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Minimal HTTP server for cancellation tests: the first connection gets [firstChunk] of an SSE body
 * and is then held open until the client disconnects; later connections get `200 {}`.
 * Records each request line ("POST /path") and whether the streaming client hung up.
 */
class HangingSseServer(private val firstChunk: String) : Closeable {
    private val server = ServerSocket(0)
    val requests = LinkedBlockingQueue<String>()
    val clientHungUp = LinkedBlockingQueue<Boolean>()
    val base: String get() = "http://127.0.0.1:${server.localPort}"

    init {
        thread(isDaemon = true) {
            var first = true
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                val streaming = first
                first = false
                thread(isDaemon = true) { handle(socket, streaming) }
            }
        }
    }

    private fun handle(socket: Socket, streaming: Boolean) = socket.use { s ->
        val input = s.getInputStream().bufferedReader()
        val requestLine = input.readLine() ?: return
        var contentLength = 0
        while (true) {
            val header = input.readLine() ?: break
            if (header.isEmpty()) break
            if (header.startsWith("Content-Length:", ignoreCase = true)) contentLength = header.substringAfter(':').trim().toInt()
        }
        repeat(contentLength) { input.read() }
        requests.put(requestLine.substringBeforeLast(" "))
        val out = s.getOutputStream()
        if (!streaming) {
            out.write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}".toByteArray())
            out.flush()
            return
        }
        out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(firstChunk.toByteArray())
        out.flush()
        // Hold the stream open; the client cancelling closes the socket and read() returns -1.
        s.soTimeout = 10_000
        val hungUp = runCatching { s.getInputStream().read() == -1 }.getOrDefault(true)
        clientHungUp.put(hungUp)
    }

    fun nextRequest(): String? = requests.poll(5, TimeUnit.SECONDS)

    override fun close() = server.close()
}
