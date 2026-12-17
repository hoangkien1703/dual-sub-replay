package com.kienhoang.dualsubreplay.assistant

import okio.buffer
import okio.source
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/** The system browser returns to this device. No LAN binding, token in the response or persistent service. */
internal class ChatGptCallback : Closeable {
    private val listener = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = listener.localPort

    fun await(
        auth: ChatGptAuth,
        returnMessage: String,
        timeoutMillis: Long = 300_000L,
    ): ChatGptAuth.Grant {
        val until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
        while (!listener.isClosed && !Thread.currentThread().isInterrupted) {
            val remaining = TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime())
            if (remaining <= 0) throw SocketTimeoutException()
            listener.soTimeout = remaining.coerceAtMost(2_000L).toInt()
            val connection =
                try {
                    listener.accept()
                } catch (_: SocketTimeoutException) {
                    continue
                }
            connection.use { socket ->
                socket.soTimeout = listener.soTimeout
                val target = readTarget(socket)
                val grant =
                    try {
                        target?.let(auth::callback)
                    } catch (denied: ChatGptAuth.AuthorizationDenied) {
                        reply(socket, "200 OK", returnMessage)
                        throw denied
                    }
                if (grant != null) {
                    reply(socket, "200 OK", returnMessage)
                    return grant
                }
                reply(socket, "400 Bad Request", "")
            }
        }
        throw IOException()
    }

    private fun readTarget(socket: Socket): String? {
        val source = socket.source().buffer()
        // Bound the whole request even if a local process trickles individual bytes.
        source.timeout().deadline(socket.soTimeout.toLong(), TimeUnit.MILLISECONDS)
        return try {
            val parts = source.readUtf8LineStrict(16_384).split(' ')
            if (parts.size != 3 || parts[0] != "GET" || parts[2] != "HTTP/1.1") return null
            var validHost = false
            repeat(64) {
                val header = source.readUtf8LineStrict(8_192)
                if (header.isEmpty()) return parts[1].takeIf { validHost }
                if (header.startsWith("Host:", ignoreCase = true)) {
                    if (validHost || header.substringAfter(':').trim() != "127.0.0.1:$port") return null
                    validHost = true
                }
            }
            null
        } catch (_: IOException) {
            null
        }
    }

    private fun reply(
        socket: Socket,
        status: String,
        message: String,
    ) {
        val escaped = message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val body =
            "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>" +
                "<title>DualSub Replay</title><h2>DualSub Replay</h2><p>$escaped</p>"
        val header =
            "HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\n" +
                "Content-Security-Policy: default-src 'none'; frame-ancestors 'none'; base-uri 'none'\r\n" +
                "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n"
        try {
            socket.getOutputStream().write((header + body).toByteArray())
        } catch (_: IOException) {
            // Closing the browser after redirect must not lose a valid authorization.
        }
    }

    override fun close() = listener.close()
}
