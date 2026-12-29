package io.opentelemetry.kotlin.behavior.metrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class OtlpHttpMetricExporterBehaviorTest {

    @Test
    fun everyFieldStartsUnset() {
        val httpExporter = OtlpHttpMetricExporterBehavior()

        assertNull(httpExporter.endpoint)
        assertNull(httpExporter.signalEndpoint)
        assertNull(httpExporter.timeout)
        assertNull(httpExporter.headers)
    }

    @Test
    fun higherLayerReplacesBothEndpoints() {
        val lower = OtlpHttpMetricExporterBehavior(
            endpoint = "https://old.example",
            signalEndpoint = "https://old.example/metrics",
        )
        val higher = OtlpHttpMetricExporterBehavior(
            endpoint = "https://new.example",
            signalEndpoint = "https://new.example/custom",
        )

        val merged = lower.mergeWith(higher)

        assertEquals(higher, merged)
    }

    @Test
    fun preservesUnsetFieldsAndMergesHeaders() {
        val lower = OtlpHttpMetricExporterBehavior(
            endpoint = "https://collector.example",
            signalEndpoint = "https://metrics.example/custom",
            timeout = 1000,
            headers = mapOf("token" to "old", "keep" to "value"),
        )
        val higher = OtlpHttpMetricExporterBehavior(timeout = 0, headers = mapOf("token" to "new"))

        val merged = lower.mergeWith(higher)

        assertEquals(lower.endpoint, merged.endpoint)
        assertEquals(lower.signalEndpoint, merged.signalEndpoint)
        assertEquals(0L, merged.timeout)
        assertEquals(mapOf("token" to "new", "keep" to "value"), merged.headers)
    }
}
