package io.opentelemetry.kotlin.export

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpTimeoutConfig.Companion.INFINITE_TIMEOUT_MS
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.toHttpDate
import io.ktor.util.date.GMTDate
import io.ktor.util.toMap
import io.ktor.utils.io.ByteReadChannel
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.logging.data.FakeLogRecordData
import io.opentelemetry.kotlin.logging.data.LogRecordData
import io.opentelemetry.kotlin.logging.export.toProtobufByteArray
import io.opentelemetry.kotlin.metrics.data.Data
import io.opentelemetry.kotlin.metrics.data.GaugeData
import io.opentelemetry.kotlin.metrics.data.LongPoint
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.export.toProtobufByteArray
import io.opentelemetry.kotlin.proto.collector.logs.v1.ExportLogsPartialSuccess
import io.opentelemetry.kotlin.proto.collector.logs.v1.ExportLogsServiceResponse
import io.opentelemetry.kotlin.proto.collector.metrics.v1.ExportMetricsPartialSuccess
import io.opentelemetry.kotlin.proto.collector.metrics.v1.ExportMetricsServiceRequest
import io.opentelemetry.kotlin.proto.collector.metrics.v1.ExportMetricsServiceResponse
import io.opentelemetry.kotlin.resource.FakeResource
import io.opentelemetry.kotlin.proto.collector.trace.v1.ExportTracePartialSuccess
import io.opentelemetry.kotlin.proto.collector.trace.v1.ExportTraceServiceResponse
import io.opentelemetry.kotlin.tracing.data.FakeSpanData
import io.opentelemetry.kotlin.tracing.data.SpanData
import io.opentelemetry.kotlin.tracing.export.toProtobufByteArray
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

internal class OtlpClientTest {

    private val requestTimeoutMs = 250L
    private val logRecords = listOf(FakeLogRecordData())
    private val spans = listOf(FakeSpanData())
    private val baseUrl = "http://localhost:1234"
    private val expectedUserAgent = "OTel-OTLP-Exporter-Kotlin/${BuildKonfig.VERSION}"

    private lateinit var client: OtlpClient
    private var errorHandler: FakeSdkErrorHandler = FakeSdkErrorHandler()
    private lateinit var server: MockEngine
    private lateinit var mockResponseStatus: HttpStatusCode
    private var mockResponseHeaders: Headers = Headers.Empty
    private var mockResponseBody: ByteArray = ByteArray(0)
    private var serverDelayMs: Long = 0
    private var serverThrows: Boolean = false
    private var requestBody: ByteArray = ByteArray(0)

    @BeforeTest
    fun setUp() {
        errorHandler = FakeSdkErrorHandler()
        server = MockEngine {
            if (serverThrows) {
                error("network unreachable")
            }
            // Body transformations are tied to the request context, so capture the body here;
            // reading it later fails after the request completes.
            requestBody = it.body.toByteArray()
            if (serverDelayMs > 0) {
                delay(serverDelayMs.milliseconds)
            }
            respond(
                content = ByteReadChannel(mockResponseBody),
                status = mockResponseStatus,
                headers = mockResponseHeaders,
            )
        }
        val httpClient = createDefaultHttpClient(INFINITE_TIMEOUT_MS, server)
        client = OtlpClient(baseUrl, httpClient = httpClient, sdkErrorHandler = errorHandler)
    }

    @Test
    fun testExportSingleLogSuccess() = runTest {
        sendAndAssertLogRequest(
            telemetry = logRecords,
            mockResponseStatus = HttpStatusCode.OK,
            expectedResponse = OtlpResponse.Success,
        )
    }

    @Test
    fun testExportMultiLogSuccess() = runTest {
        sendAndAssertLogRequest(
            telemetry = listOf(
                FakeLogRecordData(body = "a"),
                FakeLogRecordData(body = "b")
            ),
            mockResponseStatus = HttpStatusCode.OK,
            expectedResponse = OtlpResponse.Success,
        )
    }

    @Test
    fun testExportLogClientError() = runTest {
        sendAndAssertLogRequest(
            telemetry = logRecords,
            mockResponseStatus = HttpStatusCode.BadRequest,
            expectedResponse = OtlpResponse.ClientError(400, null)
        )
    }

    @Test
    fun testExportLogServerError() = runTest {
        sendAndAssertLogRequest(
            telemetry = logRecords,
            mockResponseStatus = HttpStatusCode.InternalServerError,
            expectedResponse = OtlpResponse.ServerError(500, null),
        )
    }

