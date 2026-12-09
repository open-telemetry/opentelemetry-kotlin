package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaHistogramData

internal class HistogramDataAdapter(impl: OtelJavaHistogramData) : HistogramData {
    override val aggregationTemporality = impl.aggregationTemporality.toOtelKotlinAggregationTemporality()
    override val points: List<HistogramPoint> = impl.points.map(::HistogramPointAdapter)
}
