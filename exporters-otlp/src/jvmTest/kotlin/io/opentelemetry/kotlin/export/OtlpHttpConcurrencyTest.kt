package io.opentelemetry.kotlin.export

import com.sun.net.httpserver.HttpServer
import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.init.ExportConfigDsl
import io.opentelemetry.kotlin.ioDispatcher
import io.opentelemetry.kotlin.logging.data.FakeLogRecordData
import io.opentelemetry.kotlin.logging.export.otlpHttpLogRecordExporter
import io.opentelemetry.kotlin.tracing.data.FakeSpanData
import io.opentelemetry.kotlin.tracing.export.otlpHttpSpanExporter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

internal class OtlpHttpConcurrencyTest {

    @Test
    fun `configured concurrency exceeds both OkHttp defaults while responses are held`() = runBlocking {
        assertConcurrency(limit = 10)
        assertConcurrency(limit = 65)
    }

    @Test
    fun `TLS configured engine allows ten concurrent requests`() = runBlocking {
        assertConcurrency(limit = 10, configureTls = true)
    }

    @Test
    fun `blocked trace requests do not prevent a log request`() = runBlocking {
        HeldResponseServer().use { server ->
            val spans = config.otlpHttpSpanExporter {
                endpoint = server.endpoint
                timeoutMs = REQUEST_TIMEOUT_MS
            }
            val sharedClient = assertNotNull(HttpClientRegistry.peek(requestTimeoutMs = REQUEST_TIMEOUT_MS))
            try {
                val logs = config.otlpHttpLogRecordExporter {
                    endpoint = server.endpoint
                    timeoutMs = REQUEST_TIMEOUT_MS
                }
                try {
                    assertSame(
                        expected = sharedClient,
                        actual = HttpClientRegistry.peek(requestTimeoutMs = REQUEST_TIMEOUT_MS),
                    )
                    repeat(5) { spans.export(listOf(FakeSpanData())) }
                    repeat(5) { server.assertRequest("/v1/traces") }

                    logs.export(listOf(FakeLogRecordData()))

                    server.assertRequest("/v1/logs")
                } finally {
                    server.releaseResponses()
                    logs.shutdown()
                }
            } finally {
                server.releaseResponses()
                spans.shutdown()
            }
        }
    }

    private suspend fun assertConcurrency(limit: Int, configureTls: Boolean = false) {
        HeldResponseServer().use { server ->
            val spans = config.otlpHttpSpanExporter {
                endpoint = server.endpoint
                timeoutMs = REQUEST_TIMEOUT_MS
                maxConcurrentRequests = limit
                if (configureTls) {
                    // TLS settings also apply to this SDK-owned engine when sending plain HTTP.
                    val certificate = assertNotNull(javaClass.getResource("/tls/cert.pem"))
                    configureTls(certificate.toURI().path)
                }
            }
            try {
                repeat(limit + 1) {
                    assertEquals(OperationResultCode.Success, spans.export(listOf(FakeSpanData())))
                }
                repeat(limit) { server.assertRequest("/v1/traces") }
                assertNull(server.awaitRequest(200), "Exporter exceeded its worker limit")
            } finally {
                server.releaseResponses()
                spans.shutdown()
            }
        }
    }

    private val config = object : ExportConfigDsl {
        override val clock: Clock = FakeClock()
        override val sdkErrorHandler = NoopSdkErrorHandler
    }

    private class HeldResponseServer : AutoCloseable {
        private val requests = LinkedBlockingQueue<String>()
        private val responsesAllowed = CountDownLatch(1)
        private val executor = Executors.newCachedThreadPool()
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            this.executor = this@HeldResponseServer.executor
            createContext("/") { exchange ->
                try {
                    exchange.requestBody.use { it.readBytes() }
                    requests.add(exchange.requestURI.path)
                    responsesAllowed.await()
                    exchange.sendResponseHeaders(200, -1)
                } finally {
                    exchange.close()
                }
            }
            start()
        }

        val endpoint: String = "http://127.0.0.1:${server.address.port}"

        suspend fun awaitRequest(timeoutMs: Long): String? = runInterruptible(ioDispatcher) {
            requests.poll(timeoutMs, TimeUnit.MILLISECONDS)
        }

        suspend fun assertRequest(path: String) {
            assertEquals(path, awaitRequest(5_000), "Request did not reach the server")
        }

        fun releaseResponses() {
            responsesAllowed.countDown()
        }

        override fun close() {
            releaseResponses()
            server.stop(0)
            executor.shutdownNow()
        }
    }

    private companion object {
        const val REQUEST_TIMEOUT_MS = 30_000L
    }
}
