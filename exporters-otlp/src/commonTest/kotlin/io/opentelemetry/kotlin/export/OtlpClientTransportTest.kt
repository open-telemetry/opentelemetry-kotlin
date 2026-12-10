package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.tracing.data.FakeSpanData
import io.opentelemetry.kotlin.tracing.export.toProtobufByteArray
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies [OtlpClient] against a fake [OtlpHttpTransport], independent of any HTTP library.
 */
internal class OtlpClientTransportTest {

    private lateinit var errorHandler: FakeSdkErrorHandler
    private lateinit var transport: FakeOtlpHttpTransport

    @BeforeTest
    fun setUp() {
        errorHandler = FakeSdkErrorHandler()
        transport = FakeOtlpHttpTransport()
    }

    @Test
    fun testRequestBuiltWithoutHttpLibrary() = runTest {
        val spans = listOf(FakeSpanData())
        val client = OtlpClient(
            baseUrl = "http://localhost:4318",
            transport = transport,
            sdkErrorHandler = errorHandler,
            headers = { mapOf("x-api-key" to "secret") },
        )

        assertEquals(OtlpResponse.Success, client.exportTraces(spans))

        val request = transport.requests.single()
        assertEquals("http://localhost:4318/v1/traces", request.url)
        assertEquals("application/x-protobuf", request.contentType)
        assertEquals(
            mapOf("User-Agent" to "OTel-OTLP-Exporter-Kotlin/${BuildKonfig.VERSION}", "x-api-key" to "secret"),
            request.headers,
        )
        assertContentEquals(spans.toProtobufByteArray(), request.body)
        assertEquals(MAX_RESPONSE_BODY_BYTES, request.maxResponseBodyBytes)
    }

    @Test
    fun testUserHeadersOverrideDefaultsIgnoringCase() = runTest {
        val client = OtlpClient(
            baseUrl = "http://localhost:4318",
            transport = transport,
            sdkErrorHandler = errorHandler,
            headers = {
                mapOf(
                    "user-agent" to "custom-agent",
                    "content-type" to "application/custom",
                    "X-Token" to "first",
                    "x-token" to "second",
                )
            },
        )

        client.exportTraces(listOf(FakeSpanData()))

        val request = transport.requests.single()
        assertEquals("application/custom", request.contentType)
        assertEquals(mapOf("user-agent" to "custom-agent", "x-token" to "second"), request.headers)
    }

    @Test
    fun testSignalEndpointPassedToTransportAsIs() = runTest {
        val client = OtlpClient("http://localhost:4318", transport, errorHandler, signalEndpoint = "http://host")
        client.exportTraces(listOf(FakeSpanData()))
        assertEquals("http://host", transport.requests.single().url)
    }

    @Test
    fun testTransportResponseIsClassified() = runTest {
        transport.response = OtlpHttpResponse(statusCode = 503, retryAfterMs = 2000, body = ByteArray(0))
        val client = OtlpClient("http://localhost:4318", transport, errorHandler)

        val response = assertIs<OtlpResponse.RetryableError>(client.exportTraces(listOf(FakeSpanData())))
        assertEquals(503, response.statusCode)
        assertEquals(2000, response.retryAfterMs)
    }

    @Test
    fun testTransportFailureReturnsUnknown() = runTest {
        transport.sendError = IllegalStateException("network unreachable")
        val client = OtlpClient("http://localhost:4318", transport, errorHandler)

        assertEquals(OtlpResponse.Unknown, client.exportTraces(listOf(FakeSpanData())))
        assertTrue(errorHandler.hasErrors())
    }

    @Test
    fun testCancellationPropagatesThroughTransport() = runTest {
        transport.suspendForever = true
        val client = OtlpClient("http://localhost:4318", transport, errorHandler)
        var response: OtlpResponse? = null

        val job = launch { response = client.exportTraces(listOf(FakeSpanData())) }
        yield()
        job.cancelAndJoin()

        assertEquals(1, transport.requests.size)
        assertTrue(job.isCancelled)
        assertNull(response)
        assertFalse(errorHandler.hasErrors())
    }

    @Test
    fun testReleaseDelegatesToTransport() {
        val client = OtlpClient("http://localhost:4318", transport, errorHandler)
        client.release()
        assertEquals(1, transport.releaseCount)
    }

    @Test
    fun testReleaseFailureIsReported() {
        transport.releaseError = IllegalStateException("close failed")
        val client = OtlpClient("http://localhost:4318", transport, errorHandler)

        client.release()

        assertEquals(1, errorHandler.sdkCodeErrors.size)
    }

    private class FakeOtlpHttpTransport : OtlpHttpTransport {
        val requests = mutableListOf<OtlpHttpRequest>()
        var response = OtlpHttpResponse(statusCode = 200, retryAfterMs = null, body = ByteArray(0))
        var sendError: Throwable? = null
        var suspendForever = false
        var releaseError: Throwable? = null
        var releaseCount = 0

        override suspend fun send(request: OtlpHttpRequest): OtlpHttpResponse {
            requests += request
            sendError?.let { throw it }
            if (suspendForever) {
                awaitCancellation()
            }
            return response
        }

        override fun release() {
            releaseCount++
            releaseError?.let { throw it }
        }
    }
}
