package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.export.MutableShutdownState
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.DoublePoint
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramData
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramPoint
import io.opentelemetry.kotlin.metrics.data.GaugeData
import io.opentelemetry.kotlin.metrics.data.HistogramData
import io.opentelemetry.kotlin.metrics.data.HistogramPoint
import io.opentelemetry.kotlin.metrics.data.LongPoint
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.data.PointData
import io.opentelemetry.kotlin.metrics.data.SumData
import io.opentelemetry.kotlin.metrics.instrument.InstrumentKind
import io.opentelemetry.kotlin.platformLog

/**
 * A [MetricExporter] that outputs metric data to stdout.
 *
 * This exporter is intended for debugging and learning purposes. It is not recommended for
 * production use. The output format is not standardized and can change at any time.
 */
internal class StdoutMetricExporter(
    private val sdkErrorHandler: SdkErrorHandler,
    private val logger: (String) -> Unit = ::platformLog,
    private val aggregationTemporality: (InstrumentKind) -> AggregationTemporality,
    private val defaultAggregation: (InstrumentKind) -> DefaultAggregation,
) : MetricExporter {

    private val shutdownState = MutableShutdownState()

    override fun aggregationTemporality(instrumentKind: InstrumentKind): AggregationTemporality =
        aggregationTemporality.invoke(instrumentKind)

    override fun defaultAggregation(instrumentKind: InstrumentKind): DefaultAggregation =
        defaultAggregation.invoke(instrumentKind)

    override suspend fun export(telemetry: List<MetricData>): OperationResultCode =
        shutdownState.ifActive {
            val failures = telemetry.count { metric ->
                !sdkErrorHandler.guardOrDefault(false, "Failed to write metric to stdout") {
                    logger(formatMetric(metric))
                    true
                }
            }
            if (failures == 0) {
                OperationResultCode.Success
            } else {
                OperationResultCode.Failure
            }
        }

    override suspend fun forceFlush(): OperationResultCode = OperationResultCode.Success

    override suspend fun shutdown(): OperationResultCode =
        shutdownState.shutdown {
            OperationResultCode.Success
        }

    private fun formatMetric(metric: MetricData): String = buildString {
        append("Metric: ")
        append(metric.name)
        metric.unit?.let {
            append(" (")
            append(it)
            append(")")
        }
        appendLine()

        metric.description?.let {
            append("  Description: ")
            appendLine(it)
        }

        when (val data = metric.data) {
            is GaugeData -> {
                appendLine("  Type: Gauge")
            }
            is SumData -> {
                append("  Type: Sum (monotonic=")
                append(data.isMonotonic)
                append(", temporality=")
                append(data.aggregationTemporality)
                appendLine(")")
            }
            is HistogramData -> {
                append("  Type: Histogram (temporality=")
                append(data.aggregationTemporality)
                appendLine(")")
            }
            is ExponentialHistogramData -> {
                append("  Type: ExponentialHistogram (temporality=")
                append(data.aggregationTemporality)
                appendLine(")")
            }
        }

        if (metric.data.points.isNotEmpty()) {
            appendLine("  Points:")
            metric.data.points.forEach { point ->
                formatPoint(point)
            }
        }

        if (metric.resource.attributes.isNotEmpty()) {
            appendLine("  Resource:")
            metric.resource.attributes.forEach { (key, value) ->
                append("    ")
                append(key)
                append(": ")
                appendLine(value)
            }
        }

        append("  InstrumentationScope: ")
        append(metric.instrumentationScopeInfo.name)
        metric.instrumentationScopeInfo.version?.let {
            append(" (")
            append(it)
            append(")")
        }
        appendLine()
    }

    private fun StringBuilder.formatPoint(point: PointData) {
        append("    - ")
        when (point) {
            is LongPoint -> {
                append("value=")
                append(point.value)
            }
            is DoublePoint -> {
                append("value=")
                append(point.value)
            }
            is HistogramPoint -> {
                append("count=")
                append(point.count)
                append(", sum=")
                append(point.sum)
            }
            is ExponentialHistogramPoint -> {
                append("count=")
                append(point.count)
                append(", sum=")
                append(point.sum)
                append(", scale=")
                append(point.scale)
            }
        }
        append(", startEpochNanos=")
        append(point.startEpochNanos)
        append(", epochNanos=")
        appendLine(point.epochNanos)
        if (point.attributes.isNotEmpty()) {
            append("      attributes=")
            appendLine(point.attributes)
        }
    }
}
