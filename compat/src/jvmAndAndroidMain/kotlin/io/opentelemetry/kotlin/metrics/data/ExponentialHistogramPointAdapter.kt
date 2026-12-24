package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaExponentialHistogramPointData
import io.opentelemetry.kotlin.attributes.convertToMap

internal class ExponentialHistogramPointAdapter(impl: OtelJavaExponentialHistogramPointData) : ExponentialHistogramPoint {
    override val exemplars: List<DoubleExemplarData> = impl.exemplars.map(::DoubleExemplarDataAdapter)
    override val startEpochNanos: Long = impl.startEpochNanos
    override val epochNanos: Long = impl.epochNanos
    override val attributes: Map<String, Any> = impl.attributes.convertToMap()
    override val scale: Int = impl.scale
    override val count: Long = impl.count
    override val sum: Double = impl.sum
    override val min: Double? = impl.takeIf { it.hasMin() }?.min
    override val max: Double? = impl.takeIf { it.hasMax() }?.max
    override val zeroCount: Long = impl.zeroCount

    // opentelemetry-java's zero bucket only contains exact zeroes.
    override val zeroThreshold: Double = 0.0

    override val positiveBuckets: ExponentialHistogramBuckets = ExponentialHistogramBucketsAdapter(impl.positiveBuckets)
    override val negativeBuckets: ExponentialHistogramBuckets = ExponentialHistogramBucketsAdapter(impl.negativeBuckets)
}
