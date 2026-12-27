package io.opentelemetry.kotlin.metrics.export

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpTimeoutConfig.Companion.INFINITE_TIMEOUT_MS
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import io.ktor.util.toMap
import io.ktor.utils.io.ByteReadChannel
import io.opentelemetry.kotlin.Clock
import io.opentelemetry.kotlin.clock.FakeClock
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.export.EXPORT_REQUEST_TIMEOUT_MS
import io.opentelemetry.kotlin.export.HttpClientRegistry
import io.opentelemetry.kotlin.export.KtorOtlpHttpTransport
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.OtlpClient
import io.opentelemetry.kotlin.export.createTestHttpClient
import io.opentelemetry.kotlin.export.decodeOtlpRequestBody
import io.opentelemetry.kotlin.export.testMockEngine
import io.opentelemetry.kotlin.export.withShutdown
import io.opentelemetry.kotlin.init.ExportConfigDsl
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.FakeMetricData
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class OtlpHttpMetricExporterTest {

    private val metrics = listOf(FakeMetricData())
    private val baseUrl = "http://localhost:1234"
    private lateinit var client: OtlpClient
    private lateinit var server: MockEngine
    private lateinit var mockResponseStatus: HttpStatusCode
    private val mockResponseStatuses = ArrayDeque<HttpStatusCode>()
    private var serverDelayMs: Long = 0
    private val requestBody = CompletableDeferred<ByteArray>()
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        server = testMockEngine(dispatcher) {
            delay(serverDelayMs)
            val status = mockResponseStatuses.removeFirstOrNull() ?: mockResponseStatus
            val response = respond(content = ByteReadChannel(""), status = status)
            if (status == HttpStatusCode.OK) {
                // Body transformations are tied to the request context, so capture the body here.
                requestBody.complete(it.body.toByteArray())
            }
            response
        }
        val httpClient = createTestHttpClient(INFINITE_TIMEOUT_MS, server, dispatcher)
        client = OtlpClient(baseUrl, transport = KtorOtlpHttpTransport(httpClient), sdkErrorHandler = NoopSdkErrorHandler)
    }

    private fun exporter(
        temporalityPreference: OtlpMetricTemporalityPreference = OtlpMetricTemporalityPreference.CUMULATIVE,
        defaultHistogramAggregation: OtlpDefaultHistogramAggregation =
            OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM,
        defaultAggregationOverride: ((InstrumentKind) -> DefaultAggregation)? = null,
    ) = OtlpHttpMetricExporter(
        otlpClient = client,
        maxConcurrentRequests = 5,
        temporalityPreference = temporalityPreference,
        defaultHistogramAggregation = defaultHistogramAggregation,
        defaultAggregationOverride = defaultAggregationOverride,
        initialDelayMs = 3,
        maxAttemptIntervalMs = 5,
        maxAttempts = 3,
        sdkErrorHandler = NoopSdkErrorHandler,
        coroutineContext = dispatcher,
        timeSource = dispatcher.scheduler.timeSource,
    )

    @Test
    fun testExportInitialSuccess() = runTest(dispatcher) {
        exporter().withShutdown { exporter ->
            mockResponseStatus = HttpStatusCode.OK
            assertEquals(OperationResultCode.Success, exporter.export(metrics))
            waitAndAssertExportedTelemetry(metrics)
        }
    }

    @Test
    fun testExportForceFlush() = runTest {
        exporter().withShutdown { exporter ->
            assertEquals(OperationResultCode.Success, exporter.forceFlush())
        }
    }

    @Test
    fun testShutdownDrainsPendingTelemetry() = runTest(dispatcher) {
        exporter().withShutdown { exporter ->
            mockResponseStatus = HttpStatusCode.OK
            serverDelayMs = 1000
            assertEquals(OperationResultCode.Success, exporter.export(metrics))
            assertEquals(OperationResultCode.Success, exporter.shutdown())
            requestBody.await()
            assertEquals(1, server.requestHistory.size)
        }
    }

    @Test
    fun testExportRetryAttempts() = runTest(dispatcher) {
        exporter().withShutdown { exporter ->
            mockResponseStatuses.addAll(
                listOf(
                    HttpStatusCode.ServiceUnavailable,
                    HttpStatusCode.ServiceUnavailable,
                    HttpStatusCode.OK,
                ),
            )
            assertEquals(OperationResultCode.Success, exporter.export(metrics))
            val body = requestBody.await()
            assertEquals(3, server.requestHistory.size)
            val bytes = decodeOtlpRequestBody(server.requestHistory.last(), body)
            assertContentEquals(metrics.toProtobufByteArray(), bytes)
        }
    }

    @Test
    fun testExportNoOpOnEmpty() = runTest {
        exporter().withShutdown { exporter ->
            assertEquals(OperationResultCode.Success, exporter.export(emptyList()))
            assertTrue(server.requestHistory.isEmpty())
        }
    }

    @Test
    fun testCustomHttpClientIsUsed() = runTest {
        val request = CompletableDeferred<HttpRequestData>()
        val customServer = MockEngine {
            val response = respond(content = ByteReadChannel(""), status = HttpStatusCode.OK)
            request.complete(it)
            response
        }
        val customClient = HttpClient(customServer) {
            defaultRequest { header("Authorization", "Bearer test-token") }
        }
        val customExporter = fakeConfig().otlpHttpMetricExporter {
            endpoint = baseUrl
            httpClient = customClient
        }
        try {
            customExporter.export(metrics)
            val awaitedRequest = request.await()
            assertEquals("$baseUrl/v1/metrics", awaitedRequest.url.toString())
            val headers = awaitedRequest.headers.toMap().mapValues { it.value.joinToString() }
            assertEquals("Bearer test-token", headers["Authorization"])
        } finally {
            withContext(NonCancellable) {
                customExporter.shutdown()
                assertTrue(customClient.coroutineContext[Job]?.isActive == true)
                customClient.close()
                customServer.close()
            }
        }
    }

    @Test
    fun testDefaultFactoryUsesSharedRegistryClient() = runTest {
        HttpClientRegistry.clear()
        val config = fakeConfig()
        try {
            val exporter1 = config.otlpHttpMetricExporter { endpoint = baseUrl }
            exporter1.withShutdown {
                val client1 = HttpClientRegistry.getOrCreate(requestTimeoutMs = EXPORT_REQUEST_TIMEOUT_MS)
                val exporter2 = config.otlpHttpMetricExporter { endpoint = baseUrl }
                exporter2.withShutdown {
                    val client2 = HttpClientRegistry.getOrCreate(requestTimeoutMs = EXPORT_REQUEST_TIMEOUT_MS)
                    assertSame(client1, client2)
                }
            }
        } finally {
            HttpClientRegistry.clear()
        }
    }

    @Test
    fun testFactoryWithCustomEngineExports() = runTest {
        val mockServer = MockEngine {
            respond(content = ByteReadChannel(""), status = HttpStatusCode.OK)
        }
        val factoryExporter = fakeConfig().otlpHttpMetricExporter {
            endpoint = baseUrl
            httpClientEngine = mockServer
        }
        try {
            assertEquals(OperationResultCode.Success, factoryExporter.export(metrics))
            val shutdownCode = withContext(Dispatchers.Default) { factoryExporter.shutdown() }
            assertEquals(OperationResultCode.Success, shutdownCode)
            assertEquals(1, mockServer.requestHistory.size)
            assertEquals("$baseUrl/v1/metrics", mockServer.requestHistory.single().url.toString())
        } finally {
            withContext(NonCancellable) {
                factoryExporter.shutdown()
                HttpClientRegistry.clear()
                mockServer.close()
            }
        }
    }

    @Test
    fun testDefaultTemporalityAndHistogramAggregation() = runTest {
        createOtlpHttpMetricExporter(NoopSdkErrorHandler, getEnvVar = { null }).withShutdown { exporter ->
            InstrumentKind.entries.forEach { kind ->
                assertEquals(AggregationTemporality.CUMULATIVE, exporter.aggregationTemporality(kind))
                val expected = if (kind == InstrumentKind.HISTOGRAM) {
                    DefaultAggregation.EXPLICIT_BUCKET_HISTOGRAM
                } else {
                    DefaultAggregation.DEFAULT
                }
                assertEquals(expected, exporter.defaultAggregation(kind))
            }
        }
    }

    @Test
    fun testTemporalityPreferenceDslApplied() = runTest {
        listOf(
            OtlpMetricTemporalityPreference.DELTA,
            OtlpMetricTemporalityPreference.LOW_MEMORY,
        ).forEach { preference ->
            val exporter = createOtlpHttpMetricExporter(NoopSdkErrorHandler, getEnvVar = { null }) {
                temporalityPreference = preference
            }
            exporter.withShutdown { metricExporter ->
                InstrumentKind.entries.forEach { kind ->
                    assertEquals(preference.aggregationTemporality(kind), metricExporter.aggregationTemporality(kind))
                }
            }
        }
    }

    @Test
    fun testDefaultHistogramAggregationDslApplied() = runTest {
        val expHistogramExporter = createOtlpHttpMetricExporter(NoopSdkErrorHandler, getEnvVar = { null }) {
            defaultHistogramAggregation = OtlpDefaultHistogramAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM
        }
        expHistogramExporter.withShutdown { exporter ->
            InstrumentKind.entries.forEach { kind ->
                val expected = if (kind == InstrumentKind.HISTOGRAM) {
                    DefaultAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM
                } else {
                    DefaultAggregation.DEFAULT
                }
                assertEquals(expected, exporter.defaultAggregation(kind))
            }
        }
    }

    @Test
    fun testEnvVarsAppliedAndDslOverrides() = runTest {
        val env = mapOf(
            OTEL_EXPORTER_OTLP_METRICS_TEMPORALITY_PREFERENCE to "delta",
            OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION to "base2_exponential_bucket_histogram",
            "OTEL_EXPORTER_OTLP_METRICS_ENDPOINT" to "$baseUrl/custom-metrics",
        )
        val mockServer = MockEngine { respond(content = ByteReadChannel(""), status = HttpStatusCode.OK) }
        val envExporter = createOtlpHttpMetricExporter(NoopSdkErrorHandler, getEnvVar = env::get) {
            httpClientEngine = mockServer
        }
        try {
            assertEquals(AggregationTemporality.DELTA, envExporter.aggregationTemporality(InstrumentKind.COUNTER))
            assertEquals(
                DefaultAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM,
                envExporter.defaultAggregation(InstrumentKind.HISTOGRAM),
            )
            envExporter.export(metrics)
            withContext(Dispatchers.Default) { envExporter.shutdown() }
            assertEquals("$baseUrl/custom-metrics", mockServer.requestHistory.single().url.toString())
        } finally {
            withContext(NonCancellable) {
                withContext(Dispatchers.Default) { envExporter.shutdown() }
                HttpClientRegistry.clear()
                mockServer.close()
            }
        }

        val dslOverrideExporter = createOtlpHttpMetricExporter(NoopSdkErrorHandler, getEnvVar = env::get) {
            temporalityPreference = OtlpMetricTemporalityPreference.LOW_MEMORY
            defaultHistogramAggregation = OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM
        }
        dslOverrideExporter.withShutdown { exporter ->
            assertEquals(
                AggregationTemporality.CUMULATIVE,
                exporter.aggregationTemporality(InstrumentKind.OBSERVABLE_COUNTER),
            )
            assertEquals(DefaultAggregation.EXPLICIT_BUCKET_HISTOGRAM, exporter.defaultAggregation(InstrumentKind.HISTOGRAM))
        }
    }

    @Test
    fun testDefaultAggregationDslAppliedToAllKinds() = runTest {
        val errorHandler = FakeSdkErrorHandler()
        val exporter = createOtlpHttpMetricExporter(errorHandler, getEnvVar = { name ->
            if (name == OTEL_EXPORTER_OTLP_METRICS_DEFAULT_HISTOGRAM_AGGREGATION) {
                "base2_exponential_bucket_histogram"
            } else {
                null
            }
        }) {
            defaultHistogramAggregation = OtlpDefaultHistogramAggregation.EXPLICIT_BUCKET_HISTOGRAM
            defaultAggregation = { kind ->
                when (kind) {
                    InstrumentKind.COUNTER -> DefaultAggregation.DROP
                    InstrumentKind.HISTOGRAM -> DefaultAggregation.SUM
                    else -> DefaultAggregation.DEFAULT
                }
            }
        }
        exporter.withShutdown { metricExporter ->
            assertEquals(DefaultAggregation.DROP, metricExporter.defaultAggregation(InstrumentKind.COUNTER))
            assertEquals(DefaultAggregation.SUM, metricExporter.defaultAggregation(InstrumentKind.HISTOGRAM))
            assertEquals(DefaultAggregation.DEFAULT, metricExporter.defaultAggregation(InstrumentKind.GAUGE))
            assertTrue(errorHandler.errors.isEmpty())
        }
    }

    @Test
    fun testThrowingDefaultAggregationFallsBackAndReports() = runTest {
        val errorHandler = FakeSdkErrorHandler()
        val exporter = createOtlpHttpMetricExporter(errorHandler, getEnvVar = { null }) {
            defaultAggregation = { error("bad aggregation") }
        }
        exporter.withShutdown { metricExporter ->
            assertEquals(
                DefaultAggregation.DEFAULT,
                metricExporter.defaultAggregation(InstrumentKind.COUNTER),
            )
            assertEquals(1, errorHandler.userCodeErrors.size)
        }
    }

    @Test
    fun testConfigBlockRunsOnceAndKeepsPartialConfigOnThrow() = runTest {
        val errorHandler = FakeSdkErrorHandler()
        val request = CompletableDeferred<HttpRequestData>()
        val mockServer = MockEngine {
            request.complete(it)
            respond(content = ByteReadChannel(""), status = HttpStatusCode.OK)
        }
        var invocations = 0
        val exporter = createOtlpHttpMetricExporter(errorHandler, getEnvVar = { null }) {
            invocations++
            endpoint = "$baseUrl/partial"
            httpClientEngine = mockServer
            temporalityPreference = OtlpMetricTemporalityPreference.DELTA
            defaultHistogramAggregation = OtlpDefaultHistogramAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM
            error("bad metric config")
        }
        try {
            assertEquals(1, invocations)
            assertEquals(1, errorHandler.userCodeErrors.size)
            assertEquals(AggregationTemporality.DELTA, exporter.aggregationTemporality(InstrumentKind.COUNTER))
            assertEquals(
                DefaultAggregation.BASE2_EXPONENTIAL_BUCKET_HISTOGRAM,
                exporter.defaultAggregation(InstrumentKind.HISTOGRAM),
            )
            exporter.export(metrics)
            assertEquals("$baseUrl/partial/v1/metrics", request.await().url.toString())
        } finally {
            withContext(NonCancellable) {
                withContext(Dispatchers.Default) { exporter.shutdown() }
                HttpClientRegistry.clear()
                mockServer.close()
            }
        }
    }

    @Test
    fun testFactoryLimitsConcurrentRequestsToOne() = runTest {
        assertFactoryConcurrency(limit = 1)
    }

    @Test
    fun testFactoryLimitsConcurrentRequestsToSix() = runTest {
        assertFactoryConcurrency(limit = 6)
    }

    private suspend fun assertFactoryConcurrency(limit: Int) {
        val gate = CompletableDeferred<Unit>()
        val mutex = Mutex()
        var startedRequests = 0
        val reachedLimit = CompletableDeferred<Unit>()
        val exceededLimit = CompletableDeferred<Unit>()
        val mockServer = MockEngine {
            mutex.withLock {
                startedRequests++
                when {
                    startedRequests == limit -> reachedLimit.complete(Unit)
                    startedRequests > limit -> exceededLimit.complete(Unit)
                }
            }
            gate.await()
            respond(content = ByteReadChannel(""), status = HttpStatusCode.OK)
        }
        val factoryExporter = fakeConfig().otlpHttpMetricExporter {
            endpoint = baseUrl
            maxConcurrentRequests = limit
            httpClientEngine = mockServer
        }
        try {
            val batchCount = limit + 3
            repeat(batchCount) {
                assertEquals(OperationResultCode.Success, factoryExporter.export(metrics))
            }

            // Workers run on the real IO dispatcher, so wait on a real dispatcher for the
            // concurrency to reach the limit.
            withContext(Dispatchers.Default) {
                withTimeout(5_000) { reachedLimit.await() }
            }

            val exceeded = withContext(Dispatchers.Default) {
                withTimeoutOrNull(1_000) { exceededLimit.await() }
            }
            assertNull(exceeded)

            gate.complete(Unit)
            assertEquals(
                OperationResultCode.Success,
                withContext(Dispatchers.Default) { factoryExporter.shutdown() },
            )
            assertEquals(batchCount, mockServer.requestHistory.size)
        } finally {
            withContext(NonCancellable) {
                // Release the gate first so a failed assertion or timeout doesn't leave the mock
                // engine's requests stuck in gate.await() and hang shutdown().
                gate.complete(Unit)
                factoryExporter.shutdown()
                mockServer.close()
            }
        }
    }

    private suspend fun waitAndAssertExportedTelemetry(telemetry: List<MetricData>) {
        val body = requestBody.await()
        val requests = server.requestHistory
        check(requests.size == 1) { "Expected 1 request, got ${requests.size}" }
        val bytes = decodeOtlpRequestBody(requests.single(), body)
        assertContentEquals(telemetry.toProtobufByteArray(), bytes)
    }

    private fun fakeConfig(): ExportConfigDsl = object : ExportConfigDsl {
        override val clock: Clock = FakeClock()
        override val sdkErrorHandler = NoopSdkErrorHandler
    }
}
