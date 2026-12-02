package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.error.SdkErrorHandler
import io.opentelemetry.kotlin.error.guardOrDefault
import io.opentelemetry.kotlin.export.MutableShutdownState
import io.opentelemetry.kotlin.export.OperationResultCode
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.DoublePoint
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
 * Note: This exporter is intended for debugging and learning purposes. It is not recommended
 * for production use. The output format is not standardized and can change at any time.
 */
internal class StdoutMetricExporter(
    private val sdkErrorHandler: SdkErrorHandler,
    private val logger: (String) -> Unit = ::platformLog,
    private val temporalitySelector: (InstrumentKind) -> AggregationTemporality = { AggregationTemporality.CUMULATIVE },
) : MetricExporter {

    private val shutdownState = MutableShutdownState()

    override val temporality: (InstrumentKind) -> AggregationTemporality = { kind ->
        sdkErrorHandler.guardOrDefault(
            AggregationTemporality.CUMULATIVE,
            "Failed to determine aggregation temporality",
        ) {
            temporalitySelector(kind)
        }
    }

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

    /**
     * Formats a [MetricData] into a human-readable string representation.
     */
    internal fun formatMetric(metric: MetricData): String = buildString {
        append("Metric: ")
        append(metric.name)
        metric.unit?.let {
            append(" [")
            append(it)
            append("]")
        }
        appendLine()

        metric.description?.let {
            append("  Description: ")
            appendLine(it)
        }

        append("  Resource: ")
        appendLine(metric.resource.attributes)

        append("  InstrumentationScope: ")
        appendLine(metric.instrumentationScopeInfo.name)

        appendLine("  Data:")
        when (val data = metric.data) {
            is SumData<*> -> {
                append("    Type: Sum (monotonic=")
                append(data.isMonotonic)
                append(", temporality=")
                append(data.aggregationTemporality)
                appendLine(")")
                data.points.forEach { point ->
                    append("    Point: ")
                    appendPoint(point)
                    appendLine()
                }
            }
            is GaugeData<*> -> {
                appendLine("    Type: Gauge")
                data.points.forEach { point ->
                    append("    Point: ")
                    appendPoint(point)
                    appendLine()
                }
            }
            is HistogramData -> {
                append("    Type: Histogram (temporality=")
                append(data.aggregationTemporality)
                appendLine(")")
                data.points.forEach { point ->
                    append("    Point: ")
                    append("count=")
                    append(point.count)
                    point.sum?.let { append(", sum=").append(it) }
                    point.min?.let { append(", min=").append(it) }
                    point.max?.let { append(", max=").append(it) }
                    if (point.boundaries.isNotEmpty()) {
                        append(", boundaries=")
                        append(point.boundaries)
                        append(", counts=")
                        append(point.counts)
                    }
                    if (point.attributes.isNotEmpty()) {
                        append(", attributes=")
                        append(point.attributes)
                    }
                    append(", startEpochNanos=")
                    append(point.startEpochNanos)
                    append(", epochNanos=")
                    append(point.epochNanos)
                    appendLine()
                }
            }
            else -> {
                when (data) {
                    is ExponentialHistogramData -> {
                        append("    Type: ExponentialHistogram (temporality=")
                        append(data.aggregationTemporality)
                        appendLine(")")
                        data.points.forEach { point ->
                            append("    Point: ")
                            append("count=")
                            append(point.count)
                            point.sum?.let { append(", sum=").append(it) }
                            point.min?.let { append(", min=").append(it) }
                            point.max?.let { append(", max=").append(it) }
                            append(", scale=")
                            append(point.scale)
                            append(", zeroCount=")
                            append(point.zeroCount)
                            append(", zeroThreshold=")
                            append(point.zeroThreshold)
                            if (point.positiveBuckets.bucketCounts.isNotEmpty()) {
                                append(", positiveBuckets=(offset=")
                                append(point.positiveBuckets.offset)
                                append(", counts=")
                                append(point.positiveBuckets.bucketCounts)
                                append(")")
                            }
                            if (point.negativeBuckets.bucketCounts.isNotEmpty()) {
                                append(", negativeBuckets=(offset=")
                                append(point.negativeBuckets.offset)
                                append(", counts=")
                                append(point.negativeBuckets.bucketCounts)
                                append(")")
                            }
                            if (point.attributes.isNotEmpty()) {
                                append(", attributes=")
                                append(point.attributes)
                            }
                            append(", startEpochNanos=")
                            append(point.startEpochNanos)
                            append(", epochNanos=")
                            append(point.epochNanos)
                            appendLine()
                        }
                    }
                    else -> {
                        append("    Type: ")
                        appendLine(data::class.simpleName ?: "Unknown")
                        data.points.forEach { point ->
                            append("    Point: ")
                            appendPoint(point)
                            appendLine()
                        }
                    }
                }
            }
        }
    }.trimEnd()

    private fun StringBuilder.appendPoint(point: PointData) {
        when (point) {
            is LongPoint -> append("value=").append(point.value)
            is DoublePoint -> append("value=").append(point.value)
            else -> append("point=").append(point)
        }
        if (point.attributes.isNotEmpty()) {
            append(", attributes=").append(point.attributes)
        }
        append(", startEpochNanos=").append(point.startEpochNanos)
        append(", epochNanos=").append(point.epochNanos)
    }
}
