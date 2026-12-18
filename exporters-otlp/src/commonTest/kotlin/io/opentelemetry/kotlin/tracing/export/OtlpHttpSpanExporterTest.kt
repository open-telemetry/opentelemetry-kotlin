package io.opentelemetry.kotlin.tracing.export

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
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.export.EXPORT_REQUEST_TIMEOUT_MS
import io.opentelemetry.kotlin.export.HttpClientRegistry
import io.opentelemetry.kotlin.export.KtorOtlpHttpTransport
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.export.OtlpClient
import io.opentelemetry.kotlin.export.createTestHttpClient
import io.opentelemetry.kotlin.export.decodeOtlpRequestBody
import io.opentelemetry.kotlin.export.httpEngineFactory
import io.opentelemetry.kotlin.export.testMockEngine
import io.opentelemetry.kotlin.export.withShutdown
import io.opentelemetry.kotlin.init.ExportConfigDsl
import io.opentelemetry.kotlin.ioDispatcher
import io.opentelemetry.kotlin.tracing.data.FakeSpanData
import io.opentelemetry.kotlin.tracing.data.SpanData
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal class OtlpHttpSpanExporterTest {

    private val spans = listOf(FakeSpanData())
    private val baseUrl = "http://localhost:1234"

    private lateinit var client: OtlpClient
    private lateinit var server: MockEngine
    private lateinit var mockResponseStatus: HttpStatusCode
    private var serverDelayMs: Long = 0
    private val requestBody = CompletableDeferred<ByteArray>()

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        server = testMockEngine(dispatcher) {
            delay(serverDelayMs)
            val response = respond(
                content = ByteReadChannel(""),
                status = mockResponseStatus
            )
            // Body transformations are tied to the request context, so capture the body here;
            // reading it later fails after the request completes.
            requestBody.complete(it.body.toByteArray())
            response
        }
        val httpClient = createTestHttpClient(INFINITE_TIMEOUT_MS, server, dispatcher)
        client = OtlpClient(baseUrl, transport = KtorOtlpHttpTransport(httpClient), sdkErrorHandler = NoopSdkErrorHandler)
    }

    private fun exporter() = OtlpHttpSpanExporter(
        client,
        maxConcurrentRequests = 5,
        initialDelayMs = 3,
        maxAttemptIntervalMs = 5,
        maxAttempts = 3,
        sdkErrorHandler = NoopSdkErrorHandler,
        coroutineContext = dispatcher,
        timeSource = dispatcher.scheduler.timeSource
    )

    @Test
    fun testExportInitialSuccess() = runTest(dispatcher) {
        exporter().withShutdown { exporter ->
            mockResponseStatus = HttpStatusCode.OK
            val code = exporter.export(spans)
            assertEquals(OperationResultCode.Success, code)
            waitAndAssertExportedTelemetry(spans)
        }
    }

    @Test
    fun testExportForceFlush() = runTest {
        exporter().withShutdown { exporter ->
            val code = exporter.forceFlush()
            assertEquals(OperationResultCode.Success, code)
        }
    }

    @Test
    fun testShutdownDrainsPendingTelemetry() = runTest(dispatcher) {
        exporter().withShutdown { exporter ->
            mockResponseStatus = HttpStatusCode.OK
            serverDelayMs = 1000
            // export() waits for delivery, so start it in the background and shut down while it's pending.
            val export = async(start = CoroutineStart.UNDISPATCHED) { exporter.export(spans) }
            assertEquals(OperationResultCode.Success, exporter.shutdown())
            assertEquals(OperationResultCode.Success, export.await())
            requestBody.await()
            assertEquals(1, server.requestHistory.size)
        }
    }

    @Test
    fun testExportRetryAttempts() = runTest(dispatcher) {
        exporter().withShutdown { exporter ->
            mockResponseStatus = HttpStatusCode.OK
            serverDelayMs = 2
            val code = exporter.export(spans)
            assertEquals(OperationResultCode.Success, code)
            waitAndAssertExportedTelemetry(spans)
        }
    }

    @Test
    fun testExportNoOpOnEmpty() = runTest {
        exporter().withShutdown { exporter ->
            val code = exporter.export(emptyList())
            assertEquals(OperationResultCode.Success, code)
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
        val customExporter = fakeConfig().otlpHttpSpanExporter {
            endpoint = baseUrl
            httpClient = customClient
        }
        try {
            customExporter.export(spans)

            val headers = request.await().headers.toMap().mapValues { it.value.joinToString() }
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
    fun testOwnedHttpClientClosesAfterLastExporterShutdown() = runTest {
        HttpClientRegistry.clear()
        try {
            val firstExporter = fakeConfig().otlpHttpSpanExporter { endpoint = baseUrl }
            val secondExporter = fakeConfig().otlpHttpSpanExporter { endpoint = baseUrl }
            val sharedClient = assertNotNull(
                HttpClientRegistry.peek(requestTimeoutMs = EXPORT_REQUEST_TIMEOUT_MS)
            )
            val sharedEngine = sharedClient.engine

            assertTrue(sharedClient.coroutineContext[Job]?.isActive == true)
            firstExporter.shutdown()
            assertTrue(sharedClient.coroutineContext[Job]?.isActive == true)
            assertTrue(sharedEngine.coroutineContext[Job]?.isActive == true)
            secondExporter.shutdown()
            assertNull(
                HttpClientRegistry.peek(requestTimeoutMs = EXPORT_REQUEST_TIMEOUT_MS)
            )
            assertTrue(sharedClient.coroutineContext[Job]?.isCompleted == true)
            assertEquals(false, sharedEngine.coroutineContext[Job]?.isActive)
        } finally {
            HttpClientRegistry.clear()
        }
    }

    @Test
    fun testDefaultFactoryUsesSharedRegistryClient() = runTest {
        HttpClientRegistry.clear()
        val config = fakeConfig()
        try {
            // First exporter creation populates the registry with the default engine/client.
            val exporter1 = config.otlpHttpSpanExporter { endpoint = baseUrl }
            exporter1.withShutdown {
                val client1 = HttpClientRegistry.getOrCreate(requestTimeoutMs = EXPORT_REQUEST_TIMEOUT_MS)
                // Second exporter creation should reuse the cached client.
                val exporter2 = config.otlpHttpSpanExporter { endpoint = baseUrl }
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
        val factoryExporter = fakeConfig().otlpHttpSpanExporter {
            endpoint = baseUrl
            httpClientEngine = mockServer
        }
        try {
            val code = factoryExporter.export(spans)
            assertEquals(OperationResultCode.Success, code)
            // The DSL exporter does real IO, so shutdown must run on real time, not the test's virtual time.
            val shutdownCode = withContext(Dispatchers.Default) { factoryExporter.shutdown() }
            assertEquals(OperationResultCode.Success, shutdownCode)
            assertEquals(1, mockServer.requestHistory.size)
            assertTrue(mockServer.coroutineContext[Job]?.isActive == true)
        } finally {
            withContext(NonCancellable) {
                factoryExporter.shutdown()
                HttpClientRegistry.clear()
                mockServer.close()
            }
        }
    }

    @Test
    fun testFactoryWithZeroTimeoutAndCustomEngine() = runTest {
        val mockServer = MockEngine {
            respond(content = ByteReadChannel(""), status = HttpStatusCode.OK)
        }
        val factoryExporter = fakeConfig().otlpHttpSpanExporter {
            endpoint = baseUrl
            timeoutMs = 0
            httpClientEngine = mockServer
        }
        try {
            val code = factoryExporter.export(spans)
            assertEquals(OperationResultCode.Success, code)
            val shutdownCode = withContext(Dispatchers.Default) { factoryExporter.shutdown() }
            assertEquals(OperationResultCode.Success, shutdownCode)
            assertEquals(1, mockServer.requestHistory.size)
        } finally {
            withContext(NonCancellable) {
                factoryExporter.shutdown()
                HttpClientRegistry.clear()
                mockServer.close()
            }
        }
    }

    @Test
    fun testHttpClientRegistryIsReused() {
        val engine = httpEngineFactory.create()
        val client1 = HttpClientRegistry.getOrCreate(
            engine = engine,
            requestTimeoutMs = 30_000,
        )

        val client2 = HttpClientRegistry.getOrCreate(
            engine = engine,
            requestTimeoutMs = 30_000,
        )

        assertSame(client1, client2)
        HttpClientRegistry.clear()
        assertTrue(engine.coroutineContext[Job]?.isActive == true)
        engine.close()
    }

    @Test
    fun testHttpClientRegistryConcurrency() = runTest {
        val engine = httpEngineFactory.create()

        val clients = coroutineScope {
            (1..50).map {
                async(ioDispatcher) {
                    HttpClientRegistry.getOrCreate(
                        engine = engine,
                        requestTimeoutMs = 30_000
                    )
                }
            }.awaitAll()
        }

        assertTrue(clients.all { it === clients.first() })
        HttpClientRegistry.clear()
        engine.close()
    }

    @Test
    fun testFactoryLimitsConcurrentRequestsToOne() = runTest {
        assertFactoryConcurrency(limit = 1)
    }

    @Test
    fun testFactoryLimitsConcurrentRequestsToSix() = runTest {
        assertFactoryConcurrency(limit = 6)
    }

    private suspend fun TestScope.assertFactoryConcurrency(limit: Int) {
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
        val factoryExporter = fakeConfig().otlpHttpSpanExporter {
            endpoint = baseUrl
            maxConcurrentRequests = limit
            httpClientEngine = mockServer
        }
        try {
            val batchCount = limit + 3
            // export() waits for delivery, so start every export before opening the gate.
            val results = List(batchCount) {
                backgroundScope.async(Dispatchers.Default) { factoryExporter.export(spans) }
            }

            // Workers run on the real IO dispatcher, so wait on a real dispatcher for the
            // concurrency to reach the limit.
            withContext(Dispatchers.Default) {
                withTimeout(5_000) { reachedLimit.await() }
            }

            // No more than `limit` requests may start while the gate is shut; wait a moment and
            // assert the "exceeded" signal never fires.
            val exceeded = withContext(Dispatchers.Default) {
                withTimeoutOrNull(1_000) { exceededLimit.await() }
            }
            assertNull(exceeded)

            gate.complete(Unit)
            assertEquals(List(batchCount) { OperationResultCode.Success }, results.awaitAll())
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
                HttpClientRegistry.clear()
                mockServer.close()
            }
        }
    }

    private suspend fun waitAndAssertExportedTelemetry(telemetry: List<SpanData>) {
        val body = requestBody.await()
        val requests = server.requestHistory
        check(server.requestHistory.size == 1) {
            "Expected 1 request, got ${requests.size}"
        }
        val bytes = decodeOtlpRequestBody(requests.single(), body)
        assertContentEquals(telemetry.toProtobufByteArray(), bytes)
    }

    private fun fakeConfig(): ExportConfigDsl = object : ExportConfigDsl {
        override val clock: Clock = FakeClock()
        override val sdkErrorHandler = NoopSdkErrorHandler
    }
}
