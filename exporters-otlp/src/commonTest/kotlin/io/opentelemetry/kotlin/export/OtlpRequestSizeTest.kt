package io.opentelemetry.kotlin.export

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.logging.data.FakeLogRecordData
import io.opentelemetry.kotlin.logging.export.toProtobufByteArray
import io.opentelemetry.kotlin.metrics.data.FakeMetricData
import io.opentelemetry.kotlin.metrics.export.toProtobufByteArray
import io.opentelemetry.kotlin.tracing.data.FakeSpanData
import io.opentelemetry.kotlin.tracing.export.toProtobufByteArray
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class OtlpRequestSizeTest {

    @Test
    fun testTraceRequestSizeLimit() = runTest {
        val spans = listOf(FakeSpanData(name = "a".repeat(1024)))
        assertRequestSizeLimit(spans.toProtobufByteArray().size) { it.exportTraces(spans) }
    }

    @Test
    fun testLogRequestSizeLimit() = runTest {
        val logs = listOf(FakeLogRecordData(body = "a".repeat(1024)))
        assertRequestSizeLimit(logs.toProtobufByteArray().size) { it.exportLogs(logs) }
    }

    @Test
    fun testMetricRequestSizeLimit() = runTest {
        val metrics = listOf(FakeMetricData(description = "a".repeat(1024)))
        assertRequestSizeLimit(metrics.toProtobufByteArray().size) { it.exportMetrics(metrics) }
    }

    private suspend fun assertRequestSizeLimit(
        bodySize: Int,
        export: suspend (OtlpClient) -> OtlpResponse,
    ) {
        // Small limits exercise the boundary without allocating 64 MiB payloads on every target.
        listOf(bodySize - 1, bodySize, bodySize + 1).forEach { limit ->
            val errors = FakeSdkErrorHandler()
            var headerCalls = 0
            val engine = MockEngine { respond("", HttpStatusCode.OK) }
            val httpClient = createDefaultHttpClient(5_000, engine)
            try {
                val client = createOtlpHttpClient(errors, OtlpEndpoint.Traces, getEnvVar = { null }) {
                    this.httpClient = httpClient
                    headers = {
                        headerCalls++
                        emptyMap()
                    }
                    maxRequestBodyBytes = limit
                }

                val response = export(client)
                if (limit < bodySize) {
                    assertEquals(OtlpResponse.RequestTooLarge, response)
                    assertEquals(0, engine.requestHistory.size)
                    assertEquals(0, headerCalls)
                    val error = errors.userCodeErrors.single()
                    assertEquals("OTLP request discarded", error.message)
                    assertEquals(
                        "OTLP request body exceeded $limit bytes (size=$bodySize)",
                        error.cause.message,
                    )
                } else {
                    assertEquals(OtlpResponse.Success, response)
                    assertEquals(1, engine.requestHistory.size)
                    assertEquals(1, headerCalls)
                    assertTrue(errors.errors.isEmpty())
                }
            } finally {
                httpClient.close()
                engine.close()
            }
        }
    }
}
