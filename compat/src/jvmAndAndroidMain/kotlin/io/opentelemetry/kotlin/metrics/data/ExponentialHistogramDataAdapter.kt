package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaExponentialHistogramData

internal class ExponentialHistogramDataAdapter(impl: OtelJavaExponentialHistogramData) : ExponentialHistogramData {
    override val aggregationTemporality = impl.aggregationTemporality.toOtelKotlinAggregationTemporality()
    override val points: List<ExponentialHistogramPoint> = impl.points.map(::ExponentialHistogramPointAdapter)
}
