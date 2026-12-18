package io.opentelemetry.kotlin.config.yaml.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.metrics.OtlpHttpMetricExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.NameStringValuePair
import io.opentelemetry.kotlin.config.schema.model.OtlpHttpMetricExporter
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
    fun headersHaveHigherPriorityThanHeadersList() {
        val exporter = OtlpHttpMetricExporter(
            headersList = "key=value2",
            headers = listOf(NameStringValuePair("key", "value")),
        )
        assertEquals(
            OtlpHttpMetricExporterBehavior(headers = mapOf("key" to "value")),
            exporter.toBehavior(),
        )
    }
}
