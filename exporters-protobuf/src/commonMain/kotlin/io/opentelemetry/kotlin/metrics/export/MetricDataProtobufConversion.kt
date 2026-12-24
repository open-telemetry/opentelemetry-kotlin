package io.opentelemetry.kotlin.metrics.export

import io.opentelemetry.kotlin.export.conversion.createKeyValues
import io.opentelemetry.kotlin.export.conversion.toIdByteString
import io.opentelemetry.kotlin.metrics.data.AggregationTemporality
import io.opentelemetry.kotlin.metrics.data.DoubleExemplarData
import io.opentelemetry.kotlin.metrics.data.DoublePoint
import io.opentelemetry.kotlin.metrics.data.ExemplarData
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramBuckets
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramData
import io.opentelemetry.kotlin.metrics.data.ExponentialHistogramPoint
import io.opentelemetry.kotlin.metrics.data.GaugeData
import io.opentelemetry.kotlin.metrics.data.HistogramData
import io.opentelemetry.kotlin.metrics.data.HistogramPoint
import io.opentelemetry.kotlin.metrics.data.LongExemplarData
import io.opentelemetry.kotlin.metrics.data.LongPoint
import io.opentelemetry.kotlin.metrics.data.MetricData
import io.opentelemetry.kotlin.metrics.data.SumData
import io.opentelemetry.kotlin.proto.metrics.v1.AggregationTemporality.AGGREGATION_TEMPORALITY_CUMULATIVE
import io.opentelemetry.kotlin.proto.metrics.v1.AggregationTemporality.AGGREGATION_TEMPORALITY_DELTA
import io.opentelemetry.kotlin.proto.metrics.v1.Exemplar
import io.opentelemetry.kotlin.proto.metrics.v1.ExponentialHistogram
import io.opentelemetry.kotlin.proto.metrics.v1.ExponentialHistogramDataPoint
import io.opentelemetry.kotlin.proto.metrics.v1.Gauge
import io.opentelemetry.kotlin.proto.metrics.v1.Histogram
import io.opentelemetry.kotlin.proto.metrics.v1.HistogramDataPoint
import io.opentelemetry.kotlin.proto.metrics.v1.Metric
import io.opentelemetry.kotlin.proto.metrics.v1.NumberDataPoint
import io.opentelemetry.kotlin.proto.metrics.v1.Sum
import io.opentelemetry.kotlin.proto.metrics.v1.AggregationTemporality as ProtoAggregationTemporality

internal fun MetricData.toProtobuf(): Metric = when (val d = data) {
    is GaugeData.LongGaugeData -> Metric(
        name = name,
        description = description ?: "",
        unit = unit ?: "",
        gauge = Gauge(data_points = d.points.map { it.toNumberDataPoint() }),
    )
    is GaugeData.DoubleGaugeData -> Metric(
        name = name,
        description = description ?: "",
        unit = unit ?: "",
        gauge = Gauge(data_points = d.points.map { it.toNumberDataPoint() }),
    )
    is SumData.LongSumData -> Metric(
        name = name,
        description = description ?: "",
        unit = unit ?: "",
        sum = Sum(
            data_points = d.points.map { it.toNumberDataPoint() },
            aggregation_temporality = d.aggregationTemporality.toProtobuf(),
            is_monotonic = d.isMonotonic,
        ),
    )
    is SumData.DoubleSumData -> Metric(
        name = name,
        description = description ?: "",
        unit = unit ?: "",
        sum = Sum(
            data_points = d.points.map { it.toNumberDataPoint() },
            aggregation_temporality = d.aggregationTemporality.toProtobuf(),
            is_monotonic = d.isMonotonic,
        ),
    )
    is HistogramData -> Metric(
        name = name,
        description = description ?: "",
        unit = unit ?: "",
        histogram = Histogram(
            data_points = d.points.map { it.toProtobuf() },
            aggregation_temporality = d.aggregationTemporality.toProtobuf(),
        ),
    )
    is ExponentialHistogramData -> Metric(
        name = name,
        description = description ?: "",
        unit = unit ?: "",
        exponential_histogram = ExponentialHistogram(
            data_points = d.points.map { it.toProtobuf() },
            aggregation_temporality = d.aggregationTemporality.toProtobuf(),
        ),
    )
}

private fun LongPoint.toNumberDataPoint(): NumberDataPoint = NumberDataPoint(
    attributes = attributes.createKeyValues(),
    start_time_unix_nano = startEpochNanos,
    time_unix_nano = epochNanos,
    as_int = value,
    exemplars = exemplars.map { it.toProtobuf() },
)

private fun DoublePoint.toNumberDataPoint(): NumberDataPoint = NumberDataPoint(
    attributes = attributes.createKeyValues(),
    start_time_unix_nano = startEpochNanos,
    time_unix_nano = epochNanos,
    as_double = value,
    exemplars = exemplars.map { it.toProtobuf() },
)

private fun HistogramPoint.toProtobuf(): HistogramDataPoint = HistogramDataPoint(
    attributes = attributes.createKeyValues(),
    start_time_unix_nano = startEpochNanos,
    time_unix_nano = epochNanos,
    count = count,
    sum = sum,
    bucket_counts = counts,
    explicit_bounds = boundaries,
    min = min,
    max = max,
    exemplars = exemplars.map { it.toProtobuf() },
)

private fun ExponentialHistogramPoint.toProtobuf(): ExponentialHistogramDataPoint =
    ExponentialHistogramDataPoint(
        attributes = attributes.createKeyValues(),
        start_time_unix_nano = startEpochNanos,
        time_unix_nano = epochNanos,
        count = count,
        sum = sum,
        scale = scale,
        zero_count = zeroCount,
        positive = positiveBuckets.toProtobuf(),
        negative = negativeBuckets.toProtobuf(),
        min = min,
        max = max,
        zero_threshold = zeroThreshold,
        exemplars = exemplars.map { it.toProtobuf() },
    )

private fun ExemplarData.toProtobuf(): Exemplar = when (this) {
    is LongExemplarData -> Exemplar(
        filtered_attributes = filteredAttributes.createKeyValues(),
        time_unix_nano = epochNanos,
        as_int = value,
        trace_id = spanContext.traceIdBytes.toIdByteString(),
        span_id = spanContext.spanIdBytes.toIdByteString(),
    )
    is DoubleExemplarData -> Exemplar(
        filtered_attributes = filteredAttributes.createKeyValues(),
        time_unix_nano = epochNanos,
        as_double = value,
        trace_id = spanContext.traceIdBytes.toIdByteString(),
        span_id = spanContext.spanIdBytes.toIdByteString(),
    )
}

private fun ExponentialHistogramBuckets.toProtobuf(): ExponentialHistogramDataPoint.Buckets =
    ExponentialHistogramDataPoint.Buckets(
        offset = offset,
        bucket_counts = bucketCounts,
    )

private fun AggregationTemporality.toProtobuf(): ProtoAggregationTemporality = when (this) {
    AggregationTemporality.DELTA -> AGGREGATION_TEMPORALITY_DELTA
    AggregationTemporality.CUMULATIVE -> AGGREGATION_TEMPORALITY_CUMULATIVE
}
