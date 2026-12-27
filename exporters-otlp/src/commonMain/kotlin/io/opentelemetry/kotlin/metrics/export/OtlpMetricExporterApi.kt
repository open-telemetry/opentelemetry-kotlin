package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.export.EXPORT_INITIAL_DELAY_MS
import io.opentelemetry.kotlin.export.EXPORT_MAX_ATTEMPTS
import io.opentelemetry.kotlin.export.EXPORT_MAX_ATTEMPT_INTERVAL_MS
import io.opentelemetry.kotlin.export.OtlpEndpoint
import io.opentelemetry.kotlin.export.OtlpHttpExporterConfig
import io.opentelemetry.kotlin.export.buildOtlpHttpConfig
import io.opentelemetry.kotlin.export.createOtlpHttpClient
import io.opentelemetry.kotlin.getEnvVarValue
import io.opentelemetry.kotlin.init.ExportConfigDsl

/**
 * Creates a metric exporter that sends telemetry over OTLP HTTP.
 */
@ExperimentalApi
public fun ExportConfigDsl.otlpHttpMetricExporter(
    block: (OtlpHttpMetricExporterConfigDsl.() -> Unit)? = null,
): MetricExporter = createOtlpHttpMetricExporter(
    sdkErrorHandler = sdkErrorHandler,
    block = block,
)

@OptIn(ExperimentalApi::class)
internal fun createOtlpHttpMetricExporter(
    sdkErrorHandler: SdkErrorHandler,
    getEnvVar: (String) -> String? = ::getEnvVarValue,
    block: (OtlpHttpMetricExporterConfigDsl.() -> Unit)? = null,
): OtlpHttpMetricExporter {
    val baseConfig = OtlpHttpExporterConfig()
    val metricConfig = resolveOtlpMetricConfig(
        sdkErrorHandler = sdkErrorHandler,
        baseConfig = baseConfig,
        getEnvVar = getEnvVar,
        block = block,
    )
    val config = buildOtlpHttpConfig(
        sdkErrorHandler = sdkErrorHandler,
        signal = OtlpEndpoint.Metrics,
        config = baseConfig,
        getEnvVar = getEnvVar,
    )
    val client = createOtlpHttpClient(sdkErrorHandler, config)
    return OtlpHttpMetricExporter(
        otlpClient = client,
        maxConcurrentRequests = config.exporterSettings.maxConcurrentRequests,
        temporalityPreference = metricConfig.temporalityPreference,
        defaultHistogramAggregation = metricConfig.defaultHistogramAggregation,
        defaultAggregationOverride = metricConfig.defaultAggregation,
        initialDelayMs = EXPORT_INITIAL_DELAY_MS,
        maxAttemptIntervalMs = EXPORT_MAX_ATTEMPT_INTERVAL_MS,
        maxAttempts = EXPORT_MAX_ATTEMPTS,
        sdkErrorHandler = sdkErrorHandler,
    )
}
