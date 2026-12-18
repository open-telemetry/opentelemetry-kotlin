package io.opentelemetry.kotlin.export

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteReadChannel
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.logging.data.FakeLogRecordData
import io.opentelemetry.kotlin.metrics.data.FakeMetricData
import io.opentelemetry.kotlin.tracing.data.FakeSpanData
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

internal class OtlpResponseSizeTest {

    @Test
    fun testTraceResponseSizeLimit() = runTest {
        assertResponseSizeLimit(OtlpEndpoint.Traces) { it.exportTraces(listOf(FakeSpanData())) }
    }

    @Test
    fun testLogResponseSizeLimit() = runTest {
        assertResponseSizeLimit(OtlpEndpoint.Logs) { it.exportLogs(listOf(FakeLogRecordData())) }
    }

    @Test
    fun testMetricResponseSizeLimit() = runTest {
        assertResponseSizeLimit(OtlpEndpoint.Metrics) { it.exportMetrics(listOf(FakeMetricData())) }
    }

    private suspend fun assertResponseSizeLimit(
        signal: OtlpEndpoint,
        export: suspend (OtlpClient) -> OtlpResponse,
    ) {
        // A small limit exercises the boundary without allocating 4 MiB responses on every target.
        val limit = 16
        listOf(limit, limit + 1).forEach { size ->
            val errors = FakeSdkErrorHandler()
            val engine = MockEngine { respond(ByteReadChannel(ByteArray(size)), HttpStatusCode.OK) }
            val httpClient = createDefaultHttpClient(5_000, engine)
            try {
                val client = createOtlpHttpClient(errors, signal, getEnvVar = { null }) {
                    this.httpClient = httpClient
                    maxResponseBodyBytes = limit
                }

                val response = export(client)
                assertEquals(1, engine.requestHistory.size)
                if (size > limit) {
                    assertEquals(200, assertIs<OtlpResponse.ResponseTooLarge>(response).statusCode)
                    val error = errors.userCodeErrors.single()
                    assertEquals("OTLP response discarded (status=200)", error.message)
                    assertEquals("OTLP response body exceeded $limit bytes", error.cause.message)
                } else {
                    assertEquals(OtlpResponse.Success, response)
                    assertTrue(errors.errors.isEmpty())
                }
            } finally {
                httpClient.close()
                engine.close()
            }
        }
    }
}
