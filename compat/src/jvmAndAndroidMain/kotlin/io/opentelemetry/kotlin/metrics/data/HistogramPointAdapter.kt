package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaHistogramPointData
import io.opentelemetry.kotlin.attributes.convertToMap

internal class HistogramPointAdapter(impl: OtelJavaHistogramPointData) : HistogramPoint {
    override val exemplars: List<DoubleExemplarData> = impl.exemplars.map(::DoubleExemplarDataAdapter)
    override val startEpochNanos: Long = impl.startEpochNanos
    override val epochNanos: Long = impl.epochNanos
    override val attributes: Map<String, Any> = impl.attributes.convertToMap()
    override val count: Long = impl.count
    override val sum: Double = impl.sum
    override val min: Double? = impl.takeIf { it.hasMin() }?.min
    override val max: Double? = impl.takeIf { it.hasMax() }?.max
    override val boundaries: List<Double> = impl.boundaries.toList()
    override val counts: List<Long> = impl.counts.toList()
}
