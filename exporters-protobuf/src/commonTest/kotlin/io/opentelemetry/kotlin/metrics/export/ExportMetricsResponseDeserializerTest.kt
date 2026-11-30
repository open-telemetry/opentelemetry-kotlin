package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.export.OtlpPartialSuccess
import io.opentelemetry.kotlin.proto.collector.metrics.v1.ExportMetricsPartialSuccess
import io.opentelemetry.kotlin.proto.collector.metrics.v1.ExportMetricsServiceResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExportMetricsResponseDeserializerTest {

    @Test
    fun testNoPartialSuccess() {
        val response = ExportMetricsServiceResponse(partial_success = null)
        val bytes = ExportMetricsServiceResponse.ADAPTER.encode(response)
        assertNull(bytes.deserializeMetricPartialSuccess())
        assertNull(bytes.deserializeMetricErrorMessage())
    }

    @Test
    fun testEmptyPartialSuccess() {
        val response = ExportMetricsServiceResponse(
            partial_success = ExportMetricsPartialSuccess(rejected_data_points = 0L, error_message = "")
        )
        val bytes = ExportMetricsServiceResponse.ADAPTER.encode(response)
        assertNull(bytes.deserializeMetricPartialSuccess())
        assertNull(bytes.deserializeMetricErrorMessage())
    }

    @Test
    fun testWithPartialSuccess() {
        val response = ExportMetricsServiceResponse(
            partial_success = ExportMetricsPartialSuccess(
                rejected_data_points = 12L,
                error_message = "dropped points"
            )
        )
        val bytes = ExportMetricsServiceResponse.ADAPTER.encode(response)
        assertEquals(OtlpPartialSuccess(12L, "dropped points"), bytes.deserializeMetricPartialSuccess())
        assertEquals("dropped points", bytes.deserializeMetricErrorMessage())
    }

    @Test
    fun testInvalidBytes() {
        val bytes = byteArrayOf(0x01, 0x02, 0x7F, -0x01)
        assertNull(bytes.deserializeMetricPartialSuccess())
        assertNull(bytes.deserializeMetricErrorMessage())
    }
}
