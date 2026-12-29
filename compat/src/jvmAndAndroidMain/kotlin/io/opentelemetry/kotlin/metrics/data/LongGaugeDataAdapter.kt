package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaGaugeData
import io.opentelemetry.kotlin.aliases.OtelJavaLongPointData

internal class LongGaugeDataAdapter(impl: OtelJavaGaugeData<OtelJavaLongPointData>) : GaugeData.LongGaugeData {
    override val points: List<LongPoint> = impl.points.map(::LongPointAdapter)
}
