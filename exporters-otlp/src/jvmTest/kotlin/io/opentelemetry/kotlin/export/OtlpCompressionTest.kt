package io.opentelemetry.kotlin.export

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.util.ContentEncoder
import io.ktor.util.GZipEncoder
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writer
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.tracing.data.FakeSpanData
import io.opentelemetry.kotlin.tracing.export.toProtobufByteArray
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class OtlpCompressionTest {
    @Test
    fun testStreamingResponsesStopAtDecompressedLimit() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val chunkSize = 8192
        for (gzip in listOf(false, true)) {
            var bytesRead = 0L
            fun countReads(source: ByteReadChannel, context: CoroutineContext): ByteReadChannel =
                CoroutineScope(context).writer {
                    val buffer = ByteArray(chunkSize)
                    while (true) {
                        val count = source.readAvailable(buffer)
                        if (count == -1) {
                            break
                        }
                        bytesRead += count
                        channel.writeFully(buffer, 0, count)
                        channel.flush()
                        yield()
                    }
                }.channel

            val engine = testMockEngine(dispatcher) {
                val context = respond(ByteReadChannel.Empty).callContext + dispatcher
                val source = CoroutineScope(context).writer {
                    val chunk = ByteArray(chunkSize)
                    repeat(4096) { channel.writeFully(chunk) } // 32 MiB, generated incrementally.
                }.channel
                val body = if (gzip) {
                    GZipEncoder.encode(source, context)
                } else {
                    countReads(source, context)
                }
                val headers = Headers.build {
                    if (gzip) {
                        append(HttpHeaders.ContentEncoding, "gzip")
                    }
                }
                respond(body, headers = headers)
            }
            val httpClient = createDefaultHttpClient(10_000, engine).use {
                it.config {
                    install(ContentEncoding) {
                        customEncoder(object : ContentEncoder by GZipEncoder {
                            override fun decode(
                                source: ByteReadChannel,
                                coroutineContext: CoroutineContext,
                            ): ByteReadChannel {
                                val context = coroutineContext + dispatcher
                                return countReads(GZipEncoder.decode(source, context), context)
                            }
                        })
                    }
                }
            }
            try {
                val response = KtorOtlpHttpTransport(httpClient, OtlpHttpCompression.NONE).send(
                    OtlpHttpRequest("http://localhost/v1/traces", "application/x-protobuf", emptyMap(), ByteArray(0))
                )
                assertEquals(MAX_RESPONSE_BODY_BYTES + 1, response.body.size.toLong())
                assertTrue(bytesRead in (MAX_RESPONSE_BODY_BYTES + 1)..(MAX_RESPONSE_BODY_BYTES + 8 * chunkSize), "$bytesRead bytes read")
                assertTrue(engine.responseHistory.single().callContext[Job]!!.isCompleted)
            } finally {
                httpClient.close()
                engine.close()
            }
        }
    }

    @Test
    fun testExportersSharingClientRespectCompressionChoice() = runBlocking {
        val spans = listOf(FakeSpanData())
        val captured = Channel<Pair<String?, ByteArray>>(Channel.UNLIMITED)
        val engine = MockEngine { request ->
            captured.send(request.body.headers[HttpHeaders.ContentEncoding] to request.body.toByteArray())
            respond(content = "", status = HttpStatusCode.OK)
        }
        val httpClient = createDefaultHttpClient(requestTimeoutMs = 5_000, engine = engine)
        try {
            for (choice in OtlpHttpCompression.entries) {
                val client = createOtlpHttpClient(NoopSdkErrorHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
                    this.httpClient = httpClient
                    compression = choice
                }
                try {
                    assertIs<OtlpResponse.Success>(client.exportTraces(spans))
                    val (encoding, body) = captured.receive()
                    val decoded = if (choice == OtlpHttpCompression.NONE) {
                        assertNull(encoding)
                        body
                    } else {
                        assertEquals("gzip", encoding)
                        GZIPInputStream(ByteArrayInputStream(body)).use { it.readBytes() }
                    }
                    assertContentEquals(spans.toProtobufByteArray(), decoded)
                } finally {
                    client.release()
                }
            }
        } finally {
            captured.close()
            httpClient.close()
            engine.close()
        }
    }

    @Test
    fun testRequestContainsRealGzipData() = runBlocking {
        val spans = listOf(FakeSpanData())
        val captured = CompletableDeferred<Pair<String?, ByteArray>>()
        val engine = MockEngine { request ->
            captured.complete(request.body.headers[HttpHeaders.ContentEncoding] to request.body.toByteArray())
            respond(content = "", status = HttpStatusCode.OK)
        }
        val httpClient = createDefaultHttpClient(requestTimeoutMs = 5_000, engine = engine)
        try {
            val client = OtlpClient("http://localhost", KtorOtlpHttpTransport(httpClient), NoopSdkErrorHandler)
            assertIs<OtlpResponse.Success>(client.exportTraces(spans))
            val (encoding, body) = captured.await()
            assertEquals("gzip", encoding)
            val decoded = GZIPInputStream(ByteArrayInputStream(body)).use { it.readBytes() }
            assertContentEquals(spans.toProtobufByteArray(), decoded)
        } finally {
            httpClient.close()
            engine.close()
        }
    }
}
