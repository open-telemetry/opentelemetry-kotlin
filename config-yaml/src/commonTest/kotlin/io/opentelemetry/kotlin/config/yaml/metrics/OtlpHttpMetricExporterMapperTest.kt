package io.opentelemetry.kotlin.config.yaml.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.metrics.OtlpHttpMetricExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.NameStringValuePair
import io.opentelemetry.kotlin.config.schema.model.OtlpHttpMetricExporter
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalApi::class)
internal class OtlpHttpMetricExporterMapperTest {

    @Test
    fun mapsEndpointAsTheFullMetricsUrl() {
        val exporter = OtlpHttpMetricExporter(
            endpoint = "http://localhost:4318/v1/metrics",
            timeout = 10_000,
            headersList = "key=value",
        )
        assertEquals(
            OtlpHttpMetricExporterBehavior(
                signalEndpoint = "http://localhost:4318/v1/metrics",
                timeout = 10_000,
                headers = mapOf("key" to "value"),
            ),
            exporter.toBehavior(),
        )
    }

    @Test
    fun headersOverrideHeadersListKeepCommasAndSkipEntriesWithoutAValue() {
        val exporter = OtlpHttpMetricExporter(
            headersList = "key=fromList,other=fromList",
            headers = listOf(
                NameStringValuePair("key", null),
                NameStringValuePair("other", "fromHeaders"),
                NameStringValuePair("accept", "a,b"),
            ),
        )
        assertEquals(
            OtlpHttpMetricExporterBehavior(headers = mapOf("key" to "fromList", "other" to "fromHeaders", "accept" to "a,b")),
            exporter.toBehavior(),
        )
    }

    @Test
    fun leavesANegativeTimeoutUnsetWithAWarning() {
        val handler = FakeSdkErrorHandler()
        assertEquals(
            OtlpHttpMetricExporterBehavior(),
            OtlpHttpMetricExporter(timeout = -1).toBehavior(handler),
        )
        assertEquals(
            "meter_provider.readers.periodic.exporter.otlp_http.timeout",
            handler.apiMisuses.single().api,
        )
    }
}
