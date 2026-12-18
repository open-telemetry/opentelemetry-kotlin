package io.opentelemetry.kotlin.config.yaml.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.OtlpExporter
import io.opentelemetry.kotlin.behavior.metrics.OtlpHttpMetricExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.OtlpHttpMetricExporter

/**
 * Maps `meter_provider.readers.periodic.exporter.otlp_http` onto its behavior. The config file's `endpoint` is the
 * full URL, including `/v1/metrics`, so it maps to [OtlpHttpMetricExporterBehavior.signalEndpoint].
 */
@OptIn(ExperimentalApi::class)
fun OtlpHttpMetricExporter.toBehavior(): OtlpHttpMetricExporterBehavior {
    // if there are duplicate keys, the last one wins.
    // The spec says that in the case of duplicate keys, [headers] have a higher precedence.
    val headers = OtlpExporter.buildHeaderMap(headersList).orEmpty() +
        OtlpExporter.buildHeaderMap(
            headers?.joinToString(separator = ",") { pair -> "${pair.name}=${pair.value}" }
        ).orEmpty()
    return OtlpHttpMetricExporterBehavior(
        signalEndpoint = endpoint,
        timeout = timeout,
        headers = headers.ifEmpty { null },
    )
}
