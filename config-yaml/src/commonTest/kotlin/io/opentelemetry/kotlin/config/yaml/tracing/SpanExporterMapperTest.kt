package io.opentelemetry.kotlin.config.yaml.tracing

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.OtlpHttpSpanExporterBehavior
import io.opentelemetry.kotlin.behavior.tracing.SpanExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.ConsoleExporter
import io.opentelemetry.kotlin.config.schema.model.ExperimentalOtlpFileExporter
import io.opentelemetry.kotlin.config.schema.model.OtlpGrpcExporter
import io.opentelemetry.kotlin.config.schema.model.OtlpHttpExporter
import io.opentelemetry.kotlin.config.schema.model.SpanExporter
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class SpanExporterMapperTest {

    @Test
    fun unsetIfNoMappedFields() {
        assertEquals(
            SpanExporterBehavior(),
            SpanExporter().toBehavior()
        )
    }

    @Test
    fun mapsSpanExporters() {
        val exporter = SpanExporter(
            console = ConsoleExporter(),
            otlpHttp = OtlpHttpExporter(
                endpoint = "http://localhost:4317",
                timeout = 10_000,
                headersList = "key=value",
            )
        )
        assertEquals(
            SpanExporterBehavior(
                console = ConsoleExporterBehavior(),
                http = OtlpHttpSpanExporterBehavior(
                    endpoint = "http://localhost:4317",
                    timeout = 10_000,
                    headers = mapOf("key" to "value"),
                )
            ),
            exporter.toBehavior(),
        )
    }

    @Test
    fun reportsUnsupportedExporters() {
        val handler = FakeSdkErrorHandler()
        val exporter = SpanExporter(
            console = ConsoleExporter(),
            otlpGrpc = OtlpGrpcExporter(),
            otlpFileDevelopment = ExperimentalOtlpFileExporter(),
        )
        assertEquals(SpanExporterBehavior(console = ConsoleExporterBehavior()), exporter.toBehavior(handler))
        assertEquals(
            listOf("otlp_grpc", "otlp_file/development"),
            handler.apiMisuses.map { it.message.substringBefore(' ') },
        )
        assertTrue(handler.apiMisuses.all { it.api == "tracer_provider.processors.exporter" })
    }

    @Test
    fun supportedExportersReportNothing() {
        val handler = FakeSdkErrorHandler()
        SpanExporter(console = ConsoleExporter()).toBehavior(handler)
        assertTrue(handler.errors.isEmpty())
    }
}
