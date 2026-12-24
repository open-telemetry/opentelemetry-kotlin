package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.InstrumentationScopeInfo
import io.opentelemetry.kotlin.resource.Resource

internal data class LongPointImpl(
    override val value: Long,
    override val attributes: Map<String, Any>,
    override val startEpochNanos: Long,
    override val epochNanos: Long,
    override val exemplars: List<ExemplarData> = emptyList(),
) : LongPoint

internal data class DoublePointImpl(
    override val value: Double,
    override val attributes: Map<String, Any>,
    override val startEpochNanos: Long,
    override val epochNanos: Long,
    override val exemplars: List<ExemplarData> = emptyList(),
) : DoublePoint

internal data class HistogramPointImpl(
    override val count: Long,
    override val sum: Double?,
    override val min: Double?,
    override val max: Double?,
    override val boundaries: List<Double>,
    override val counts: List<Long>,
    override val attributes: Map<String, Any>,
    override val startEpochNanos: Long,
    override val epochNanos: Long,
    override val exemplars: List<ExemplarData> = emptyList(),
) : HistogramPoint

internal data class ExponentialHistogramBucketsImpl(
    override val offset: Int,
    override val bucketCounts: List<Long>,
) : ExponentialHistogramBuckets

internal data class ExponentialHistogramPointImpl(
    override val scale: Int,
    override val count: Long,
    override val sum: Double?,
    override val min: Double?,
    override val max: Double?,
    override val zeroCount: Long,
    override val zeroThreshold: Double,
    override val positiveBuckets: ExponentialHistogramBuckets,
    override val negativeBuckets: ExponentialHistogramBuckets,
    override val attributes: Map<String, Any>,
    override val startEpochNanos: Long,
    override val epochNanos: Long,
    override val exemplars: List<ExemplarData> = emptyList(),
) : ExponentialHistogramPoint

internal data class LongSumDataImpl(
    override val points: List<LongPoint>,
    override val isMonotonic: Boolean,
    override val aggregationTemporality: AggregationTemporality,
) : SumData.LongSumData

internal data class DoubleSumDataImpl(
    override val points: List<DoublePoint>,
    override val isMonotonic: Boolean,
    override val aggregationTemporality: AggregationTemporality,
) : SumData.DoubleSumData

internal data class LongGaugeDataImpl(
    override val points: List<LongPoint>,
) : GaugeData.LongGaugeData

internal data class DoubleGaugeDataImpl(
    override val points: List<DoublePoint>,
) : GaugeData.DoubleGaugeData

internal data class HistogramDataImpl(
    override val points: List<HistogramPoint>,
    override val aggregationTemporality: AggregationTemporality,
) : HistogramData

internal data class ExponentialHistogramDataImpl(
    override val points: List<ExponentialHistogramPoint>,
    override val aggregationTemporality: AggregationTemporality,
) : ExponentialHistogramData

internal data class MetricDataImpl(
    override val resource: Resource,
    override val instrumentationScopeInfo: InstrumentationScopeInfo,
    override val name: String,
    override val description: String?,
    override val unit: String?,
    override val data: Data<PointData>,
) : MetricData
