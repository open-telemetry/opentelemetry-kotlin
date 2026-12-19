package io.opentelemetry.kotlin.config.yaml.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.metrics.MeterProviderBehavior
import io.opentelemetry.kotlin.behavior.metrics.PushMetricExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.ConsoleMetricExporter
import io.opentelemetry.kotlin.config.schema.model.ExemplarFilter
import io.opentelemetry.kotlin.config.schema.model.MeterProvider
import io.opentelemetry.kotlin.config.schema.model.MetricReader
import io.opentelemetry.kotlin.config.schema.model.OtlpGrpcMetricExporter
import io.opentelemetry.kotlin.config.schema.model.PeriodicMetricReader
import io.opentelemetry.kotlin.config.schema.model.PushMetricExporter
import io.opentelemetry.kotlin.config.schema.model.View
import io.opentelemetry.kotlin.config.schema.model.ViewSelector
import io.opentelemetry.kotlin.config.schema.model.ViewStream
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import io.opentelemetry.kotlin.metrics.ExemplarFilter as SdkExemplarFilter

@OptIn(ExperimentalApi::class)
internal class MeterProviderMapperTest {

    @Test
    fun mapsEveryExemplarFilter() {
        val expected = mapOf(
            ExemplarFilter.ALWAYS_ON to SdkExemplarFilter.ALWAYS_ON,
            ExemplarFilter.ALWAYS_OFF to SdkExemplarFilter.ALWAYS_OFF,
            ExemplarFilter.TRACE_BASED to SdkExemplarFilter.TRACE_BASED,
        )
        assertEquals(ExemplarFilter.entries.toSet(), expected.keys)
        expected.forEach { (filter, sdkFilter) ->
            assertEquals(sdkFilter, MeterProvider(readers = emptyList(), exemplarFilter = filter).toBehavior().exemplarFilter)
        }
    }

    @Test
    fun anEmptyReaderListStaysEmpty() {
        assertEquals(MeterProviderBehavior(readers = emptyList()), MeterProvider(readers = emptyList()).toBehavior())
    }

    @Test
    fun reportsViews() {
        val handler = FakeSdkErrorHandler()
        MeterProvider(
            readers = emptyList(),
            views = listOf(View(selector = ViewSelector(instrumentName = "x"), stream = ViewStream())),
        ).toBehavior(handler)
        val warning = handler.apiMisuses.single()
        assertEquals("meter_provider" to "views", warning.api to warning.message.substringBefore(' '))
    }

    @Test
    fun aThrowingErrorHandlerDoesNotStopMapping() {
        val config = MeterProvider(
            readers = listOf(
                MetricReader(
                    periodic = PeriodicMetricReader(
                        interval = -1,
                        exporter = PushMetricExporter(console = ConsoleMetricExporter(), otlpGrpc = OtlpGrpcMetricExporter()),
                    ),
                ),
            ),
        )

        val behavior = config.toBehavior { error("boom") }

        assertEquals(
            PushMetricExporterBehavior(console = ConsoleExporterBehavior()),
            behavior.readers?.single()?.periodic?.exporter,
        )
    }
}
