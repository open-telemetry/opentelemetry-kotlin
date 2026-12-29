package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaDoublePointData
import io.opentelemetry.kotlin.attributes.convertToMap

internal class DoublePointAdapter(impl: OtelJavaDoublePointData) : DoublePoint {
    override val exemplars: List<DoubleExemplarData> = impl.exemplars.map(::DoubleExemplarDataAdapter)
    override val startEpochNanos: Long = impl.startEpochNanos
    override val epochNanos: Long = impl.epochNanos
    override val attributes: Map<String, Any> = impl.attributes.convertToMap()
    override val value: Double = impl.value
}
