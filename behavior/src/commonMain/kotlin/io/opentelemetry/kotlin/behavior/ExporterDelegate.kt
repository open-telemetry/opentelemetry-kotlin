package io.opentelemetry.kotlin.behavior

data class ExporterDelegate<T : OtlpExporter>(
    override val console: ConsoleExporterBehavior? = null,
    override val http: T? = null
) : Exporter
