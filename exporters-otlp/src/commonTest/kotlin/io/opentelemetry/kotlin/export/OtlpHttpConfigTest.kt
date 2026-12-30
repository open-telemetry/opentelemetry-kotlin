package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class OtlpHttpConfigTest {

    @Test
    fun testRetryDefaults() {
        val handler = FakeSdkErrorHandler()
        val settings = buildOtlpHttpConfig(handler, OtlpEndpoint.Traces, { null }, block = null).exporterSettings
        assertEquals(30_000L, settings.initialRetryDelayMs)
        assertEquals(600_000L, settings.maxRetryIntervalMs)
        assertEquals(8, settings.maxAttempts)
        assertEquals(0, handler.apiMisuses.size)
    }

    @Test
    fun testInvalidRetrySettingsAreReportedIndividually() {
        for (delay in listOf(0L, -1L, Long.MAX_VALUE)) {
            val handler = FakeSdkErrorHandler()
            val settings = buildOtlpHttpConfig(handler, OtlpEndpoint.Logs, getEnvVar = { null }) {
                initialRetryDelayMs = delay
                maxRetryIntervalMs = delay
                maxAttempts = 0
            }.exporterSettings
            assertEquals(30_000L, settings.initialRetryDelayMs)
            assertEquals(600_000L, settings.maxRetryIntervalMs)
            assertEquals(8, settings.maxAttempts)
            assertEquals(3, handler.apiMisuses.size)
            for (name in listOf("initialRetryDelayMs", "maxRetryIntervalMs", "maxAttempts")) {
                assertTrue(handler.apiMisuses.any { name in it.message })
            }
        }
    }

    @Test
    fun testIntervalCapsFirstBackoffEvenWithDefaultDelay() {
        val handler = FakeSdkErrorHandler()
        val settings = buildOtlpHttpConfig(handler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            maxRetryIntervalMs = 1
            maxAttempts = 1
        }.exporterSettings
        assertEquals(1L, settings.initialRetryDelayMs)
        assertEquals(1L, settings.maxRetryIntervalMs)
        assertEquals(1, settings.maxAttempts)
        assertEquals(0, handler.apiMisuses.size)
    }

    @Test
    fun testInvalidIntervalPreservesOtherRetrySettings() {
        val handler = FakeSdkErrorHandler()
        val settings = buildOtlpHttpConfig(handler, OtlpEndpoint.Metrics, getEnvVar = { null }) {
            initialRetryDelayMs = 10
            maxRetryIntervalMs = -1
            maxAttempts = Int.MAX_VALUE
        }.exporterSettings
        assertEquals(10L, settings.initialRetryDelayMs)
        assertEquals(600_000L, settings.maxRetryIntervalMs)
        assertEquals(Int.MAX_VALUE, settings.maxAttempts)
        assertEquals(1, handler.apiMisuses.size)
    }

    @Test
    fun testInvalidMaxConcurrentRequestsFallsBackToDefault() {
        val fakeHandler = FakeSdkErrorHandler()
        val config = buildOtlpHttpConfig(fakeHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            maxConcurrentRequests = 0
        }

        assertEquals(
            DEFAULT_OTLP_HTTP_MAX_CONCURRENT_REQUESTS,
            config.exporterSettings.maxConcurrentRequests,
        )
        assertEquals(1, fakeHandler.apiMisuses.size)
    }

    @Test
    fun testValidMaxConcurrentRequestsIsPreserved() {
        val fakeHandler = FakeSdkErrorHandler()
        val config = buildOtlpHttpConfig(fakeHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            maxConcurrentRequests = 2
        }

        assertEquals(2, config.exporterSettings.maxConcurrentRequests)
        assertEquals(0, fakeHandler.apiMisuses.size)
    }

    @Test
    fun testMaxConcurrentRequestsAboveQueueCapacityFallsBackToDefault() {
        val fakeHandler = FakeSdkErrorHandler()
        val config = buildOtlpHttpConfig(fakeHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            maxConcurrentRequests = MAX_QUEUE_ENTRIES + 1
        }

        assertEquals(
            DEFAULT_OTLP_HTTP_MAX_CONCURRENT_REQUESTS,
            config.exporterSettings.maxConcurrentRequests,
        )
        assertEquals(1, fakeHandler.apiMisuses.size)
    }

    @Test
    fun testCreateOtlpHttpClientInvalidValuesFallBackToDefault() {
        val fakeHandler = FakeSdkErrorHandler()
        val createdClient = createOtlpHttpClient(fakeHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            endpoint = ""
            timeoutMs = -1
            maxRequestBodyBytes = -1
            maxConcurrentRequests = -1
        }
        assertEquals(DEFAULT_OTLP_HTTP_ENDPOINT, createdClient.baseUrl)
        assertEquals(4, fakeHandler.apiMisuses.size)
    }

    @Test
    fun testThrowingConfigBlockIsReportedAndKeepsPartialConfig() {
        val fakeHandler = FakeSdkErrorHandler()
        val createdClient = createOtlpHttpClient(fakeHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            endpoint = "$BASE_URL/partial"
            error("bad config")
        }
        assertEquals("$BASE_URL/partial", createdClient.baseUrl)
        assertEquals(1, fakeHandler.userCodeErrors.size)
    }

    @Test
    fun testEndpointEnvironmentPrecedence() {
        val values = mapOf(
            "OTEL_EXPORTER_OTLP_ENDPOINT" to "$BASE_URL/base",
            "OTEL_EXPORTER_OTLP_TRACES_ENDPOINT" to "$BASE_URL/traces",
            "OTEL_EXPORTER_OTLP_LOGS_ENDPOINT" to "$BASE_URL/logs",
            "OTEL_EXPORTER_OTLP_METRICS_ENDPOINT" to "$BASE_URL/metrics",
        )
        fun create(signal: OtlpEndpoint, block: OtlpHttpExporterConfigDsl.() -> Unit = {}) =
            createOtlpHttpClient(FakeSdkErrorHandler(), signal, values::get, block)

        assertEquals("$BASE_URL/traces", create(OtlpEndpoint.Traces).signalEndpoint)
        assertEquals("$BASE_URL/logs", create(OtlpEndpoint.Logs).signalEndpoint)
        assertEquals("$BASE_URL/metrics", create(OtlpEndpoint.Metrics).signalEndpoint)
        assertEquals(null, create(OtlpEndpoint.Traces) { endpoint = "$BASE_URL/user" }.signalEndpoint)
        assertEquals("$BASE_URL/user", create(OtlpEndpoint.Traces) { endpoint = "$BASE_URL/user" }.baseUrl)
        val genericValues = values - "OTEL_EXPORTER_OTLP_TRACES_ENDPOINT"
        val genericClient = createOtlpHttpClient(FakeSdkErrorHandler(), OtlpEndpoint.Traces, genericValues::get) {}
        assertEquals("$BASE_URL/base", genericClient.baseUrl)
        assertEquals(null, genericClient.signalEndpoint)
    }

    private companion object {
        const val BASE_URL = "http://localhost:1234"
    }
}
