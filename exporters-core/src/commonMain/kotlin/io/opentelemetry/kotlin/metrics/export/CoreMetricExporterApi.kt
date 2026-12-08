package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.ExperimentalApi
import io.opentelemetry.kotlin.error.SdkError
import io.opentelemetry.kotlin.error.SdkErrorSeverity
import io.opentelemetry.kotlin.error.reportError
import io.opentelemetry.kotlin.init.ExportConfigDsl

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
