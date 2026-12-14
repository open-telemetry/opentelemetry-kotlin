package io.opentelemetry.kotlin.behavior

interface Exporter {
    /**
     * Console exporter.
     * */
    val console: ConsoleExporterBehavior?

    /**
     * HTTP exporter.
     * */
    val http: OtlpExporter?
}
