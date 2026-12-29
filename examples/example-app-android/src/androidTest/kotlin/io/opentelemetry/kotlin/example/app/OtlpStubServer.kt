package io.opentelemetry.kotlin.example.app

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.GZIPInputStream
import kotlin.concurrent.thread

/**
 * A minimal HTTP/1.1 server that records requests and answers each with an empty 200.
 *
 * It uses only the JDK on purpose. The test runs in the app's process and AGP leaves libraries the
 * app already contains out of the test APK, so a server built on OkHttp would need keep rules that
 * stop R8 shrinking the OkHttp the SDK exports with.
 */
internal class OtlpStubServer : AutoCloseable {

    /**
     * A received request. Header names are lower-cased, and chunked or gzip bodies are decoded.
     */
    class Request(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray)

    private val socket = ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"))
    private val received = CopyOnWriteArrayList<Request>()
    private val failures = CopyOnWriteArrayList<String>()

    @Volatile
    private var closed = false

    val url: String = "http://127.0.0.1:${socket.localPort}"

    val requests: List<Request> get() = received.toList()

    /**
     * Errors from serving requests. Exceptions on these threads would otherwise kill the process
     * the test runs in, so they are recorded for the test to report.
     */
    val errors: List<String> get() = failures.toList()

    init {
        thread(name = "otlp-stub-server", isDaemon = true) {
            while (!closed) {
                val client = try {
                    socket.accept()
                } catch (e: IOException) {
                    if (!closed) failures += "accept failed: $e"
                    break
                }
                thread(name = "otlp-stub-connection", isDaemon = true) {
                    try {
                        client.use(::serve)
                    } catch (e: IOException) {
                        if (!closed) failures += "serving request failed: $e"
                    } catch (e: RuntimeException) {
                        failures += "parsing request failed: $e"
                    }
                }
            }
        }
    }

    override fun close() {
        closed = true
        socket.close()
    }

    private fun serve(client: Socket) {
        val input = DataInputStream(BufferedInputStream(client.getInputStream()))
        val output = client.getOutputStream()
        while (true) {
            val request = readRequest(input) ?: return
            received += request
            output.write(RESPONSE)
            output.flush()
        }
    }

    private fun readRequest(input: DataInputStream): Request? {
        val requestLine = input.readCrlfLine()?.takeIf { it.isNotEmpty() } ?: return null
        val (method, path) = requestLine.split(" ")
        val headers = buildMap {
            while (true) {
                val line = checkNotNull(input.readCrlfLine()) { "Connection closed mid-headers" }
                if (line.isEmpty()) {
                    break
                }
                val name = line.substringBefore(':').trim().lowercase()
                put(name, line.substringAfter(':').trim())
            }
        }
        val raw = when {
            headers["transfer-encoding"].equals("chunked", ignoreCase = true) -> input.readChunked()
            else -> input.readExactly(headers["content-length"]?.toInt() ?: 0)
        }
        val body = when {
            headers["content-encoding"].equals("gzip", ignoreCase = true) ->
                GZIPInputStream(raw.inputStream()).use { it.readBytes() }
            else -> raw
        }
        return Request(method, path, headers, body)
    }

    private fun DataInputStream.readChunked(): ByteArray {
        val body = ByteArrayOutputStream()
        while (true) {
            val size = checkNotNull(readCrlfLine()).substringBefore(';').trim().toInt(16)
            if (size == 0) {
                while (checkNotNull(readCrlfLine()).isNotEmpty()) {
                    // skip trailers
                }
                return body.toByteArray()
            }
            body.write(readExactly(size))
            readCrlfLine() // CRLF after each chunk
        }
    }

    // throws EOFException if the connection closes mid-body
    private fun DataInputStream.readExactly(count: Int): ByteArray = ByteArray(count).also(::readFully)

    /** Reads a CRLF-terminated line, or returns null at end of stream. */
    private fun InputStream.readCrlfLine(): String? {
        val line = ByteArrayOutputStream()
        while (true) {
            when (val byte = read()) {
                -1 -> return if (line.size() == 0) null else line.toString(Charsets.ISO_8859_1.name())
                '\n'.code -> return line.toString(Charsets.ISO_8859_1.name()).removeSuffix("\r")
                else -> line.write(byte)
            }
        }
    }

    private companion object {
        val RESPONSE = "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
    }
}
