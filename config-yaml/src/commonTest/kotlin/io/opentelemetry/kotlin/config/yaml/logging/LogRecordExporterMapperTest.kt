package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.behavior.ConsoleExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.LogRecordExporterBehavior
import io.opentelemetry.kotlin.behavior.logging.OtlpHttpLogsExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.ConsoleExporter
import io.opentelemetry.kotlin.config.schema.model.ExperimentalOtlpFileExporter
import io.opentelemetry.kotlin.config.schema.model.LogRecordExporter
import io.opentelemetry.kotlin.config.schema.model.OtlpGrpcExporter
import io.opentelemetry.kotlin.config.schema.model.OtlpHttpExporter
import io.opentelemetry.kotlin.error.FakeSdkErrorHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class LogRecordExporterMapperTest {
    @Test
    fun mapsExporter() {
        val exporter = LogRecordExporter(
            console = ConsoleExporter(),
            otlpHttp = OtlpHttpExporter(
                endpoint = "http://localhost:3000/logs",
                timeout = 10_000,
                headersList = "key=value"
            )
        )
        assertEquals(
            LogRecordExporterBehavior(
                console = ConsoleExporterBehavior(),
                http = OtlpHttpLogsExporterBehavior(
                    endpoint = "http://localhost:3000/logs",
                    timeout = 10_000,
                    headers = mapOf("key" to "value")
                )
            ),
            exporter.toBehavior(),
        )
    }

    @Test
    fun unsetIfNoMappedFields() {
        assertEquals(LogRecordExporterBehavior(), LogRecordExporter().toBehavior())
    }

    @Test
    fun reportsUnsupportedExporters() {
        val handler = FakeSdkErrorHandler()
        val exporter = LogRecordExporter(
            console = ConsoleExporter(),
            otlpGrpc = OtlpGrpcExporter(),
            otlpFileDevelopment = ExperimentalOtlpFileExporter(),
        )
        assertEquals(LogRecordExporterBehavior(console = ConsoleExporterBehavior()), exporter.toBehavior(handler))
        assertEquals(
            listOf("otlp_grpc", "otlp_file/development"),
            handler.apiMisuses.map { it.message.substringBefore(' ') },
        )
        assertTrue(handler.apiMisuses.all { it.api == "logger_provider.processors.exporter" })
    }

    @Test
    fun supportedExportersReportNothing() {
        val handler = FakeSdkErrorHandler()
        LogRecordExporter(console = ConsoleExporter()).toBehavior(handler)
        assertTrue(handler.errors.isEmpty())
    }
}
