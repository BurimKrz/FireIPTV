package com.fireiptv.feature.settings.phone

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder

/** A request from the phone page. Header names are lower case. */
data class HttpRequest(
    val method: String,
    val path: String,
    val query: Map<String, String>,
    val headers: Map<String, String>,
    val body: String,
)

class HttpResponse(val status: Int, val contentType: String, val body: ByteArray)

/** A request the server refuses before the handler sees it, or one the handler turns down. */
class HttpError(val status: Int, message: String) : Exception(message)

/**
 * A small HTTP/1.1 server for the phone page, on the home network only while the phone screen is
 * open: one request per connection, bodies up to [MAX_BODY_BYTES]. The handler answers each
 * request; an [HttpError] it throws becomes that status with the message as text.
 */
class PhoneHttpServer(
    private val handle: suspend (HttpRequest) -> HttpResponse,
    private val onFailure: (String) -> Unit,
) {
    private var socket: ServerSocket? = null

    /**
     * Listens on every network address at [port] until [stop]; requests are served in [scope].
     * Throws an IOException if the port is taken. Binding doesn't touch the network, so it may run
     * on the main thread, and a [stop] right after can't miss the socket.
     */
    fun start(scope: CoroutineScope, port: Int) {
        check(socket == null) { "The phone server is already running" }
        val server = ServerSocket().apply {
            // A restart right after a stop must not wait for the old port to free up.
            reuseAddress = true
            bind(InetSocketAddress(port))
        }
        socket = server
        scope.launch(Dispatchers.IO) {
            while (!server.isClosed) {
                val client = try {
                    server.accept()
                } catch (e: IOException) {
                    // stop() closed the socket; anything else ends the server too, and says why.
                    if (!server.isClosed) onFailure("Phone server stopped: ${e.message ?: e.javaClass.simpleName}")
                    break
                }
                launch { client.use { serve(it) } }
            }
        }
    }

    fun stop() {
        socket?.close()
        socket = null
    }

    private suspend fun serve(client: Socket) {
        client.soTimeout = READ_TIMEOUT_MS
        val response = try {
            // Browsers open spare connections ahead of time and may close them unused.
            val request = readRequest(BufferedInputStream(client.getInputStream())) ?: return
            handle(request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpError) {
            text(e.status, e.message.orEmpty())
        } catch (e: IOException) {
            // The phone went away or sent half a request: nobody is left to answer.
            onFailure("Phone request could not be read: ${e.message ?: e.javaClass.simpleName}")
            return
        } catch (e: Exception) {
            onFailure("Phone request failed: ${e.message ?: e.javaClass.simpleName}")
            text(500, "The TV couldn't do that: ${e.message ?: e.javaClass.simpleName}")
        }
        try {
            write(client, response)
        } catch (e: IOException) {
            onFailure("Phone answer could not be sent: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** The request, or null when the connection closed or stayed silent without starting one. */
    private fun readRequest(input: InputStream): HttpRequest? {
        val requestLine = try {
            readLine(input)
        } catch (e: SocketTimeoutException) {
            null
        } ?: return null
        val parts = requestLine.split(' ')
        if (parts.size != 3) throw HttpError(400, "Bad request line")
        val (method, target) = parts
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: throw IOException("connection closed in the headers")
            if (line.isEmpty()) break
            if (headers.size >= MAX_HEADERS) throw HttpError(431, "Too many headers")
            val colon = line.indexOf(':')
            if (colon <= 0) throw HttpError(400, "Bad header line")
            headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        val length = headers["content-length"]?.let { it.toIntOrNull() ?: throw HttpError(400, "Bad Content-Length") } ?: 0
        if (length !in 0..MAX_BODY_BYTES) throw HttpError(413, "Request body over $MAX_BODY_BYTES bytes")
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) throw IOException("connection closed after $read of $length body bytes")
            read += n
        }
        val (path, query) = target.split('?', limit = 2).let { it[0] to it.getOrNull(1) }
        return HttpRequest(method, path, parseQuery(query), headers, String(body, Charsets.UTF_8))
    }

    /** One CRLF-ended line as ISO-8859-1, or null at the end of the stream before any byte. */
    private fun readLine(input: InputStream): String? {
        val line = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (line.size() == 0) null else throw IOException("connection closed mid-line")
            if (b == '\n'.code) break
            if (b != '\r'.code) line.write(b)
            if (line.size() > MAX_LINE_BYTES) throw HttpError(431, "Header line too long")
        }
        return line.toString(Charsets.ISO_8859_1.name())
    }

    private fun parseQuery(query: String?): Map<String, String> =
        query.orEmpty().split('&').filter { it.isNotEmpty() }.associate { pair ->
            val (name, value) = pair.split('=', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            try {
                URLDecoder.decode(name, Charsets.UTF_8.name()) to URLDecoder.decode(value, Charsets.UTF_8.name())
            } catch (e: IllegalArgumentException) {
                throw HttpError(400, "Bad query: ${e.message}")
            }
        }

    private fun write(client: Socket, response: HttpResponse) {
        val head = buildString {
            append("HTTP/1.1 ${response.status} ${reason(response.status)}\r\n")
            append("Content-Type: ${response.contentType}\r\n")
            append("Content-Length: ${response.body.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        client.getOutputStream().apply {
            write(head.toByteArray(Charsets.ISO_8859_1))
            write(response.body)
            flush()
        }
    }

    private fun reason(status: Int): String = when (status) {
        200 -> "OK"
        400 -> "Bad Request"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        409 -> "Conflict"
        413 -> "Payload Too Large"
        431 -> "Request Header Fields Too Large"
        else -> "Internal Server Error"
    }

    companion object {
        const val MAX_BODY_BYTES = 256 * 1024
        private const val MAX_HEADERS = 64
        private const val MAX_LINE_BYTES = 8 * 1024
        private const val READ_TIMEOUT_MS = 10_000

        fun text(status: Int, text: String) = HttpResponse(status, "text/plain; charset=utf-8", text.toByteArray(Charsets.UTF_8))
    }
}
