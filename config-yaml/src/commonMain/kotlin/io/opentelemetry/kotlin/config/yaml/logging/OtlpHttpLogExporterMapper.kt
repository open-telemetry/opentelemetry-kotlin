package io.opentelemetry.kotlin.config.yaml.logging

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.OtlpExporter
import io.opentelemetry.kotlin.behavior.logging.OtlpHttpLogsExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.OtlpHttpExporter
import kotlin.collections.ifEmpty
import kotlin.collections.orEmpty
import kotlin.collections.plus

/**
 * Maps `logger_provider.processors.exporter.otlpHttpExporter` onto its behavior.
 */
@OptIn(ExperimentalApi::class)
fun OtlpHttpExporter.toBehavior(): OtlpHttpLogsExporterBehavior {
    // `headers` takes precedence over `headers_list` for the same name. Its values are used as they are, and an
    // entry without a value is skipped, so it cannot replace a value from `headers_list`.
    val structuredHeaders = headers.orEmpty().mapNotNull { pair -> pair.value?.let { pair.name to it } }
    val mergedHeaders = OtlpExporter.buildHeaderMap(headersList).orEmpty() + structuredHeaders
    return OtlpHttpLogsExporterBehavior(
        endpoint = endpoint,
        timeout = timeout,
        headers = mergedHeaders.ifEmpty { null },
    )
}
