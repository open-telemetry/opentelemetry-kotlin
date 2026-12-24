package io.opentelemetry.kotlin.metrics.data

import io.opentelemetry.kotlin.aliases.OtelJavaLongPointData
import io.opentelemetry.kotlin.attributes.convertToMap

internal class LongPointAdapter(impl: OtelJavaLongPointData) : LongPoint {
    override val exemplars: List<LongExemplarData> = impl.exemplars.map(::LongExemplarDataAdapter)
    override val startEpochNanos: Long = impl.startEpochNanos
    override val epochNanos: Long = impl.epochNanos
    override val attributes: Map<String, Any> = impl.attributes.convertToMap()
    override val value: Long = impl.value
}
