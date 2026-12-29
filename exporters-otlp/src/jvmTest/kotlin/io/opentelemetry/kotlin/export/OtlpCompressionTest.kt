package io.opentelemetry.kotlin.export

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.tracing.data.FakeSpanData
import io.opentelemetry.kotlin.tracing.export.toProtobufByteArray
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

internal class OtlpCompressionTest {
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
