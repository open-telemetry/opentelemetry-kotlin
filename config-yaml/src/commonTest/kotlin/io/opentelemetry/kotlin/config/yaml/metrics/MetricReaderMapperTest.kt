package io.opentelemetry.kotlin.config.yaml.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.metrics.MetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PeriodicMetricReaderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PushMetricExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.ConsoleMetricExporter
import io.opentelemetry.kotlin.config.schema.model.MetricReader
import io.opentelemetry.kotlin.config.schema.model.PeriodicMetricReader
import io.opentelemetry.kotlin.config.schema.model.PullMetricExporter
import io.opentelemetry.kotlin.config.schema.model.PullMetricReader
import io.opentelemetry.kotlin.config.schema.model.PushMetricExporter
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class MetricReaderMapperTest {

    @Test
    fun mapsPeriodicReaders() {
        val handler = FakeSdkErrorHandler()
        val readers = listOf(
            MetricReader(
                periodic = PeriodicMetricReader(
                    interval = 5_000,
                    timeout = 1_000,
                    maxExportBatchSizeDevelopment = 512,
                    exporter = consoleExporter,
                ),
            ),
        )
        val expected = PeriodicMetricReaderBehavior(5_000, 1_000, 512, consoleBehavior)
        assertEquals(listOf(MetricReaderBehavior(periodic = expected)), readers.toBehavior(handler))
        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun reportsPullReaders() {
        val handler = FakeSdkErrorHandler()
        val readers = listOf(MetricReader(pull = PullMetricReader(exporter = PullMetricExporter())))
        assertEquals(emptyList(), readers.toBehavior(handler))
        val warning = handler.apiMisuses.single()
        assertEquals("meter_provider.readers" to "pull", warning.api to warning.message.substringBefore(' '))
    }

    @Test
    fun dropsAReaderWithBothTypesAndSkipsOneWithNeither() {
        val handler = FakeSdkErrorHandler()
        val readers = listOf(
            MetricReader(
                periodic = PeriodicMetricReader(exporter = consoleExporter),
                pull = PullMetricReader(exporter = PullMetricExporter()),
            ),
            MetricReader(),
        )
        assertEquals(emptyList(), readers.toBehavior(handler))
        assertEquals("meter_provider.readers", handler.apiMisuses.single().api)
    }

    @Test
    fun leavesInvalidValuesUnsetWithAWarning() {
        val handler = FakeSdkErrorHandler()
        val behavior = listOf(
            MetricReader(
                periodic = PeriodicMetricReader(
                    interval = -1,
                    timeout = -1,
                    maxExportBatchSizeDevelopment = 0,
                    exporter = consoleExporter,
                ),
            ),
        ).toBehavior(handler)

        assertEquals(
            PeriodicMetricReaderBehavior(interval = 60_000, exporter = consoleBehavior),
            behavior.single().periodic,
        )
        assertEquals(
            listOf(
                "meter_provider.readers.periodic.interval",
                "meter_provider.readers.periodic.timeout",
                "meter_provider.readers.periodic.max_export_batch_size/development",
            ),
            handler.apiMisuses.map { it.api },
        )
    }

    private val consoleExporter = PushMetricExporter(console = ConsoleMetricExporter())
    private val consoleBehavior = PushMetricExporterBehavior(console = ConsoleExporterBehavior())

    @Test
    fun usesTheSchemaDefaultIntervalWhenItIsOmitted() {
        val behavior = listOf(MetricReader(periodic = PeriodicMetricReader(exporter = consoleExporter))).toBehavior()
        assertEquals(60_000, behavior.single().periodic?.interval)
    }
}
