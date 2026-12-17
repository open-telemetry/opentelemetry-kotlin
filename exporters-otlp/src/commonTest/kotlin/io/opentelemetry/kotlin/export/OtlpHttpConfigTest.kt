package io.opentelemetry.kotlin.export

import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals

internal class OtlpHttpConfigTest {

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
    fun testMaxResponseBodyBytesDefaultsToFourMebibytes() {
        val fakeHandler = FakeSdkErrorHandler()
        val config = buildOtlpHttpConfig(fakeHandler, OtlpEndpoint.Traces, getEnvVar = { null }, block = null)

        assertEquals(4 * 1024 * 1024, config.httpConfig.maxResponseBodyBytes)
        assertEquals(0, fakeHandler.apiMisuses.size)
    }

    @Test
    fun testInvalidMaxResponseBodyBytesFallsBackToDefault() {
        listOf(0, -1).forEach { value ->
            val fakeHandler = FakeSdkErrorHandler()
            val config = buildOtlpHttpConfig(fakeHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
                maxResponseBodyBytes = value
            }

            assertEquals(DEFAULT_MAX_RESPONSE_BODY_BYTES, config.httpConfig.maxResponseBodyBytes)
            assertEquals(1, fakeHandler.apiMisuses.size)
        }
    }

    @Test
    fun testValidMaxResponseBodyBytesIsPreserved() {
        val fakeHandler = FakeSdkErrorHandler()
        val config = buildOtlpHttpConfig(fakeHandler, OtlpEndpoint.Traces, getEnvVar = { null }) {
            maxResponseBodyBytes = 1024
        }

        assertEquals(1024, config.httpConfig.maxResponseBodyBytes)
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
            maxResponseBodyBytes = 0
            maxConcurrentRequests = -1
        }
        assertEquals(DEFAULT_OTLP_HTTP_ENDPOINT, createdClient.baseUrl)
        assertEquals(5, fakeHandler.apiMisuses.size)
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
