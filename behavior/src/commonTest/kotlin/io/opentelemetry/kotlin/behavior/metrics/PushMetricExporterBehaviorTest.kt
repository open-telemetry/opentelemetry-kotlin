package io.opentelemetry.kotlin.behavior.metrics

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

internal class PushMetricExporterBehaviorTest {
    @Test
    fun everyFieldStartsUnset() {
        val exporter = PushMetricExporterBehavior()

        assertNull(exporter.console)
        assertNull(exporter.http)
    }

    @Test
    fun mergesExportersFieldByFieldAcrossLayers() {
        val console = ConsoleExporterBehavior()
        val http = OtlpHttpMetricExporterBehavior(endpoint = "https://example.com")
        val lower = PushMetricExporterBehavior(console = console)
        val higher = PushMetricExporterBehavior(http = http)

        val merged = lower.mergeWith(higher)

        assertEquals(PushMetricExporterBehavior(console = console, http = http), merged)
    }

    @Test
    fun higherLayerWinsPerExporter() {
        val lower = PushMetricExporterBehavior(
            http = OtlpHttpMetricExporterBehavior(endpoint = "https://low.example.com"),
        )
        val higher = PushMetricExporterBehavior(
            http = OtlpHttpMetricExporterBehavior(endpoint = "https://high.example.com"),
        )

        val merged = lower.mergeWith(higher)

        assertEquals("https://high.example.com", merged.http?.endpoint)
    }

    @Test
    fun unsetLayerPreservesConfiguredExporters() {
        val configured = PushMetricExporterBehavior(
            console = ConsoleExporterBehavior(),
            http = OtlpHttpMetricExporterBehavior(endpoint = "https://example.com"),
        )
        val unset = PushMetricExporterBehavior()

        val adopted = unset.mergeWith(configured)
        val preserved = configured.mergeWith(unset)

        assertEquals(configured, adopted)
        assertEquals(configured, preserved)
    }
}
