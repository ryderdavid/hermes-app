package com.ryderdavid.hermes.data.gemini

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetAddress
import java.net.ServerSocket

/**
 * Catches one browser redirect to `http://127.0.0.1:<port>/…` on this phone.
 *
 * Google's sign-in for the AI Ultra plan ends by sending the browser to a loopback address.
 * On the gateway's own computer the gateway is listening there; on the phone nothing is, so
 * the app listens for that one request, tells the browser to come back, and returns the full
 * address for the gateway to finish with. Only the request line is read; nothing is stored.
 */
object LoopbackCatcher {
    private const val PAGE = "<!doctype html><meta name=viewport content=\"width=device-width\">" +
        "<title>Hermes</title><body style=\"font:18px system-ui;margin:15vh 8vw\">" +
        "<h2>Signed in</h2><p>You can go back to Hermes now.</p></body>"

    /** The address the browser was sent to, or null when nothing arrived within [timeoutMs] or the port is taken. */
    suspend fun await(port: Int, timeoutMs: Long = 600_000): String? = withContext(Dispatchers.IO) {
        if (port !in 1024..65535) return@withContext null
        val server = runCatching { ServerSocket(port, 4, InetAddress.getByName("127.0.0.1")) }.getOrNull() ?: return@withContext null
        try {
            withTimeoutOrNull(timeoutMs) {
                var caught: String? = null
                while (caught == null) {
                    val socket = runInterruptible { server.accept() }
                    socket.use { s ->
                        s.soTimeout = 5_000
                        val line = runCatching { s.getInputStream().bufferedReader().readLine() }.getOrNull().orEmpty()
                        caught = callbackFromRequestLine(line, port)
                        val body = (if (caught != null) PAGE else "").toByteArray()
                        val head = "HTTP/1.1 ${if (caught != null) "200 OK" else "404 Not Found"}\r\nContent-Type: text/html; charset=utf-8\r\n" +
                            "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                        runCatching { s.getOutputStream().apply { write(head.toByteArray()); write(body); flush() } }
                    }
                }
                caught
            }
        } finally {
            runCatching { server.close() }
        }
    }
}

/** `GET /cb?code=…&state=… HTTP/1.1` → the full loopback address; null for anything without a code or an error. */
internal fun callbackFromRequestLine(line: String, port: Int): String? {
    val parts = line.trim().split(' ')
    if (parts.size < 2 || parts[0] != "GET") return null
    val target = parts[1]
    if (!target.startsWith("/") || ("code=" !in target && "error=" !in target)) return null
    return "http://127.0.0.1:$port$target"
}
