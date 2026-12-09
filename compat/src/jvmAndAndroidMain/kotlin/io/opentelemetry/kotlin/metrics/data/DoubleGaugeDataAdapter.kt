package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaDoublePointData
import io.opentelemetry.kotlin.aliases.OtelJavaGaugeData

internal class DoubleGaugeDataAdapter(impl: OtelJavaGaugeData<OtelJavaDoublePointData>) : GaugeData.DoubleGaugeData {
    override val points: List<DoublePoint> = impl.points.map(::DoublePointAdapter)
}
