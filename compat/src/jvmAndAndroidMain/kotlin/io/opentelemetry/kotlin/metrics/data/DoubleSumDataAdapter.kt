package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaDoublePointData
import io.opentelemetry.kotlin.aliases.OtelJavaSumData

internal class DoubleSumDataAdapter(impl: OtelJavaSumData<OtelJavaDoublePointData>) : SumData.DoubleSumData {
    override val isMonotonic: Boolean = impl.isMonotonic
    override val aggregationTemporality = impl.aggregationTemporality.toOtelKotlinAggregationTemporality()
    override val points: List<DoublePoint> = impl.points.map(::DoublePointAdapter)
}
