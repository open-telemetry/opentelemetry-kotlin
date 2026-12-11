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
}
