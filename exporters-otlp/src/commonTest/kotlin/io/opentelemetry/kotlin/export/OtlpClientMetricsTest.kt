package io.opentelemetry.kotlin.export

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import io.opentelemetry.kotlin.metrics.data.Data
import io.opentelemetry.kotlin.metrics.data.ExemplarData
import io.opentelemetry.kotlin.metrics.data.GaugeData
import io.opentelemetry.kotlin.metrics.data.LongPoint
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.export.toProtobufByteArray
import io.opentelemetry.kotlin.proto.collector.metrics.v1.ExportMetricsPartialSuccess
import io.opentelemetry.kotlin.proto.collector.metrics.v1.ExportMetricsServiceRequest
import io.opentelemetry.kotlin.proto.collector.metrics.v1.ExportMetricsServiceResponse
import io.opentelemetry.kotlin.resource.FakeResource
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

internal class OtlpClientMetricsTest {

    private val baseUrl = "http://localhost:1234"
    private lateinit var client: OtlpClient
    private lateinit var server: MockEngine
    private var mockResponseStatus: HttpStatusCode = HttpStatusCode.OK
    private var mockResponseBody: ByteArray = ByteArray(0)
    private var requestBody: ByteArray = ByteArray(0)

    @BeforeTest
    fun setUp() {
        server = MockEngine { request ->
            requestBody = request.body.toByteArray()
            respond(
                content = mockResponseBody,
                status = mockResponseStatus,
                headers = headersOf(HttpHeaders.ContentType, "application/x-protobuf"),
            )
        }
        client = OtlpClient(
            baseUrl = baseUrl,
            transport = KtorOtlpHttpTransport(createDefaultHttpClient(250L, server)),
            sdkErrorHandler = FakeSdkErrorHandler(),
        )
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
            override val exemplars: List<ExemplarData> = emptyList()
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

        val response = client.exportMetrics(metrics)
        assertEquals(200, response.statusCode)

        val request = server.requestHistory.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("$baseUrl/v1/metrics", request.url.toString())

        val bytes = decodeOtlpRequestBody(request, requestBody)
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
        val response = client.exportMetrics(emptyList())
        val partialSuccess = assertIs<OtlpResponse.PartialSuccess>(response)
        assertEquals(200, partialSuccess.statusCode)
        assertEquals(3L, partialSuccess.rejectedCount)
        assertEquals("some metrics rejected", partialSuccess.errorMessage)
    }
}
