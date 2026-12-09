package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaLongPointData
import io.opentelemetry.kotlin.aliases.OtelJavaSumData

internal class LongSumDataAdapter(impl: OtelJavaSumData<OtelJavaLongPointData>) : SumData.LongSumData {
    override val isMonotonic: Boolean = impl.isMonotonic
    override val aggregationTemporality = impl.aggregationTemporality.toOtelKotlinAggregationTemporality()
    override val points: List<LongPoint> = impl.points.map(::LongPointAdapter)
}
