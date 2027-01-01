package io.opentelemetry.kotlin.framework.serialization.conversion

import io.opentelemetry.kotlin.framework.serialization.SerializableExemplarData
import io.opentelemetry.kotlin.framework.serialization.SerializableExponentialHistogramBuckets
import io.opentelemetry.kotlin.framework.serialization.SerializableMetricData
import io.opentelemetry.kotlin.framework.serialization.SerializablePointData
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
import io.opentelemetry.kotlin.metrics.data.PointData
import io.opentelemetry.kotlin.metrics.data.SumData

/**
 * The name recorded in [SerializableMetricData.type], which says which of the
 * point fields carry a value.
 */
internal fun MetricData.typeName(): String = when (data) {
    is GaugeData.LongGaugeData -> "LongGauge"
    is GaugeData.DoubleGaugeData -> "DoubleGauge"
    is SumData.LongSumData -> "LongSum"
    is SumData.DoubleSumData -> "DoubleSum"
    is HistogramData -> "Histogram"
    is ExponentialHistogramData -> "ExponentialHistogram"
}

fun MetricData.toSerializable() =
    SerializableMetricData(
        resource = resource.toSerializable(),
        instrumentationScopeInfo = instrumentationScopeInfo.toSerializable(),
        name = name,
        description = description,
        unit = unit,
        type = typeName(),
        aggregationTemporality = when (val d = data) {
            is SumData<*> -> d.aggregationTemporality.name
            is HistogramData -> d.aggregationTemporality.name
            is ExponentialHistogramData -> d.aggregationTemporality.name
            else -> null
        },
        isMonotonic = (data as? SumData<*>)?.isMonotonic,
        points = data.points.map { it.toSerializable() },
    )

fun PointData.toSerializable(): SerializablePointData {
    val common = SerializablePointData(
        attributes = attributes.toSerializable(),
        startEpochNanos = startEpochNanos,
        epochNanos = epochNanos,
        exemplars = exemplars.map { it.toSerializable() },
    )
    return when (this) {
        is LongPoint -> common.copy(longValue = value)
        is DoublePoint -> common.copy(doubleValue = value)
        is HistogramPoint -> common.copy(
            count = count,
            sum = sum,
            min = min,
            max = max,
            boundaries = boundaries,
            counts = counts,
        )
        is ExponentialHistogramPoint -> common.copy(
            count = count,
            sum = sum,
            min = min,
            max = max,
            scale = scale,
            zeroCount = zeroCount,
            zeroThreshold = zeroThreshold,
            positiveBuckets = positiveBuckets.toSerializable(),
            negativeBuckets = negativeBuckets.toSerializable(),
        )
    }
}

fun ExemplarData.toSerializable(): SerializableExemplarData {
    val common = SerializableExemplarData(
        filteredAttributes = filteredAttributes.toSerializable(),
        epochNanos = epochNanos,
        spanContext = spanContext.toSerializable(),
    )
    return when (this) {
        is LongExemplarData -> common.copy(longValue = value)
        is DoubleExemplarData -> common.copy(doubleValue = value)
    }
}

fun ExponentialHistogramBuckets.toSerializable() =
    SerializableExponentialHistogramBuckets(
        offset = offset,
        bucketCounts = bucketCounts,
    )