    @Test
    fun testExportSingleTraceSuccess() = runTest {
        sendAndAssertTraceRequest(
            telemetry = spans,
            mockResponseStatus = HttpStatusCode.OK,
            expectedResponse = OtlpResponse.Success,
        )
    }

    @Test
    fun testBaseEndpointPreservesPathAndTrailingSlash() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        client = OtlpClient("$baseUrl/collector/", createDefaultHttpClient(INFINITE_TIMEOUT_MS, server), errorHandler)

        client.exportTraces(spans)

        assertEquals("$baseUrl/collector/v1/traces", server.requestHistory.single().url.toString())
    }

    @Test
    fun testSignalEndpointUsedAsIsForLogs() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        val url = "$baseUrl/custom/logs/"
        client = OtlpClient(baseUrl, createDefaultHttpClient(INFINITE_TIMEOUT_MS, server), errorHandler, url)

        client.exportLogs(logRecords)

        assertEquals(url, server.requestHistory.single().url.toString())
    }

    @Test
    fun testSignalEndpointWithoutPathUsesRootForTraces() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        client = OtlpClient(baseUrl, createDefaultHttpClient(INFINITE_TIMEOUT_MS, server), errorHandler, baseUrl)

        client.exportTraces(spans)

        assertEquals("$baseUrl/", server.requestHistory.single().url.toString())
    }

    @Test
    fun testExportMultiTraceSuccess() = runTest {
        sendAndAssertTraceRequest(
            telemetry = listOf(
                FakeSpanData(name = "a"),
                FakeSpanData(name = "b"),
            ),
            mockResponseStatus = HttpStatusCode.OK,
            expectedResponse = OtlpResponse.Success,
        )
    }

    @Test
    fun testExportTraceClientError() = runTest {
        sendAndAssertTraceRequest(
            telemetry = spans,
            mockResponseStatus = HttpStatusCode.BadRequest,
            expectedResponse = OtlpResponse.ClientError(400, null)
        )
    }

    @Test
    fun testExportTraceServerError() = runTest {
        sendAndAssertTraceRequest(
            telemetry = spans,
            mockResponseStatus = HttpStatusCode.InternalServerError,
            expectedResponse = OtlpResponse.ServerError(500, null),
        )
    }

    @Test
    fun testExportLogClientTimeout() = runTest {
        serverDelayMs = 10_000
        useRequestTimeout()
        sendAndAssertLogRequest(
            telemetry = logRecords,
            mockResponseStatus = HttpStatusCode.OK,
            expectedResponse = OtlpResponse.Unknown,
        )
    }

    @Test
    fun testExportTraceClientTimeout() = runTest {
        serverDelayMs = 10_000
        useRequestTimeout()
        sendAndAssertTraceRequest(
            telemetry = spans,
            mockResponseStatus = HttpStatusCode.OK,
            expectedResponse = OtlpResponse.Unknown,
        )
    }

    @Test
    fun testExportLogNetworkFailureDoesNotThrow() = runTest {
        serverThrows = true
        val response = client.exportLogs(logRecords)
        assertIs<OtlpResponse.Unknown>(response)
        assertEquals(1, errorHandler.userCodeErrors.size)
        assertEquals("OTLP export failed", errorHandler.userCodeErrors.single().message)
    }

    @Test
    fun testExportTraceNetworkFailureDoesNotThrow() = runTest {
        serverThrows = true
        val response = client.exportTraces(spans)
        assertIs<OtlpResponse.Unknown>(response)
        assertEquals(1, errorHandler.userCodeErrors.size)
        assertEquals("OTLP export failed", errorHandler.userCodeErrors.single().message)
    }

    @Test
    fun testExportLogsSetsUserAgentHeader() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        client.exportLogs(logRecords)

        val request = server.requestHistory.single()
        val headers = request.headers.toMap().mapValues { it.value.joinToString() }
        val userAgent = headers["User-Agent"]
        assertEquals(expectedUserAgent, userAgent)
    }

    @Test
    fun testExportTracesSetsUserAgentHeader() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        client.exportTraces(spans)

        val request = server.requestHistory.single()
        val headers = request.headers.toMap().mapValues { it.value.joinToString() }
        val userAgent = headers["User-Agent"]
        assertEquals(expectedUserAgent, userAgent)
    }

    @Test
    fun testHeadersAreProvidedForEachSignalRequest() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        var token = "first"
        client = createOtlpHttpClient(errorHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            httpClient = createDefaultHttpClient(INFINITE_TIMEOUT_MS, server)
            headers = { mapOf(HttpHeaders.Authorization to "Bearer $token") }
        }

        assertEquals(OtlpResponse.Success, client.exportTraces(spans))
        token = "second"
        assertEquals(OtlpResponse.Success, client.exportLogs(logRecords))

        assertEquals("Bearer first", server.requestHistory[0].headers[HttpHeaders.Authorization])
        assertEquals("Bearer second", server.requestHistory[1].headers[HttpHeaders.Authorization])
        assertEquals(expectedUserAgent, server.requestHistory[0].headers[HttpHeaders.UserAgent])
    }

    @Test
    fun testTraceEncodingFailureIsNotSent() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        val throwingSpan = object : SpanData by FakeSpanData() {
            override val name: String get() = error("boom")
        }

        assertEquals(OtlpResponse.EncodingFailed, client.exportTraces(listOf(throwingSpan)))
        assertEquals(1, errorHandler.sdkCodeErrors.size)
        assertEquals(0, server.requestHistory.size)
    }

    @Test
    fun testLogEncodingFailureIsNotSent() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        val throwingLogRecord = object : LogRecordData by FakeLogRecordData() {
            override val severityText: String get() = error("boom")
        }

        assertEquals(OtlpResponse.EncodingFailed, client.exportLogs(listOf(throwingLogRecord)))
        assertEquals(1, errorHandler.sdkCodeErrors.size)
        assertEquals(0, server.requestHistory.size)
    }

    @Test
    fun testHeaderProviderFailureIsReportedWithoutSending() = runTest {
        client = createOtlpHttpClient(errorHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            httpClient = createDefaultHttpClient(INFINITE_TIMEOUT_MS, server)
            headers = { error("token refresh failed") }
        }

        assertEquals(OtlpResponse.Unknown, client.exportTraces(spans))
        assertEquals(1, errorHandler.userCodeErrors.size)
        assertEquals(0, server.requestHistory.size)
    }

    @Test
    fun testHungHeaderProviderTimesOutAndSendsWithoutHeaders() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        client = createOtlpHttpClient(errorHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            httpClient = createDefaultHttpClient(INFINITE_TIMEOUT_MS, server)
            timeoutMs = requestTimeoutMs
            headers = { awaitCancellation() }
        }

        assertEquals(OtlpResponse.Success, client.exportTraces(spans))
        assertEquals(OtlpResponse.Success, client.exportLogs(logRecords))
        assertEquals(2, errorHandler.userCodeErrors.size)
        assertEquals(2, server.requestHistory.size)
    }

    @Test
    fun testSlowHeaderProviderWithinTimeoutIsSent() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        client = createOtlpHttpClient(errorHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            httpClient = createDefaultHttpClient(INFINITE_TIMEOUT_MS, server)
            timeoutMs = requestTimeoutMs
            headers = {
                delay((requestTimeoutMs / 2).milliseconds)
                mapOf(HttpHeaders.Authorization to "Bearer token")
            }
        }

        assertEquals(OtlpResponse.Success, client.exportTraces(spans))
        assertEquals(0, errorHandler.userCodeErrors.size)
        assertEquals("Bearer token", server.requestHistory.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun testZeroTimeoutMeansNoLimit() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        client = createOtlpHttpClient(errorHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            httpClient = createDefaultHttpClient(INFINITE_TIMEOUT_MS, server)
            timeoutMs = 0
            headers = {
                delay(10.milliseconds)
                mapOf(HttpHeaders.Authorization to "Bearer token")
            }
        }

        assertEquals(OtlpResponse.Success, client.exportTraces(spans))
        assertEquals(0, errorHandler.userCodeErrors.size)
        assertEquals(0, errorHandler.apiMisuses.size)
        assertEquals("Bearer token", server.requestHistory.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun testZeroTimeoutWithEngineLeaseUsesInfiniteTimeoutSentinel() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        client = createOtlpHttpClient(errorHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            httpClientEngine = server
            timeoutMs = 0
        }

        assertEquals(OtlpResponse.Success, client.exportTraces(spans))
        assertEquals(0, errorHandler.userCodeErrors.size)
        assertEquals(0, errorHandler.apiMisuses.size)
    }

    @Test
    fun testCreateOtlpHttpClientInvalidValuesFallBackToDefault() {
        val fakeHandler = FakeSdkErrorHandler()
        val createdClient = createOtlpHttpClient(fakeHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            endpoint = ""
            timeoutMs = -1
        }
        assertEquals(DEFAULT_OTLP_HTTP_ENDPOINT, createdClient.baseUrl)
        assertEquals(2, fakeHandler.apiMisuses.size)
    }

    @Test
    fun testThrowingConfigBlockIsReportedAndKeepsPartialConfig() {
        val fakeHandler = FakeSdkErrorHandler()
        val createdClient = createOtlpHttpClient(fakeHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            endpoint = "$baseUrl/partial"
            error("bad config")
        }
        assertEquals("$baseUrl/partial", createdClient.baseUrl)
        assertEquals(1, fakeHandler.userCodeErrors.size)
    }

    @Test
    fun testEndpointEnvironmentPrecedence() {
        val values = mapOf(
            "OTEL_EXPORTER_OTLP_ENDPOINT" to "$baseUrl/base",
            "OTEL_EXPORTER_OTLP_TRACES_ENDPOINT" to "$baseUrl/traces",
            "OTEL_EXPORTER_OTLP_LOGS_ENDPOINT" to "$baseUrl/logs",
            "OTEL_EXPORTER_OTLP_METRICS_ENDPOINT" to "$baseUrl/metrics",
        )
        fun create(signal: OtlpEndpoint, block: OtlpHttpExporterConfigDsl.() -> Unit = {}) =
            createOtlpHttpClient(errorHandler, signal, values::get, block)

        assertEquals("$baseUrl/traces", create(OtlpEndpoint.Traces).signalEndpoint)
        assertEquals("$baseUrl/logs", create(OtlpEndpoint.Logs).signalEndpoint)
        assertEquals("$baseUrl/metrics", create(OtlpEndpoint.Metrics).signalEndpoint)
        assertEquals(null, create(OtlpEndpoint.Traces) { endpoint = "$baseUrl/user" }.signalEndpoint)
        assertEquals("$baseUrl/user", create(OtlpEndpoint.Traces) { endpoint = "$baseUrl/user" }.baseUrl)
        val genericValues = values - "OTEL_EXPORTER_OTLP_TRACES_ENDPOINT"
        val genericClient = createOtlpHttpClient(errorHandler, OtlpEndpoint.Traces, genericValues::get) {}
        assertEquals("$baseUrl/base", genericClient.baseUrl)
        assertEquals(null, genericClient.signalEndpoint)
    }

    @Test
    fun testExportLogRetryableError() = runTest {
        mockResponseStatus = HttpStatusCode.TooManyRequests
        val response = client.exportLogs(logRecords)
        assertIs<OtlpResponse.RetryableError>(response)
        assertEquals(429, response.statusCode)
        assertNull(response.retryAfterMs)
    }

    @Test
    fun testExportTraceRetryableError() = runTest {
        mockResponseStatus = HttpStatusCode.TooManyRequests
        val response = client.exportTraces(spans)
        assertIs<OtlpResponse.RetryableError>(response)
        assertEquals(429, response.statusCode)
        assertNull(response.retryAfterMs)
    }

    @Test
    fun testExportLogRetryableErrorHonoursRetryAfter() = runTest {
        mockResponseStatus = HttpStatusCode.TooManyRequests
        mockResponseHeaders = headersOf(HttpHeaders.RetryAfter, "5")
        val response = client.exportLogs(logRecords)
        assertIs<OtlpResponse.RetryableError>(response)
        assertEquals(5000L, response.retryAfterMs)
    }

    @Test
    fun testExportTraceRetryableErrorHonoursRetryAfter() = runTest {
        mockResponseStatus = HttpStatusCode.ServiceUnavailable
        mockResponseHeaders = headersOf(HttpHeaders.RetryAfter, "12")
        val response = client.exportTraces(spans)
        assertIs<OtlpResponse.RetryableError>(response)
        assertEquals(12_000L, response.retryAfterMs)
    }

    @Test
    fun testRetryAfterHttpDateInFuture() = runTest {
        val nowSeconds = GMTDate().timestamp / 1000
        val retryAt = GMTDate((nowSeconds + 30) * 1000)
        val retryAfterMs = exportTracesWithRetryAfter(retryAt.toHttpDate())
        assertNotNull(retryAfterMs)
        assertTrue(retryAfterMs in 25_000L..30_000L, "unexpected retryAfterMs $retryAfterMs")
    }

    @Test
    fun testRetryAfterHttpDateInPastIsZero() = runTest {
        assertEquals(0L, exportTracesWithRetryAfter("Wed, 21 Oct 2015 07:28:00 GMT"))
    }

    @Test
    fun testRetryAfterLargeSecondsDoesNotOverflow() = runTest {
        val retryAfterMs = exportTracesWithRetryAfter(Long.MAX_VALUE.toString())
        assertNotNull(retryAfterMs)
        assertTrue(retryAfterMs > 0)
    }

    @Test
    fun testRetryAfterMalformedIsIgnored() = runTest {
        listOf("soon", "-5", "1.5", "", "99999999999999999999").forEach {
            assertNull(exportTracesWithRetryAfter(it), "expected null for '$it'")
        }
    }

    private suspend fun exportTracesWithRetryAfter(value: String): Long? {
        mockResponseStatus = HttpStatusCode.TooManyRequests
        mockResponseHeaders = headersOf(HttpHeaders.RetryAfter, value)
        val response = client.exportTraces(spans)
        assertIs<OtlpResponse.RetryableError>(response)
        return response.retryAfterMs
    }

    @Test
    fun testExportLog4xxDeserialization() = runTest {
        mockResponseStatus = HttpStatusCode.BadRequest
        mockResponseBody = statusBody("bad request")
        val response = client.exportLogs(logRecords)
        assertIs<OtlpResponse.ClientError>(response)
        assertEquals("bad request", response.errorMessage)
    }

    @Test
    fun testExportLog5xxDeserialization() = runTest {
        mockResponseStatus = HttpStatusCode.InternalServerError
        mockResponseBody = statusBody("internal error")
        val response = client.exportLogs(logRecords)
        assertIs<OtlpResponse.ServerError>(response)
        assertEquals("internal error", response.errorMessage)
    }

    @Test
    fun testExportTrace4xxDeserialization() = runTest {
        mockResponseStatus = HttpStatusCode.BadRequest
        mockResponseBody = statusBody("bad request")
        val response = client.exportTraces(spans)
        assertIs<OtlpResponse.ClientError>(response)
        assertEquals("bad request", response.errorMessage)
    }

    @Test
    fun testExportTrace5xxDeserialization() = runTest {
        mockResponseStatus = HttpStatusCode.InternalServerError
        mockResponseBody = statusBody("internal error")
        val response = client.exportTraces(spans)
        assertIs<OtlpResponse.ServerError>(response)
        assertEquals("internal error", response.errorMessage)
    }

    @Test
    fun testExportLogPartialSuccess() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        mockResponseBody = logResponseBody(rejected = 2L, msg = "2 log records rejected")
        val response = client.exportLogs(logRecords)
        assertIs<OtlpResponse.PartialSuccess>(response)
        assertEquals(2L, response.rejectedCount)
        assertEquals("2 log records rejected", response.errorMessage)
    }

    @Test
    fun testExportTracePartialSuccess() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        mockResponseBody = traceResponseBody(rejected = 3L, msg = "3 spans rejected")
        val response = client.exportTraces(spans)
        assertIs<OtlpResponse.PartialSuccess>(response)
        assertEquals(3L, response.rejectedCount)
        assertEquals("3 spans rejected", response.errorMessage)
    }

    @Test
    fun testExportLogUnexpectedHttpStatus() = runTest {
        mockResponseStatus = HttpStatusCode.MovedPermanently
        val response = client.exportLogs(logRecords)
        assertIs<OtlpResponse.UnexpectedStatus>(response)
        assertEquals(301, response.statusCode)
    }

    @Test
    fun testExportTraceUnexpectedHttpStatus() = runTest {
        mockResponseStatus = HttpStatusCode.MovedPermanently
        val response = client.exportTraces(spans)
        assertIs<OtlpResponse.UnexpectedStatus>(response)
        assertEquals(301, response.statusCode)
    }

    @Test
    fun testExportLogBadGatewayIsRetryable() = runTest {
        mockResponseStatus = HttpStatusCode.BadGateway
        val response = client.exportLogs(logRecords)
        assertIs<OtlpResponse.RetryableError>(response)
        assertEquals(502, response.statusCode)
    }

    @Test
    fun testExportTraceBadGatewayIsRetryable() = runTest {
        mockResponseStatus = HttpStatusCode.BadGateway
        val response = client.exportTraces(spans)
        assertIs<OtlpResponse.RetryableError>(response)
        assertEquals(502, response.statusCode)
    }

    @Test
    fun testExportNon200SuccessStatusIsSuccess() = runTest {
        listOf(HttpStatusCode.Created, HttpStatusCode.Accepted, HttpStatusCode.NoContent).forEach { status ->
            mockResponseStatus = status
            assertEquals(OtlpResponse.Success, client.exportLogs(logRecords))
            assertEquals(OtlpResponse.Success, client.exportTraces(spans))
        }
    }

    @Test
    fun testExportTraceAcceptedPartialSuccess() = runTest {
        mockResponseStatus = HttpStatusCode.Accepted
        mockResponseBody = traceResponseBody(rejected = 2L, msg = "2 spans rejected")
        val response = client.exportTraces(spans)
        assertIs<OtlpResponse.PartialSuccess>(response)
        assertEquals(2L, response.rejectedCount)
    }

    @Test
    fun testExportRetryableErrorDeserialization() = runTest {
        mockResponseStatus = HttpStatusCode.ServiceUnavailable
        mockResponseBody = statusBody("overloaded")
        val response = client.exportTraces(spans)
        assertIs<OtlpResponse.RetryableError>(response)
        assertEquals("overloaded", response.errorMessage)
    }

    @Test
    fun testExportOversizedResponseIsNotRetryable() = runTest {
        listOf(HttpStatusCode.OK, HttpStatusCode.ServiceUnavailable).forEach { status ->
            mockResponseStatus = status
            mockResponseBody = ByteArray(4 * 1024 * 1024 + 1)
            val response = client.exportLogs(logRecords)
            assertIs<OtlpResponse.ResponseTooLarge>(response)
            assertEquals(status.value, response.statusCode)
        }
        assertEquals(2, errorHandler.userCodeErrors.size)
    }

    @Test
    fun testExportResponseAtSizeLimitIsAccepted() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        mockResponseBody = ByteArray(4 * 1024 * 1024)
        assertIs<OtlpResponse.Success>(client.exportLogs(logRecords))
        assertEquals(0, errorHandler.userCodeErrors.size)
    }

    @Test
    fun testExportLog200EmptyBodyIsSuccess() = runTest {
        mockResponseStatus = HttpStatusCode.OK
        mockResponseBody = ByteArray(0)
        assertEquals(OtlpResponse.Success, client.exportLogs(logRecords))
    }

    @Test
    fun testExportLogMalformedErrorBody() = runTest {
        mockResponseStatus = HttpStatusCode.BadRequest
        mockResponseBody = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00, 0x42)
        val response = client.exportLogs(logRecords)
        assertEquals(400, response.statusCode)
    }

    @Test
    fun testExportTraceMalformedErrorBody() = runTest {
        mockResponseStatus = HttpStatusCode.BadRequest
        mockResponseBody = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00, 0x42)
        val response = client.exportTraces(spans)
        assertEquals(400, response.statusCode)
    }

    /**
     * Encodes a google.rpc.Status with `code = 3` and the given message (< 128 bytes).
     */
    private fun statusBody(msg: String): ByteArray {
        val message = msg.encodeToByteArray()
        return byteArrayOf(0x08, 0x03, 0x12, message.size.toByte()) + message
    }

    private fun logResponseBody(rejected: Long, msg: String): ByteArray =
        ExportLogsServiceResponse.ADAPTER.encode(
            ExportLogsServiceResponse(partial_success = ExportLogsPartialSuccess(rejected, msg))
        )

    private fun traceResponseBody(rejected: Long, msg: String): ByteArray =
        ExportTraceServiceResponse.ADAPTER.encode(
            ExportTraceServiceResponse(partial_success = ExportTracePartialSuccess(rejected, msg))
        )

    private suspend fun sendAndAssertLogRequest(
        telemetry: List<LogRecordData>,
        mockResponseStatus: HttpStatusCode,
        expectedResponse: OtlpResponse
    ) {
        val bytes = sendAndAssertTelemetry(
            mockResponseStatus,
            expectedResponse,
            OtlpEndpoint.Logs
        ) {
            client.exportLogs(telemetry)
        } ?: return
        assertContentEquals(telemetry.toProtobufByteArray(), bytes)
    }

    private suspend fun sendAndAssertTraceRequest(
        telemetry: List<SpanData>,
        mockResponseStatus: HttpStatusCode,
        expectedResponse: OtlpResponse
    ) {
        val bytes = sendAndAssertTelemetry(
            mockResponseStatus,
            expectedResponse,
            OtlpEndpoint.Traces
        ) {
            client.exportTraces(telemetry)
        } ?: return
        assertContentEquals(telemetry.toProtobufByteArray(), bytes)
    }

    @Test
    fun testExportMetricsSuccess() = runTest {
        val resource = FakeResource(mapOf("service.name" to "test-service"))
        val scope = object : InstrumentationScopeInfo {
            override val name: String = "test-scope"
            override val version: String? = "1.0.0"
            override val schemaUrl: String? = null
            override val attributes: Map<String, Any> = emptyMap()
            override val droppedAttributesCount: Int = 0
        }
        val point = object : LongPoint {
            override val startEpochNanos: Long = 100L
            override val epochNanos: Long = 200L
            override val attributes: Map<String, Any> = emptyMap()
            override val value: Long = 42L
        }
        val gaugeData = object : GaugeData.LongGaugeData {
            override val points: List<LongPoint> = listOf(point)
        }
        val metric = object : MetricData {
            override val resource = resource
            override val instrumentationScopeInfo = scope
            override val name: String = "cpu.count"
            override val description: String = "CPU count"
            override val unit: String = "{cpu}"
            override val data: Data<*> = gaugeData
        }
        val metrics = listOf(metric)
        val bytes = sendAndAssertTelemetry(
            HttpStatusCode.OK,
            OtlpResponse.Success,
            OtlpEndpoint.Metrics
        ) {
            client.exportMetrics(metrics)
        }
        assertNotNull(bytes)
        assertContentEquals(metrics.toProtobufByteArray(), bytes)

        val decoded = ExportMetricsServiceRequest.ADAPTER.decode(bytes)
        val resourceMetrics = decoded.resource_metrics.single()
        assertEquals("test-service", resourceMetrics.resource?.attributes?.single()?.value_?.string_value)
        val scopeMetrics = resourceMetrics.scope_metrics.single()
        assertEquals("test-scope", scopeMetrics.scope?.name)
        val protoMetric = scopeMetrics.metrics.single()
        assertEquals("cpu.count", protoMetric.name)
        assertEquals(42L, protoMetric.gauge?.data_points?.single()?.as_int)
    }

    @Test
    fun testExportMetricsPartialSuccess() = runTest {
        mockResponseBody = ExportMetricsServiceResponse.ADAPTER.encode(
            ExportMetricsServiceResponse(
                partial_success = ExportMetricsPartialSuccess(
                    rejected_data_points = 3,
                    error_message = "some metrics rejected"
                )
            )
        )
        mockResponseStatus = HttpStatusCode.OK
        val response = client.exportMetrics(emptyList())
        val partialSuccess = assertIs<OtlpResponse.PartialSuccess>(response)
        assertEquals(200, partialSuccess.statusCode)
        assertEquals(3L, partialSuccess.rejectedCount)
        assertEquals("some metrics rejected", partialSuccess.errorMessage)
    }

    private suspend fun sendAndAssertTelemetry(
        mockResponseStatus: HttpStatusCode,
        expectedResponse: OtlpResponse,
        endpoint: OtlpEndpoint,
        exportAction: suspend () -> OtlpResponse,
    ): ByteArray? {
        this.mockResponseStatus = mockResponseStatus
        val response = exportAction()
        assertEquals(expectedResponse.statusCode, response.statusCode)

        if (expectedResponse is OtlpResponse.Unknown) {
            return null
        }

        val request = server.requestHistory.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("$baseUrl/${endpoint.path}", request.url.toString())

        val contentType = checkNotNull(request.body.contentType)
        assertEquals("application/x-protobuf", contentType.toString())

        return decodeOtlpRequestBody(request, requestBody)
    }

    private fun useRequestTimeout() {
        val httpClient = createDefaultHttpClient(requestTimeoutMs, server)
        client = OtlpClient(baseUrl, httpClient = httpClient, sdkErrorHandler = NoopSdkErrorHandler)
    }
}
