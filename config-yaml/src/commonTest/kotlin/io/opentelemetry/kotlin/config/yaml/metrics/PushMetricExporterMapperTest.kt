package io.opentelemetry.kotlin.config.yaml.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.metrics.OtlpHttpMetricExporterBehavior
import io.opentelemetry.kotlin.behavior.metrics.PushMetricExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.ConsoleMetricExporter
import io.opentelemetry.kotlin.config.schema.model.ExperimentalOtlpFileMetricExporter
import io.opentelemetry.kotlin.config.schema.model.OtlpGrpcMetricExporter
import io.opentelemetry.kotlin.config.schema.model.OtlpHttpMetricExporter
import io.opentelemetry.kotlin.config.schema.model.PushMetricExporter
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalApi::class)
internal class PushMetricExporterMapperTest {

    @Test
    fun mapsConsoleAndOtlpHttp() {
        val handler = FakeSdkErrorHandler()
        val exporter = PushMetricExporter(
            console = ConsoleMetricExporter(),
            otlpHttp = OtlpHttpMetricExporter(endpoint = "http://collector:4318/v1/metrics"),
        )
        assertEquals(
            PushMetricExporterBehavior(
                console = ConsoleExporterBehavior(),
                http = OtlpHttpMetricExporterBehavior(signalEndpoint = "http://collector:4318/v1/metrics"),
            ),
            exporter.toBehavior(handler),
        )
        assertTrue(handler.errors.isEmpty())
    }

    @Test
    fun reportsUnsupportedExportersOneByOne() {
        val handler = FakeSdkErrorHandler()
        val exporter = PushMetricExporter(
            console = ConsoleMetricExporter(),
            otlpGrpc = OtlpGrpcMetricExporter(),
            otlpFileDevelopment = ExperimentalOtlpFileMetricExporter(),
        )
        assertEquals(PushMetricExporterBehavior(console = ConsoleExporterBehavior()), exporter.toBehavior(handler))
        assertEquals(
            listOf("otlp_grpc", "otlp_file/development"),
            handler.apiMisuses.map { it.message.substringBefore(' ') },
        )
        assertTrue(handler.apiMisuses.all { it.api == "meter_provider.readers.periodic.exporter" })
    }
}
