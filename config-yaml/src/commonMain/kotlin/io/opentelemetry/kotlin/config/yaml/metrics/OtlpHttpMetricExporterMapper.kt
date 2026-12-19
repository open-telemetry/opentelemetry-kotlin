package io.opentelemetry.kotlin.config.yaml.metrics

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.behavior.OtlpExporter
import io.opentelemetry.kotlin.behavior.metrics.OtlpHttpMetricExporterBehavior
import io.opentelemetry.kotlin.config.schema.model.OtlpHttpMetricExporter
import io.opentelemetry.kotlin.config.yaml.nonNegativeOrWarn
import io.opentelemetry.kotlin.error.NoopSdkErrorHandler
import io.opentelemetry.kotlin.error.SdkErrorHandler

/**
 * Maps `meter_provider.readers.periodic.exporter.otlp_http` onto its behavior. The config file's `endpoint` is the
 * full URL, including `/v1/metrics`, so it maps to [OtlpHttpMetricExporterBehavior.signalEndpoint]. A negative
 * `timeout` is left unset and reported to [sdkErrorHandler].
 */
@OptIn(ExperimentalApi::class)
fun OtlpHttpMetricExporter.toBehavior(
    sdkErrorHandler: SdkErrorHandler = NoopSdkErrorHandler,
): OtlpHttpMetricExporterBehavior {
    // `headers` takes precedence over `headers_list` for the same name. Its values are used as they are, and an
    // entry without a value is skipped, so it cannot replace a value from `headers_list`.
    val structuredHeaders = headers.orEmpty().mapNotNull { pair -> pair.value?.let { pair.name to it } }
    val mergedHeaders = OtlpExporter.buildHeaderMap(headersList).orEmpty() + structuredHeaders
    return OtlpHttpMetricExporterBehavior(
        signalEndpoint = endpoint,
        timeout = sdkErrorHandler.nonNegativeOrWarn("$KEY.timeout", timeout),
        headers = mergedHeaders.ifEmpty { null },
    )
}

private const val KEY = "meter_provider.readers.periodic.exporter.otlp_http"
