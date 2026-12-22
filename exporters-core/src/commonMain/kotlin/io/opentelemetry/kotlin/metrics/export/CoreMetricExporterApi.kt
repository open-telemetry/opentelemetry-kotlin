package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.init.ExportConfigDsl
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.platformLog

/**
 * Creates a composite metric exporter that calls a list of exporters in order. Each exporter is
 * guarded, so one that throws, is called after shutdown, or hangs while suspended cannot stop the
 * others from being called. An exporter that blocks its thread cannot be interrupted. Every
 * operation runs the exporters one after another, so a call can take as long as the sum of their
 * timeouts. An exporter that is passed more than once is only used once, unless it is also inside a nested
 * composite. A single exporter passed
 * here is guarded too.
 */
@ExperimentalApi
public fun ExportConfigDsl.compositeMetricExporter(vararg exporters: MetricExporter): MetricExporter {
    if (exporters.isEmpty()) {
        sdkErrorHandler.reportError(
            SdkError.ApiMisuse(
                api = "ExportConfigDsl.compositeMetricExporter",
                message = "At least one exporter must be provided",
                severity = SdkErrorSeverity.WARNING,
            )
        )
        return NoopMetricExporter
    }
    return CompositeMetricExporter(exporters.toList(), sdkErrorHandler)
}

/**
 * Creates a metric exporter that outputs metric data to stdout. The destination is configurable
 * via a parameter that defaults to [platformLog].
 *
 * This exporter is intended for debugging and learning purposes. It is not recommended for
 * production use. The output format is not standardized and can change at any time.
 */
@ExperimentalApi
public fun ExportConfigDsl.stdoutMetricExporter(
    aggregationTemporality: (InstrumentKind) -> AggregationTemporality = { AggregationTemporality.CUMULATIVE },
    defaultAggregation: (InstrumentKind) -> DefaultAggregation = { DefaultAggregation.DEFAULT },
    logger: (String) -> Unit = ::platformLog,
): MetricExporter = StdoutMetricExporter(
    sdkErrorHandler = sdkErrorHandler,
    logger = logger,
    aggregationTemporality = { kind ->
        sdkErrorHandler.guardOrDefault(
            AggregationTemporality.CUMULATIVE,
            "Failed to resolve aggregation temporality",
        ) {
            aggregationTemporality(kind)
        }
    },
    defaultAggregation = { kind ->
        sdkErrorHandler.guardOrDefault(
            DefaultAggregation.DEFAULT,
            "Failed to resolve default aggregation",
        ) {
            defaultAggregation(kind)
        }
    },
)
